package com.example.core

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import java.security.SecureRandom
import java.security.cert.X509Certificate
import kotlin.math.abs

enum class TestStatus {
    PENDING,
    TESTING,
    ONLINE,
    UDP_CHECK,
    FAILED
}

data class ProbeResult(
    val status: TestStatus,
    val resolvedIp: String?,
    val dnsMs: Int?,
    val minPingMs: Int?,
    val avgPingMs: Int?,
    val jitterMs: Int?,
    val successProbes: Int,
    val totalProbes: Int,
    val tlsMs: Int?,
    val tlsVerified: Boolean?,
    val geoInfo: GeoLocationInfo?,
    val errorMessage: String?
)

class NetworkTester(
    private val geoIpService: GeoIpService
) {
    private val ipLiteralRegex = Regex("""^(\d{1,3}\.){3}\d{1,3}$|^[0-9a-fA-F:]+$""")

    // Permissive SSLSocketFactory solely for measuring raw TLS/SNI handshake reachability & latency
    // on proxy nodes that may use self-signed certificates or Reality masks. No user credentials are sent.
    private val diagnosticSslFactory by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, trustAll, SecureRandom())
        ctx.socketFactory
    }

    suspend fun runRealTest(
        config: ParsedConfig,
        timeoutMs: Int,
        probesCount: Int,
        enableTlsCheck: Boolean,
        enableGeoLookup: Boolean
    ): ProbeResult = withContext(Dispatchers.IO) {
        val isIpLiteral = ipLiteralRegex.matches(config.host.trim())
        var dnsMs: Int? = null
        val resolvedAddress: InetAddress

        try {
            val dnsStart = SystemClock.elapsedRealtime()
            val addresses = InetAddress.getAllByName(config.host.trim())
            resolvedAddress = addresses.firstOrNull { it is Inet4Address } ?: addresses.first()
            dnsMs = if (isIpLiteral) 0 else (SystemClock.elapsedRealtime() - dnsStart).toInt().coerceAtLeast(1)
        } catch (_: UnknownHostException) {
            return@withContext ProbeResult(
                status = TestStatus.FAILED,
                resolvedIp = null,
                dnsMs = null,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = probesCount,
                tlsMs = null,
                tlsVerified = null,
                geoInfo = null,
                errorMessage = "خطای DNS: دامنه پیدا نشد"
            )
        } catch (e: Exception) {
            return@withContext ProbeResult(
                status = TestStatus.FAILED,
                resolvedIp = null,
                dnsMs = null,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = probesCount,
                tlsMs = null,
                tlsVerified = null,
                geoInfo = null,
                errorMessage = "خطای شبکه: ${e.javaClass.simpleName}"
            )
        }

        val resolvedIp = resolvedAddress.hostAddress ?: config.host.trim()

        // Lookup GeoIP in parallel/sequence for the resolved real IP
        val geoInfo = if (enableGeoLookup) {
            geoIpService.lookup(resolvedIp)
        } else {
            null
        }

        // Honest handling for UDP-based protocols (Hysteria2 / TUIC / WireGuard)
        if (config.protocol.isUdpOnly) {
            return@withContext ProbeResult(
                status = TestStatus.UDP_CHECK,
                resolvedIp = resolvedIp,
                dnsMs = dnsMs,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = 0,
                tlsMs = null,
                tlsVerified = null,
                geoInfo = geoInfo,
                errorMessage = "پروتکل UDP (تست DNS و لوکیشن انجام شد)"
            )
        }

        // Real multi-probe TCP Socket Connect test
        val effectiveProbes = probesCount.coerceIn(1, 5)
        val latencies = mutableListOf<Int>()
        var lastError: String? = null

        for (attempt in 0 until effectiveProbes) {
            val result = singleTcpProbe(resolvedAddress, config.port, timeoutMs)
            if (result.first != null) {
                latencies.add(result.first!!)
            } else {
                lastError = result.second
            }
            // Fast-fail if very first attempt is actively refused
            if (attempt == 0 && latencies.isEmpty() && lastError?.contains("رد شد") == true) {
                break
            }
        }

        if (latencies.isEmpty()) {
            return@withContext ProbeResult(
                status = TestStatus.FAILED,
                resolvedIp = resolvedIp,
                dnsMs = dnsMs,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = effectiveProbes,
                tlsMs = null,
                tlsVerified = null,
                geoInfo = geoInfo,
                errorMessage = lastError ?: "مهلت پاسخ تمام شد"
            )
        }

        val minPing = latencies.minOrNull()
        val avgPing = latencies.average().toInt()
        val jitter = if (latencies.size >= 2) {
            var sumDiff = 0
            for (i in 1 until latencies.size) {
                sumDiff += abs(latencies[i] - latencies[i - 1])
            }
            sumDiff / (latencies.size - 1)
        } else {
            0
        }

        // Real TLS / SNI Handshake timing if enabled and config uses TLS/Reality or port 443
        val shouldTestTls = enableTlsCheck && (
            config.security == "tls" ||
                config.security == "reality" ||
                config.port == 443
            )

        var tlsMs: Int? = null
        var tlsVerified: Boolean? = null
        if (shouldTestTls) {
            val sniHost = config.sni?.takeIf { it.isNotBlank() && !ipLiteralRegex.matches(it) }
                ?: config.host.takeIf { !ipLiteralRegex.matches(it) }
            val tlsResult = runTlsHandshake(resolvedAddress, config.port, sniHost, timeoutMs)
            tlsMs = tlsResult.first
            tlsVerified = tlsResult.second
        }

        ProbeResult(
            status = TestStatus.ONLINE,
            resolvedIp = resolvedIp,
            dnsMs = dnsMs,
            minPingMs = minPing,
            avgPingMs = avgPing,
            jitterMs = jitter,
            successProbes = latencies.size,
            totalProbes = effectiveProbes,
            tlsMs = tlsMs,
            tlsVerified = tlsVerified,
            geoInfo = geoInfo,
            errorMessage = null
        )
    }

    private fun singleTcpProbe(
        address: InetAddress,
        port: Int,
        timeoutMs: Int
    ): Pair<Int?, String?> {
        val socket = Socket()
        return try {
            val start = SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(address, port), timeoutMs)
            val elapsed = (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
            elapsed to null
        } catch (_: SocketTimeoutException) {
            null to "تایم‌اوت (بدون پاسخ)"
        } catch (_: ConnectException) {
            null to "اتصال رد شد (پورت بسته)"
        } catch (_: NoRouteToHostException) {
            null to "مسیر شبکه یافت نشد"
        } catch (e: Exception) {
            null to (e.localizedMessage?.take(48) ?: "خطای اتصال TCP")
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun runTlsHandshake(
        address: InetAddress,
        port: Int,
        sniHost: String?,
        timeoutMs: Int
    ): Pair<Int?, Boolean> {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            rawSocket = Socket()
            rawSocket.connect(InetSocketAddress(address, port), timeoutMs)
            rawSocket.soTimeout = timeoutMs

            val peerHost = sniHost ?: address.hostAddress ?: ""
            sslSocket = diagnosticSslFactory.createSocket(rawSocket, peerHost, port, true) as SSLSocket
            if (!sniHost.isNullOrBlank()) {
                val params = SSLParameters()
                runCatching {
                    params.serverNames = listOf(SNIHostName(sniHost))
                }
                sslSocket.sslParameters = params
            }

            val tlsStart = SystemClock.elapsedRealtime()
            sslSocket.startHandshake()
            val elapsed = (SystemClock.elapsedRealtime() - tlsStart).toInt().coerceAtLeast(1)
            elapsed to true
        } catch (_: Exception) {
            null to false
        } finally {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket?.close() }
        }
    }
}
