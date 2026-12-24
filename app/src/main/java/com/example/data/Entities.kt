package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "subscriptions",
    indices = [Index(value = ["url"], unique = true)]
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireEpochSeconds: Long = 0L,
    val nodeCount: Int = 0,
    val lastUpdatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "config_nodes",
    indices = [Index(value = ["rawUri"], unique = true)]
)
data class ConfigNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawUri: String,
    val protocol: String,
    val remark: String,
    val host: String,
    val port: Int,
    val security: String,
    val sni: String? = null,
    val transport: String = "tcp",
    val subscriptionId: Long? = null,
    val status: String = "PENDING",
    val resolvedIp: String? = null,
    val dnsMs: Int? = null,
    val minPingMs: Int? = null,
    val avgPingMs: Int? = null,
    val jitterMs: Int? = null,
    val successProbes: Int = 0,
    val totalProbes: Int = 0,
    val tlsMs: Int? = null,
    val tlsVerified: Boolean? = null,
    val testMode: String = "BOTH",
    val realPingMs: Int? = null,
    val httpStatusCode: Int? = null,
    val countryCode: String? = null,
    val countryEnglish: String? = null,
    val countryPersian: String? = null,
    val flagEmoji: String? = null,
    val city: String? = null,
    val region: String? = null,
    val isp: String? = null,
    val asn: String? = null,
    val timezone: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val errorMessage: String? = null,
    val lastTestedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
