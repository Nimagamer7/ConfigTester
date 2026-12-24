package com.example.core

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.abs

enum class TestMode(val label: String, val shortLabel: String, val description: String) {
    BOTH("هر دو (واقعی + TCP)", "هر دو", "مقایسه هم‌زمان پینگ خام TCP با تست واقعی TLS/HTTP"),
    REAL("تست واقعی", "واقعی", "بررسی DNS، اتصال TCP، هندشیک TLS/SNI و پاسخ HTTP"),
    TCP("تست TCP", "TCP", "تست سریع پینگ خام TCP و تشخیص لوکیشن سرور")
}

enum class TestStatus {
    PENDING,
    TESTING,
    ONLINE,
    UDP_CHECK,
    FAILED
}

data class ProbeResult(
    val status: TestStatus,
    val testMode: TestMode,
    val resolvedIp: String?,
    val dnsMs: Int?,
    val minPingMs: Int?,
    val avgPingMs: Int?,
    val jitterMs: Int?,
    val successProbes: Int,
    val totalProbes: Int,
    val tlsMs: Int?,
    val tlsVerified: Boolean?,
    val realPingMs: Int?,
    val httpStatusCode: Int?,
    val geoInfo: GeoLocationInfo?,
    val errorMessage: String?
)

class NetworkTester(
    private val geoIpService: GeoIpService
) {
    private val ipLiteralRegex = Regex("""^(\d{1,3}\.){3}\d{1,3}$|^[0-9a-fA-F:]+$""")
    private val httpStatusRegex = Regex("""HTTP/\d\.\d\s+(\d{3})""")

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
        testMode: TestMode,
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
                testMode = testMode,
                resolvedIp = null,
                dnsMs = null,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = probesCount,
                tlsMs = null,
                tlsVerified = null,
                realPingMs = null,
                httpStatusCode = null,
                geoInfo = null,
                errorMessage = "خطای DNS: دامنه پیدا نشد"
            )
        } catch (e: Exception) {
            return@withContext ProbeResult(
                status = TestStatus.FAILED,
                testMode = testMode,
                resolvedIp = null,
                dnsMs = null,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = probesCount,
                tlsMs = null,
                tlsVerified = null,
                realPingMs = null,
                httpStatusCode = null,
                geoInfo = null,
                errorMessage = "خطای شبکه: ${e.javaClass.simpleName}"
            )
        }

        val resolvedIp = resolvedAddress.hostAddress ?: config.host.trim()

        // Lookup GeoIP for the resolved real IP
        val geoInfo = if (enableGeoLookup) {
            geoIpService.lookup(resolvedIp)
        } else {
            null
        }

        // Honest handling for UDP-based protocols (Hysteria2 / TUIC / WireGuard)
        if (config.protocol.isUdpOnly) {
            return@withContext ProbeResult(
                status = TestStatus.UDP_CHECK,
                testMode = testMode,
                resolvedIp = resolvedIp,
                dnsMs = dnsMs,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = 0,
                tlsMs = null,
                tlsVerified = null,
                realPingMs = null,
                httpStatusCode = null,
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
                testMode = testMode,
                resolvedIp = resolvedIp,
                dnsMs = dnsMs,
                minPingMs = null,
                avgPingMs = null,
                jitterMs = null,
                successProbes = 0,
                totalProbes = effectiveProbes,
                tlsMs = null,
                tlsVerified = null,
                realPingMs = null,
                httpStatusCode = null,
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

        // Pure TCP mode returns right after TCP connect probes + GeoIP
        if (testMode == TestMode.TCP) {
            return@withContext ProbeResult(
                status = TestStatus.ONLINE,
                testMode = testMode,
                resolvedIp = resolvedIp,
                dnsMs = dnsMs,
                minPingMs = minPing,
                avgPingMs = avgPing,
                jitterMs = jitter,
                successProbes = latencies.size,
                totalProbes = effectiveProbes,
                tlsMs = null,
                tlsVerified = null,
                realPingMs = null,
                httpStatusCode = null,
                geoInfo = geoInfo,
                errorMessage = null
            )
        }

        // Real / Both mode: TLS/SNI handshake + lightweight HTTP/HTTPS application-layer delay test
        val isTlsConfig = config.security == "tls" || config.security == "reality" || config.port == 443
        val shouldTestTls = (enableTlsCheck || testMode == TestMode.REAL || testMode == TestMode.BOTH) && isTlsConfig
        val hostHeader = config.sni?.takeIf { it.isNotBlank() } ?: config.host.trim()
        val sniHost = hostHeader.takeIf { !ipLiteralRegex.matches(it) }

        var tlsMs: Int? = null
        var tlsVerified: Boolean? = null
        var realPingMs: Int? = null
        var httpStatusCode: Int? = null

        if (shouldTestTls) {
            val realRes = runRealTlsHttpProbe(
                address = resolvedAddress,
                port = config.port,
                sniHost = sniHost,
                hostHeader = hostHeader,
                timeoutMs = timeoutMs
            )
            tlsMs = realRes.tlsMs
            tlsVerified = realRes.tlsVerified
            realPingMs = realRes.totalRealMs
            httpStatusCode = realRes.httpStatusCode
        } else if (config.transport == "ws" || config.transport == "http" || config.transport == "xhttp" ||
            config.port == 80 || config.port == 8080 || config.port == 8880 || config.port == 2052 || config.port == 2082
        ) {
            val httpRes = runPlainHttpProbe(
                address = resolvedAddress,
                port = config.port,
                hostHeader = hostHeader,
                timeoutMs = timeoutMs
            )
            realPingMs = httpRes.first
            httpStatusCode = httpRes.second
        } else {
            // Non-TLS raw TCP protocol (e.g. plain Shadowsocks / VMess TCP): real delay mirrors TCP connect RTT
            realPingMs = avgPing
        }

        // If user explicitly chose REAL mode only and TLS handshake failed completely, mark cleanly
        val finalStatus = if (testMode == TestMode.REAL && shouldTestTls && tlsVerified == false) {
            TestStatus.FAILED
        } else {
            TestStatus.ONLINE
        }
        val finalError = if (finalStatus == TestStatus.FAILED) {
            "پورت TCP باز است اما هندشیک TLS/SNI ناموفق بود"
        } else {
            null
        }

        ProbeResult(
            status = finalStatus,
            testMode = testMode,
            resolvedIp = resolvedIp,
            dnsMs = dnsMs,
            minPingMs = minPing,
            avgPingMs = avgPing,
            jitterMs = jitter,
            successProbes = latencies.size,
            totalProbes = effectiveProbes,
            tlsMs = tlsMs,
            tlsVerified = tlsVerified,
            realPingMs = realPingMs,
            httpStatusCode = httpStatusCode,
            geoInfo = geoInfo,
            errorMessage = finalError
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

    private data class RealTlsProbeResult(
        val tlsMs: Int?,
        val tlsVerified: Boolean,
        val totalRealMs: Int?,
        val httpStatusCode: Int?
    )

    private fun runRealTlsHttpProbe(
        address: InetAddress,
        port: Int,
        sniHost: String?,
        hostHeader: String,
        timeoutMs: Int
    ): RealTlsProbeResult {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            val totalStart = SystemClock.elapsedRealtime()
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
            val tlsElapsed = (SystemClock.elapsedRealtime() - tlsStart).toInt().coerceAtLeast(1)

            // Attempt lightweight HTTP HEAD probe over the established TLS session for true app-layer RTT
            var httpCode: Int? = null
            var totalRealMs = (SystemClock.elapsedRealtime() - totalStart).toInt().coerceAtLeast(1)
            runCatching {
                sslSocket.soTimeout = timeoutMs.coerceAtMost(2500)
                val req = "HEAD / HTTP/1.1\r\nHost: $hostHeader\r\nUser-Agent: Mozilla/5.0\r\nConnection: close\r\n\r\n"
                val out = sslSocket.outputStream
                out.write(req.toByteArray(StandardCharsets.US_ASCII))
                out.flush()

                val reader = BufferedReader(InputStreamReader(sslSocket.inputStream, StandardCharsets.US_ASCII))
                val statusLine = reader.readLine()
                if (!statusLine.isNullOrBlank()) {
                    httpCode = httpStatusRegex.find(statusLine)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    totalRealMs = (SystemClock.elapsedRealtime() - totalStart).toInt().coerceAtLeast(1)
                }
            }

            RealTlsProbeResult(
                tlsMs = tlsElapsed,
                tlsVerified = true,
                totalRealMs = totalRealMs,
                httpStatusCode = httpCode
            )
        } catch (_: Exception) {
            RealTlsProbeResult(
                tlsMs = null,
                tlsVerified = false,
                totalRealMs = null,
                httpStatusCode = null
            )
        } finally {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket?.close() }
        }
    }

    private fun runPlainHttpProbe(
        address: InetAddress,
        port: Int,
        hostHeader: String,
        timeoutMs: Int
    ): Pair<Int?, Int?> {
        val socket = Socket()
        return try {
            val start = SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(address, port), timeoutMs)
            socket.soTimeout = timeoutMs.coerceAtMost(2500)

            val req = "HEAD / HTTP/1.1\r\nHost: $hostHeader\r\nUser-Agent: Mozilla/5.0\r\nConnection: close\r\n\r\n"
            socket.outputStream.write(req.toByteArray(StandardCharsets.US_ASCII))
            socket.outputStream.flush()

            val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.US_ASCII))
            val statusLine = reader.readLine()
            val elapsed = (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
            val code = statusLine?.let { httpStatusRegex.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
            if (code != null) elapsed to code else elapsed to null
        } catch (_: Exception) {
            null to null
        } finally {
            runCatching { socket.close() }
        }
    }
}
