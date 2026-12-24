package com.example.core

import android.util.Base64
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class ProxyProtocol(val displayName: String, val isUdpOnly: Boolean = false) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("SS"),
    SSR("SSR"),
    HYSTERIA2("Hysteria2", isUdpOnly = true),
    TUIC("TUIC", isUdpOnly = true),
    WIREGUARD("WireGuard", isUdpOnly = true),
    ENDPOINT("Host:Port")
}

data class ParsedConfig(
    val rawUri: String,
    val protocol: ProxyProtocol,
    val remark: String,
    val host: String,
    val port: Int,
    val security: String,
    val sni: String?,
    val transport: String,
    val subscriptionId: Long? = null
)

object ConfigParser {

    private val supportedSchemes = listOf(
        "vless://",
        "vmess://",
        "trojan://",
        "ss://",
        "ssr://",
        "hysteria2://",
        "hy2://",
        "tuic://",
        "wireguard://",
        "wg://"
    )

    private val hostPortRegex = Regex(
        """^(\[[0-9a-fA-F:]+]|[a-zA-Z0-9.-]+):(\d{1,5})$"""
    )

    fun isSubscriptionUrl(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.contains('\n')) return false
        return (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)) &&
            trimmed.length > 10 &&
            !trimmed.contains(" ")
    }

    fun decodeSubscriptionBody(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return ""
        val hasKnownScheme = supportedSchemes.any { trimmed.contains(it, ignoreCase = true) }
        if (hasKnownScheme) return trimmed

        val decoded = tryDecodeBase64(trimmed)
        if (decoded != null && supportedSchemes.any { decoded.contains(it, ignoreCase = true) }) {
            return decoded
        }
        return trimmed
    }

    fun parseBatch(rawInput: String, subscriptionId: Long? = null): List<ParsedConfig> {
        val expanded = decodeSubscriptionBody(rawInput)
        val lines = expanded
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

        val results = mutableListOf<ParsedConfig>()
        val seen = HashSet<String>()

        for (line in lines) {
            val parsed = parseSingle(line, subscriptionId)
            if (parsed != null && seen.add(parsed.rawUri)) {
                results.add(parsed)
            }
        }
        return results
    }

    fun parseSingle(rawLine: String, subscriptionId: Long? = null): ParsedConfig? {
        val line = rawLine.trim()
        val lower = line.lowercase()
        return runCatching {
            when {
                lower.startsWith("vless://") -> parseUriBased(line, ProxyProtocol.VLESS, subscriptionId)
                lower.startsWith("vmess://") -> parseVmess(line, subscriptionId)
                lower.startsWith("trojan://") -> parseUriBased(line, ProxyProtocol.TROJAN, subscriptionId)
                lower.startsWith("ss://") -> parseShadowsocks(line, subscriptionId)
                lower.startsWith("ssr://") -> parseSsr(line, subscriptionId)
                lower.startsWith("hysteria2://") || lower.startsWith("hy2://") ->
                    parseUriBased(line, ProxyProtocol.HYSTERIA2, subscriptionId)
                lower.startsWith("tuic://") -> parseUriBased(line, ProxyProtocol.TUIC, subscriptionId)
                lower.startsWith("wireguard://") || lower.startsWith("wg://") ->
                    parseUriBased(line, ProxyProtocol.WIREGUARD, subscriptionId)
                else -> parseHostPort(line, subscriptionId)
            }
        }.getOrNull()
    }

    private fun parseUriBased(
        line: String,
        protocol: ProxyProtocol,
        subscriptionId: Long?
    ): ParsedConfig? {
        // Normalize hy2:// or wg:// scheme to standard parseable URI
        val normalized = line
            .replaceFirst(Regex("^hy2://", RegexOption.IGNORE_CASE), "hysteria2://")
            .replaceFirst(Regex("^wg://", RegexOption.IGNORE_CASE), "wireguard://")

        val fragmentIdx = normalized.indexOf('#')
        val fragment = if (fragmentIdx != -1) {
            urlDecode(normalized.substring(fragmentIdx + 1))
        } else {
            ""
        }
        val withoutFragment = if (fragmentIdx != -1) normalized.substring(0, fragmentIdx) else normalized

        val schemeEnd = withoutFragment.indexOf("://")
        if (schemeEnd == -1) return null
        val afterScheme = withoutFragment.substring(schemeEnd + 3)

        val queryIdx = afterScheme.indexOf('?')
        val queryString = if (queryIdx != -1) afterScheme.substring(queryIdx + 1) else ""
        val authorityAndPath = if (queryIdx != -1) afterScheme.substring(0, queryIdx) else afterScheme
        val pathIdx = authorityAndPath.indexOf('/')
        val authority = if (pathIdx != -1) authorityAndPath.substring(0, pathIdx) else authorityAndPath

        val atIdx = authority.lastIndexOf('@')
        val hostPort = if (atIdx != -1) authority.substring(atIdx + 1) else authority
        val (host, port) = splitHostPort(hostPort) ?: return null

        val params = parseQueryParams(queryString)
        val security = when (protocol) {
            ProxyProtocol.TROJAN -> params["security"].orEmpty().ifBlank { "tls" }
            ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC -> "tls"
            ProxyProtocol.WIREGUARD -> "noise"
            else -> params["security"].orEmpty().ifBlank { "none" }
        }.lowercase()

        val sni = params["sni"]?.takeIf { it.isNotBlank() }
            ?: params["peer"]?.takeIf { it.isNotBlank() }
            ?: params["host"]?.takeIf { it.isNotBlank() }

        val transport = when (protocol) {
            ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC -> "udp"
            ProxyProtocol.WIREGUARD -> "wg"
            else -> params["type"]?.takeIf { it.isNotBlank() }
                ?: params["net"]?.takeIf { it.isNotBlank() }
                ?: "tcp"
        }.lowercase()

        val remark = fragment.ifBlank { "${protocol.displayName} - $host:$port" }

        return ParsedConfig(
            rawUri = line,
            protocol = protocol,
            remark = remark,
            host = host,
            port = port,
            security = security,
            sni = sni,
            transport = transport,
            subscriptionId = subscriptionId
        )
    }

    private fun parseVmess(line: String, subscriptionId: Long?): ParsedConfig? {
        val payload = line.substring(8).substringBefore('#').trim()
        val jsonText = tryDecodeBase64(payload) ?: return null
        val json = JSONObject(jsonText)

        val host = json.optString("add").trim()
        val port = json.opt("port")?.toString()?.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val remark = json.optString("ps").trim().ifBlank { "VMess - $host:$port" }
        val security = json.optString("tls").trim().lowercase().ifBlank { "none" }
        val sni = json.optString("sni").trim().ifBlank {
            json.optString("host").trim()
        }.takeIf { it.isNotBlank() }
        val transport = json.optString("net").trim().lowercase().ifBlank { "tcp" }

        return ParsedConfig(
            rawUri = line,
            protocol = ProxyProtocol.VMESS,
            remark = remark,
            host = host,
            port = port,
            security = security,
            sni = sni,
            transport = transport,
            subscriptionId = subscriptionId
        )
    }

    private fun parseShadowsocks(line: String, subscriptionId: Long?): ParsedConfig? {
        val body = line.substring(5)
        val fragmentIdx = body.indexOf('#')
        val fragment = if (fragmentIdx != -1) urlDecode(body.substring(fragmentIdx + 1)) else ""
        val mainPart = if (fragmentIdx != -1) body.substring(0, fragmentIdx) else body
        val beforeQuery = mainPart.substringBefore('?')

        val hostPort = if (beforeQuery.contains('@')) {
            // SIP002 format: ss://base64(method:pass)@host:port
            beforeQuery.substringAfterLast('@').substringBefore('/')
        } else {
            // Legacy format: ss://base64(method:pass@host:port)
            val decoded = tryDecodeBase64(beforeQuery) ?: return null
            decoded.substringAfterLast('@').substringBefore('/')
        }

        val (host, port) = splitHostPort(hostPort) ?: return null
        val remark = fragment.ifBlank { "SS - $host:$port" }

        return ParsedConfig(
            rawUri = line,
            protocol = ProxyProtocol.SHADOWSOCKS,
            remark = remark,
            host = host,
            port = port,
            security = "aead",
            sni = null,
            transport = "tcp",
            subscriptionId = subscriptionId
        )
    }

    private fun parseSsr(line: String, subscriptionId: Long?): ParsedConfig? {
        val decoded = tryDecodeBase64(line.substring(6).trim()) ?: return null
        val mainPart = decoded.substringBefore("/?")
        val parts = mainPart.split(':')
        if (parts.size < 6) return null
        val host = parts[0].trim()
        val port = parts[1].trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val queryPart = decoded.substringAfter("/?", "")
        val params = parseQueryParams(queryPart)
        val remarksDecoded = params["remarks"]?.let { tryDecodeBase64(it) }.orEmpty()
        val remark = remarksDecoded.ifBlank { "SSR - $host:$port" }

        return ParsedConfig(
            rawUri = line,
            protocol = ProxyProtocol.SSR,
            remark = remark,
            host = host,
            port = port,
            security = "obfs",
            sni = null,
            transport = "tcp",
            subscriptionId = subscriptionId
        )
    }

    private fun parseHostPort(line: String, subscriptionId: Long?): ParsedConfig? {
        val match = hostPortRegex.matchEntire(line) ?: return null
        val host = match.groupValues[1].trim('[', ']')
        val port = match.groupValues[2].toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return ParsedConfig(
            rawUri = line,
            protocol = ProxyProtocol.ENDPOINT,
            remark = "$host:$port",
            host = host,
            port = port,
            security = if (port == 443) "tls" else "none",
            sni = if (port == 443) host else null,
            transport = "tcp",
            subscriptionId = subscriptionId
        )
    }

    private fun splitHostPort(hostPortRaw: String): Pair<String, Int>? {
        val cleaned = hostPortRaw.trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.startsWith("[")) {
            val closeBracket = cleaned.indexOf(']')
            if (closeBracket == -1) return null
            val host = cleaned.substring(1, closeBracket)
            val portStr = cleaned.substring(closeBracket + 1).removePrefix(":").substringBefore(',')
            val port = portStr.toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) null else host to port
        } else {
            val colonIdx = cleaned.lastIndexOf(':')
            if (colonIdx == -1) return null
            val host = cleaned.substring(0, colonIdx).trim()
            val portStr = cleaned.substring(colonIdx + 1).trim().substringBefore(',')
            val port = portStr.toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) null else host to port
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = pair.substring(0, eqIdx).lowercase()
                val value = urlDecode(pair.substring(eqIdx + 1))
                map[key] = value
            }
        }
        return map
    }

    private fun urlDecode(value: String): String {
        return runCatching {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    private fun tryDecodeBase64(input: String): String? {
        val sanitized = input
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
            .trim()
        if (sanitized.isEmpty()) return null

        val padded = when (sanitized.length % 4) {
            2 -> "$sanitized=="
            3 -> "$sanitized="
            else -> sanitized
        }

        val flags = listOf(Base64.URL_SAFE or Base64.NO_WRAP, Base64.DEFAULT, Base64.NO_WRAP)
        for (flag in flags) {
            val decoded = runCatching {
                String(Base64.decode(padded, flag), StandardCharsets.UTF_8)
            }.getOrNull()
            if (!decoded.isNullOrBlank() && decoded.none { it.code == 0 }) {
                return decoded
            }
        }
        return null
    }
}
