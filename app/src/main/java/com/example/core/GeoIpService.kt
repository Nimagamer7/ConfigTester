package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class GeoLocationInfo(
    val ip: String,
    val countryCode: String,
    val countryEnglish: String,
    val countryPersian: String,
    val flagEmoji: String,
    val city: String,
    val region: String,
    val isp: String,
    val asn: String,
    val timezone: String,
    val latitude: Double?,
    val longitude: Double?
)

class GeoIpService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
) {
    private val cache = ConcurrentHashMap<String, GeoLocationInfo>()
    private val rateLimiter = Semaphore(permits = 3)

    suspend fun lookup(ip: String): GeoLocationInfo? = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        if (cleanIp.isEmpty() || isPrivateIp(cleanIp)) return@withContext null

        cache[cleanIp]?.let { return@withContext it }

        rateLimiter.withPermit {
            // Double check after acquiring semaphore
            cache[cleanIp]?.let { return@withPermit it }

            val result = fetchFromIpWhoIs(cleanIp)
                ?: fetchFromFreeIpApi(cleanIp)
                ?: fetchFromIpInfo(cleanIp)

            if (result != null) {
                cache[cleanIp] = result
            }
            result
        }
    }

    fun clearCache() {
        cache.clear()
    }

    private fun fetchFromIpWhoIs(ip: String): GeoLocationInfo? = runCatching {
        val request = Request.Builder()
            .url("https://ipwho.is/$ip")
            .header("User-Agent", "PingYab/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            if (!json.optBoolean("success", false)) return null

            val cc = json.optString("country_code").uppercase()
            val countryEn = json.optString("country")
            val connection = json.optJSONObject("connection")
            val timezoneObj = json.optJSONObject("timezone")
            val asnNum = connection?.optInt("asn", 0) ?: 0

            GeoLocationInfo(
                ip = ip,
                countryCode = cc,
                countryEnglish = countryEn,
                countryPersian = CountryUtils.toPersianName(cc, countryEn),
                flagEmoji = CountryUtils.toFlagEmoji(cc),
                city = json.optString("city").ifBlank { "نامشخص" },
                region = json.optString("region"),
                isp = connection?.optString("isp")?.ifBlank { connection.optString("org") }
                    ?: json.optString("org").ifBlank { "نامشخص" },
                asn = if (asnNum > 0) "AS$asnNum" else "",
                timezone = timezoneObj?.optString("id").orEmpty(),
                latitude = json.optDouble("latitude").takeUnless { it.isNaN() },
                longitude = json.optDouble("longitude").takeUnless { it.isNaN() }
            )
        }
    }.getOrNull()

    private fun fetchFromFreeIpApi(ip: String): GeoLocationInfo? = runCatching {
        val request = Request.Builder()
            .url("https://freeipapi.com/api/json/$ip")
            .header("User-Agent", "PingYab/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            val cc = json.optString("countryCode").uppercase()
            if (cc.isBlank()) return null
            val countryEn = json.optString("countryName")

            GeoLocationInfo(
                ip = ip,
                countryCode = cc,
                countryEnglish = countryEn,
                countryPersian = CountryUtils.toPersianName(cc, countryEn),
                flagEmoji = CountryUtils.toFlagEmoji(cc),
                city = json.optString("cityName").ifBlank { "نامشخص" },
                region = json.optString("regionName"),
                isp = json.optString("asnOrganization").ifBlank { "نامشخص" },
                asn = json.optString("asn").takeIf { it.isNotBlank() }?.let {
                    if (it.startsWith("AS", ignoreCase = true)) it else "AS$it"
                }.orEmpty(),
                timezone = json.optJSONArray("timeZones")?.optString(0).orEmpty(),
                latitude = json.optDouble("latitude").takeUnless { it.isNaN() },
                longitude = json.optDouble("longitude").takeUnless { it.isNaN() }
            )
        }
    }.getOrNull()

    private fun fetchFromIpInfo(ip: String): GeoLocationInfo? = runCatching {
        val request = Request.Builder()
            .url("https://ipinfo.io/$ip/json")
            .header("User-Agent", "PingYab/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            val cc = json.optString("country").uppercase()
            if (cc.isBlank()) return null
            val org = json.optString("org")
            val asn = if (org.startsWith("AS")) org.substringBefore(' ') else ""
            val isp = if (org.startsWith("AS")) org.substringAfter(' ', org) else org
            val locParts = json.optString("loc").split(',')

            GeoLocationInfo(
                ip = ip,
                countryCode = cc,
                countryEnglish = cc,
                countryPersian = CountryUtils.toPersianName(cc, cc),
                flagEmoji = CountryUtils.toFlagEmoji(cc),
                city = json.optString("city").ifBlank { "نامشخص" },
                region = json.optString("region"),
                isp = isp.ifBlank { "نامشخص" },
                asn = asn,
                timezone = json.optString("timezone"),
                latitude = locParts.getOrNull(0)?.toDoubleOrNull(),
                longitude = locParts.getOrNull(1)?.toDoubleOrNull()
            )
        }
    }.getOrNull()

    private fun isPrivateIp(ip: String): Boolean {
        return ip.startsWith("10.") ||
            ip.startsWith("127.") ||
            ip.startsWith("192.168.") ||
            ip == "::1" ||
            ip.startsWith("172.") && ip.split('.').getOrNull(1)?.toIntOrNull()?.let { it in 16..31 } == true
    }
}
