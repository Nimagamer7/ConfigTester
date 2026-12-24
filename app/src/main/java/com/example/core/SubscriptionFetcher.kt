package com.example.core

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class SubscriptionFetchResult(
    val url: String,
    val title: String,
    val configs: List<ParsedConfig>,
    val uploadBytes: Long,
    val downloadBytes: Long,
    val totalBytes: Long,
    val expireEpochSeconds: Long
)

class SubscriptionFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    suspend fun fetch(url: String): Result<SubscriptionFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "v2rayNG/1.8.5")
                .header("Accept", "*/*")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("دریافت اشتراک ناموفق بود (کد ${response.code})")
                }
                val bodyText = response.body?.string().orEmpty()
                if (bodyText.isBlank()) {
                    error("پاسخ لینک اشتراک خالی است")
                }

                val configs = ConfigParser.parseBatch(bodyText)
                if (configs.isEmpty()) {
                    error("هیچ کانفیگ معتبری در این لینک پیدا نشد")
                }

                val userInfo = parseUserInfo(response.header("subscription-userinfo"))
                val title = parseProfileTitle(response.header("profile-title"))
                    ?: extractDefaultTitle(cleanUrl)

                SubscriptionFetchResult(
                    url = cleanUrl,
                    title = title,
                    configs = configs,
                    uploadBytes = userInfo.upload,
                    downloadBytes = userInfo.download,
                    totalBytes = userInfo.total,
                    expireEpochSeconds = userInfo.expire
                )
            }
        }
    }

    private data class SubUserInfo(
        val upload: Long = 0L,
        val download: Long = 0L,
        val total: Long = 0L,
        val expire: Long = 0L
    )

    private fun parseUserInfo(header: String?): SubUserInfo {
        if (header.isNullOrBlank()) return SubUserInfo()
        val map = mutableMapOf<String, Long>()
        for (part in header.split(';')) {
            val kv = part.trim().split('=')
            if (kv.size == 2) {
                map[kv[0].trim().lowercase()] = kv[1].trim().toLongOrNull() ?: 0L
            }
        }
        return SubUserInfo(
            upload = map["upload"] ?: 0L,
            download = map["download"] ?: 0L,
            total = map["total"] ?: 0L,
            expire = map["expire"] ?: 0L
        )
    }

    private fun parseProfileTitle(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        return if (trimmed.startsWith("base64:", ignoreCase = true)) {
            val raw = trimmed.substring(7).trim()
            runCatching {
                String(Base64.decode(raw, Base64.DEFAULT), StandardCharsets.UTF_8).trim()
            }.getOrNull()?.takeIf { it.isNotBlank() }
        } else {
            trimmed.takeIf { it.isNotBlank() }
        }
    }

    private fun extractDefaultTitle(url: String): String {
        return runCatching {
            val uri = java.net.URI(url)
            uri.host?.removePrefix("www.") ?: "اشتراک"
        }.getOrDefault("اشتراک")
    }
}
