package com.example.data

import com.example.core.ConfigParser
import com.example.core.GeoIpService
import com.example.core.NetworkTester
import com.example.core.ParsedConfig
import com.example.core.ProbeResult
import com.example.core.ProxyProtocol
import com.example.core.SubscriptionFetchResult
import com.example.core.SubscriptionFetcher
import kotlinx.coroutines.flow.Flow

class ScannerRepository(
    private val configNodeDao: ConfigNodeDao,
    private val subscriptionDao: SubscriptionDao,
    private val subscriptionFetcher: SubscriptionFetcher,
    private val networkTester: NetworkTester,
    private val geoIpService: GeoIpService
) {
    val allNodes: Flow<List<ConfigNodeEntity>> = configNodeDao.observeAll()
    val allSubscriptions: Flow<List<SubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun fetchSubscription(url: String): Result<SubscriptionFetchResult> {
        return subscriptionFetcher.fetch(url)
    }

    suspend fun upsertSubscription(result: SubscriptionFetchResult): Long {
        val existing = subscriptionDao.getByUrl(result.url)
        return if (existing != null) {
            val updated = existing.copy(
                title = result.title,
                uploadBytes = result.uploadBytes,
                downloadBytes = result.downloadBytes,
                totalBytes = result.totalBytes,
                expireEpochSeconds = result.expireEpochSeconds,
                nodeCount = result.configs.size,
                lastUpdatedAt = System.currentTimeMillis()
            )
            subscriptionDao.update(updated)
            existing.id
        } else {
            subscriptionDao.insert(
                SubscriptionEntity(
                    title = result.title,
                    url = result.url,
                    uploadBytes = result.uploadBytes,
                    downloadBytes = result.downloadBytes,
                    totalBytes = result.totalBytes,
                    expireEpochSeconds = result.expireEpochSeconds,
                    nodeCount = result.configs.size,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun saveParsedConfigs(
        configs: List<ParsedConfig>,
        subscriptionId: Long? = null
    ): List<ConfigNodeEntity> {
        val saved = mutableListOf<ConfigNodeEntity>()
        val now = System.currentTimeMillis()
        for ((index, cfg) in configs.withIndex()) {
            val existing = configNodeDao.getByRawUri(cfg.rawUri)
            if (existing != null) {
                val refreshed = existing.copy(
                    remark = cfg.remark,
                    subscriptionId = subscriptionId ?: existing.subscriptionId,
                    status = "PENDING",
                    errorMessage = null
                )
                configNodeDao.update(refreshed)
                saved.add(refreshed)
            } else {
                val entity = ConfigNodeEntity(
                    rawUri = cfg.rawUri,
                    protocol = cfg.protocol.name,
                    remark = cfg.remark,
                    host = cfg.host,
                    port = cfg.port,
                    security = cfg.security,
                    sni = cfg.sni,
                    transport = cfg.transport,
                    subscriptionId = subscriptionId,
                    status = "PENDING",
                    createdAt = now - index // preserve original order descending
                )
                val id = configNodeDao.insert(entity)
                saved.add(entity.copy(id = id))
            }
        }
        return saved
    }

    suspend fun markTesting(node: ConfigNodeEntity) {
        configNodeDao.update(node.copy(status = "TESTING", errorMessage = null))
    }

    suspend fun testAndPersist(
        node: ConfigNodeEntity,
        settings: ScannerSettings
    ): ProbeResult {
        val protocol = runCatching { ProxyProtocol.valueOf(node.protocol) }
            .getOrDefault(ProxyProtocol.ENDPOINT)
        val parsed = ParsedConfig(
            rawUri = node.rawUri,
            protocol = protocol,
            remark = node.remark,
            host = node.host,
            port = node.port,
            security = node.security,
            sni = node.sni,
            transport = node.transport,
            subscriptionId = node.subscriptionId
        )

        val result = networkTester.runRealTest(
            config = parsed,
            testMode = settings.testMode,
            timeoutMs = settings.timeoutMs,
            probesCount = settings.probesPerNode,
            enableTlsCheck = settings.enableTlsCheck,
            enableGeoLookup = settings.enableGeoLookup
        )

        configNodeDao.update(
            node.copy(
                status = result.status.name,
                resolvedIp = result.resolvedIp,
                dnsMs = result.dnsMs,
                minPingMs = result.minPingMs,
                avgPingMs = result.avgPingMs,
                jitterMs = result.jitterMs,
                successProbes = result.successProbes,
                totalProbes = result.totalProbes,
                tlsMs = result.tlsMs,
                tlsVerified = result.tlsVerified,
                testMode = result.testMode.name,
                realPingMs = result.realPingMs,
                httpStatusCode = result.httpStatusCode,
                countryCode = result.geoInfo?.countryCode ?: node.countryCode,
                countryEnglish = result.geoInfo?.countryEnglish ?: node.countryEnglish,
                countryPersian = result.geoInfo?.countryPersian ?: node.countryPersian,
                flagEmoji = result.geoInfo?.flagEmoji ?: node.flagEmoji,
                city = result.geoInfo?.city ?: node.city,
                region = result.geoInfo?.region ?: node.region,
                isp = result.geoInfo?.isp ?: node.isp,
                asn = result.geoInfo?.asn ?: node.asn,
                timezone = result.geoInfo?.timezone ?: node.timezone,
                latitude = result.geoInfo?.latitude ?: node.latitude,
                longitude = result.geoInfo?.longitude ?: node.longitude,
                errorMessage = result.errorMessage,
                lastTestedAt = System.currentTimeMillis()
            )
        )
        return result
    }

    suspend fun getNodesBySubscription(subId: Long): List<ConfigNodeEntity> {
        return configNodeDao.getBySubscription(subId)
    }

    suspend fun getAllNodesSnapshot(): List<ConfigNodeEntity> = configNodeDao.getAll()

    suspend fun deleteNode(id: Long) = configNodeDao.deleteById(id)

    suspend fun deleteSubscription(id: Long) {
        configNodeDao.deleteBySubscription(id)
        subscriptionDao.deleteById(id)
    }

    suspend fun clearAll() {
        configNodeDao.deleteAll()
        subscriptionDao.deleteAll()
        geoIpService.clearCache()
    }

    fun isSubscriptionUrl(input: String): Boolean = ConfigParser.isSubscriptionUrl(input)

    fun parseBatch(rawInput: String, subscriptionId: Long? = null): List<ParsedConfig> =
        ConfigParser.parseBatch(rawInput, subscriptionId)
}
