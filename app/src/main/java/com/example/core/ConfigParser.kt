package com.example.core

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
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
    SOCKS("SOCKS"),
    HTTP("HTTP"),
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

    private val ignoredOutboundTypes = setOf(
        "freedom",
        "blackhole",
        "dns",
        "direct",
        "block",
        "loopback",
        "selector",
        "urltest",
        "fallback"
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
        if (looksLikeJson(trimmed)) return trimmed
        val hasKnownScheme = supportedSchemes.any { trimmed.contains(it, ignoreCase = true) }
        if (hasKnownScheme) return trimmed

        val decoded = tryDecodeBase64(trimmed)
        if (decoded != null) {
            val decodedTrimmed = decoded.trim()
            if (looksLikeJson(decodedTrimmed) ||
                supportedSchemes.any { decodedTrimmed.contains(it, ignoreCase = true) }
            ) {
                return decodedTrimmed
            }
        }
        return trimmed
    }

    fun parseBatch(rawInput: String, subscriptionId: Long? = null): List<ParsedConfig> {
        val expanded = decodeSubscriptionBody(rawInput).trim()
        if (expanded.isEmpty()) return emptyList()

        // Try JSON parsing first when input starts with { or [
        if (looksLikeJson(expanded)) {
            val jsonResults = parseJsonInput(expanded, subscriptionId)
            if (jsonResults.isNotEmpty()) {
                return jsonResults.distinctBy { it.rawUri }
            }
        }

        // Also support line-delimited JSON objects mixed with URI configs
        val lines = expanded
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

        val results = mutableListOf<ParsedConfig>()
        val seen = HashSet<String>()

        for (line in lines) {
            if (looksLikeJson(line)) {
                val parsedJson = parseJsonInput(line, subscriptionId)
                for (item in parsedJson) {
                    if (seen.add(item.rawUri)) results.add(item)
                }
            } else {
                val parsed = parseSingle(line, subscriptionId)
                if (parsed != null && seen.add(parsed.rawUri)) {
                    results.add(parsed)
                }
            }
        }
        return results
    }

    private fun looksLikeJson(text: String): Boolean {
        val trimmed = text.trim()
        return (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))
    }

    private fun parseJsonInput(jsonText: String, subscriptionId: Long?): List<ParsedConfig> {
        val results = mutableListOf<ParsedConfig>()
        val trimmed = jsonText.trim()

        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                results.addAll(parseJsonObject(obj, obj.toString(), subscriptionId, fallbackIndex = i + 1))
            }
        } else if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
            results.addAll(parseJsonObject(obj, trimmed, subscriptionId, fallbackIndex = 1))
        }

        return results
    }

    private fun parseJsonObject(
        root: JSONObject,
        rawRootText: String,
        subscriptionId: Long?,
        fallbackIndex: Int
    ): List<ParsedConfig> {
        val topRemark = root.optString("remarks").trim()
            .ifBlank { root.optString("remark").trim() }
            .ifBlank { root.optString("ps").trim() }
            .ifBlank { root.optString("tag").trim() }

        // 1. Xray / V2Ray / Sing-box style config containing "outbounds": [...]
        val outbounds = root.optJSONArray("outbounds")
        if (outbounds != null && outbounds.length() > 0) {
            val parsedOutbounds = mutableListOf<ParsedConfig>()
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                val parsed = parseOutbound(
                    outbound = outbound,
                    topRemark = topRemark,
                    rawContainerJson = rawRootText,
                    outboundIndex = i,
                    totalOutbounds = outbounds.length(),
                    subscriptionId = subscriptionId
                )
                if (parsed != null) {
                    parsedOutbounds.add(parsed)
                }
            }
            if (parsedOutbounds.isNotEmpty()) return parsedOutbounds
        }

        // 2. Single Xray outbound object directly pasted (has "protocol" + "settings")
        if (root.has("protocol")) {
            parseOutbound(
                outbound = root,
                topRemark = topRemark,
                rawContainerJson = rawRootText,
                outboundIndex = 0,
                totalOutbounds = 1,
                subscriptionId = subscriptionId
            )?.let { return listOf(it) }
        }

        // 3. Single Sing-box outbound object directly pasted (has "type" + "server" + "server_port")
        if (root.has("server") && root.has("server_port")) {
            parseSingBoxOutbound(
                outbound = root,
                topRemark = topRemark,
                rawJson = rawRootText,
                subscriptionId = subscriptionId
            )?.let { return listOf(it) }
        }

        // 4. Raw VMess JSON object (has "add" + "port")
        if (root.has("add") && root.has("port")) {
            parseRawVmessJson(root, rawRootText, subscriptionId, fallbackIndex)?.let {
                return listOf(it)
            }
        }

        // 5. Generic JSON endpoint object (has "host"/"address" + "port")
        val genericHost = root.optString("host").trim()
            .ifBlank { root.optString("address").trim() }
            .ifBlank { root.optString("ip").trim() }
        val genericPort = root.opt("port")?.toString()?.toIntOrNull()
        if (genericHost.isNotEmpty() && genericPort != null && genericPort in 1..65535) {
            val protoStr = root.optString("type").ifBlank { root.optString("protocol") }
            val protocol = mapProtocol(protoStr, ProxyProtocol.ENDPOINT)
            val security = root.optString("security").ifBlank { root.optString("tls") }
                .trim().lowercase().ifBlank { if (genericPort == 443) "tls" else "none" }
            val sni = root.optString("sni").trim()
                .ifBlank { root.optString("serverName").trim() }
                .ifBlank { root.optString("server_name").trim() }
                .takeIf { it.isNotBlank() }
            val transport = root.optString("network").ifBlank { root.optString("net") }
                .trim().lowercase().ifBlank { "tcp" }
            val remark = topRemark.ifBlank { "${protocol.displayName} JSON - $genericHost:$genericPort" }
            return listOf(
                ParsedConfig(
                    rawUri = rawRootText,
                    protocol = protocol,
                    remark = remark,
                    host = genericHost,
                    port = genericPort,
                    security = security,
                    sni = sni,
                    transport = transport,
                    subscriptionId = subscriptionId
                )
            )
        }

        return emptyList()
    }

    private fun parseOutbound(
        outbound: JSONObject,
        topRemark: String,
        rawContainerJson: String,
        outboundIndex: Int,
        totalOutbounds: Int,
        subscriptionId: Long?
    ): ParsedConfig? {
        val rawType = outbound.optString("protocol").trim()
            .ifBlank { outbound.optString("type").trim() }
            .lowercase()

        if (rawType.isBlank() || rawType in ignoredOutboundTypes) return null

        // Sing-box outbound shape inside outbounds array
        if (outbound.has("server") && outbound.has("server_port")) {
            return parseSingBoxOutbound(
                outbound = outbound,
                topRemark = topRemark,
                rawJson = if (totalOutbounds == 1) rawContainerJson else outbound.toString(),
                subscriptionId = subscriptionId
            )
        }

        // Xray / V2Ray outbound shape
        val protocol = mapProtocol(rawType, ProxyProtocol.VLESS)
        val settings = outbound.optJSONObject("settings") ?: return null
        val stream = outbound.optJSONObject("streamSettings")

        var host = ""
        var port = 0

        val vnextArr = settings.optJSONArray("vnext")
        val serversArr = settings.optJSONArray("servers")
        val peersArr = settings.optJSONArray("peers")

        when {
            vnextArr != null && vnextArr.length() > 0 -> {
                val first = vnextArr.optJSONObject(0)
                host = first?.optString("address").orEmpty().trim()
                port = first?.opt("port")?.toString()?.toIntOrNull() ?: 0
            }
            serversArr != null && serversArr.length() > 0 -> {
                val first = serversArr.optJSONObject(0)
                host = first?.optString("address").orEmpty().trim()
                port = first?.opt("port")?.toString()?.toIntOrNull() ?: 0
            }
            peersArr != null && peersArr.length() > 0 -> {
                val endpoint = peersArr.optJSONObject(0)?.optString("endpoint").orEmpty().trim()
                splitHostPort(endpoint)?.let { (h, p) ->
                    host = h
                    port = p
                }
            }
            else -> {
                host = settings.optString("address").trim()
                    .ifBlank { settings.optString("server").trim() }
                port = settings.opt("port")?.toString()?.toIntOrNull()
                    ?: settings.opt("server_port")?.toString()?.toIntOrNull()
                    ?: 0
            }
        }

        if (host.isEmpty() || port !in 1..65535) return null

        val transport = when (protocol) {
            ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC -> "udp"
            ProxyProtocol.WIREGUARD -> "wg"
            else -> stream?.optString("network")?.trim()?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        }

        val rawSecurity = stream?.optString("security")?.trim()?.lowercase().orEmpty()
        val security = when {
            rawSecurity.isNotBlank() -> rawSecurity
            protocol == ProxyProtocol.HYSTERIA2 || protocol == ProxyProtocol.TUIC -> "tls"
            protocol == ProxyProtocol.WIREGUARD -> "noise"
            else -> "none"
        }

        val tlsSettings = stream?.optJSONObject("tlsSettings")
        val realitySettings = stream?.optJSONObject("realitySettings")
        val wsSettings = stream?.optJSONObject("wsSettings")
        val httpUpgradeSettings = stream?.optJSONObject("httpupgradeSettings")
        val xhttpSettings = stream?.optJSONObject("xhttpSettings")
            ?: stream?.optJSONObject("splithttpSettings")

        val sni = tlsSettings?.optString("serverName")?.trim()?.takeIf { it.isNotBlank() }
            ?: realitySettings?.optString("serverName")?.trim()?.takeIf { it.isNotBlank() }
            ?: wsSettings?.optString("host")?.trim()?.takeIf { it.isNotBlank() }
            ?: wsSettings?.optJSONObject("headers")?.let { getHeaderIgnoreCase(it, "host") }
            ?: httpUpgradeSettings?.optString("host")?.trim()?.takeIf { it.isNotBlank() }
            ?: xhttpSettings?.optString("host")?.trim()?.takeIf { it.isNotBlank() }

        val outboundTag = outbound.optString("tag").trim()
            .takeIf { it.isNotBlank() && !it.equals("proxy", ignoreCase = true) }
        val remark = when {
            topRemark.isNotBlank() && totalOutbounds == 1 -> topRemark
            topRemark.isNotBlank() && outboundTag != null -> "$topRemark · $outboundTag"
            outboundTag != null -> outboundTag
            topRemark.isNotBlank() -> "$topRemark #${outboundIndex + 1}"
            else -> "${protocol.displayName} JSON - $host:$port"
        }

        // Preserve full JSON when single outbound; store outbound JSON when multiple outbounds share one root
        val storedRaw = if (totalOutbounds == 1) rawContainerJson else outbound.toString()

        return ParsedConfig(
            rawUri = storedRaw,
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

    private fun parseSingBoxOutbound(
        outbound: JSONObject,
        topRemark: String,
        rawJson: String,
        subscriptionId: Long?
    ): ParsedConfig? {
        val rawType = outbound.optString("type").trim().lowercase()
        if (rawType.isBlank() || rawType in ignoredOutboundTypes) return null

        val host = outbound.optString("server").trim()
        val port = outbound.opt("server_port")?.toString()?.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val protocol = mapProtocol(rawType, ProxyProtocol.VLESS)
        val tlsObj = outbound.optJSONObject("tls")
        val tlsEnabled = tlsObj?.optBoolean("enabled", false) == true
        val realityEnabled = tlsObj?.optJSONObject("reality")?.optBoolean("enabled", false) == true
        val security = when {
            realityEnabled -> "reality"
            tlsEnabled || protocol == ProxyProtocol.HYSTERIA2 || protocol == ProxyProtocol.TUIC -> "tls"
            protocol == ProxyProtocol.WIREGUARD -> "noise"
            else -> "none"
        }

        val transportObj = outbound.optJSONObject("transport")
        val transport = when (protocol) {
            ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC -> "udp"
            ProxyProtocol.WIREGUARD -> "wg"
            else -> transportObj?.optString("type")?.trim()?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        }

        val sni = tlsObj?.optString("server_name")?.trim()?.takeIf { it.isNotBlank() }
            ?: transportObj?.optJSONObject("headers")?.let { getHeaderIgnoreCase(it, "host") }
            ?: transportObj?.optString("host")?.trim()?.takeIf { it.isNotBlank() }

        val tag = outbound.optString("tag").trim()
            .takeIf { it.isNotBlank() && !it.equals("proxy", ignoreCase = true) }
        val remark = when {
            tag != null -> tag
            topRemark.isNotBlank() -> topRemark
            else -> "${protocol.displayName} JSON - $host:$port"
        }

        return ParsedConfig(
            rawUri = rawJson,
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

    private fun parseRawVmessJson(
        json: JSONObject,
        rawText: String,
        subscriptionId: Long?,
        fallbackIndex: Int
    ): ParsedConfig? {
        val host = json.optString("add").trim()
        val port = json.opt("port")?.toString()?.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val remark = json.optString("ps").trim().ifBlank { "VMess JSON #$fallbackIndex - $host:$port" }
        val security = json.optString("tls").trim().lowercase().ifBlank { "none" }
        val sni = json.optString("sni").trim().ifBlank {
            json.optString("host").trim()
        }.takeIf { it.isNotBlank() }
        val transport = json.optString("net").trim().lowercase().ifBlank { "tcp" }

        return ParsedConfig(
            rawUri = rawText,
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

    private fun mapProtocol(raw: String, default: ProxyProtocol): ProxyProtocol {
        return when (raw.trim().lowercase()) {
            "vless" -> ProxyProtocol.VLESS
            "vmess" -> ProxyProtocol.VMESS
            "trojan" -> ProxyProtocol.TROJAN
            "shadowsocks", "ss" -> ProxyProtocol.SHADOWSOCKS
            "shadowsocksr", "ssr" -> ProxyProtocol.SSR
            "hysteria2", "hy2", "hysteria" -> ProxyProtocol.HYSTERIA2
            "tuic" -> ProxyProtocol.TUIC
            "wireguard", "wg" -> ProxyProtocol.WIREGUARD
            "socks", "socks5", "socks4" -> ProxyProtocol.SOCKS
            "http", "https" -> ProxyProtocol.HTTP
            else -> default
        }
    }

    private fun getHeaderIgnoreCase(headers: JSONObject, key: String): String? {
        val keys = headers.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.equals(key, ignoreCase = true)) {
                val value = headers.optString(k).trim()
                if (value.isNotBlank()) return value
            }
        }
        return null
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
            beforeQuery.substringAfterLast('@').substringBefore('/')
        } else {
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
