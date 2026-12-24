package com.example

import android.app.Application
import com.example.core.GeoIpService
import com.example.core.NetworkTester
import com.example.core.SubscriptionFetcher
import com.example.data.AppDatabase
import com.example.data.ScannerRepository
import com.example.data.SettingsRepository

class AppContainer(application: Application) {
    private val database by lazy { AppDatabase.getInstance(application) }
    private val geoIpService by lazy { GeoIpService() }
    private val networkTester by lazy { NetworkTester(geoIpService) }
    private val subscriptionFetcher by lazy { SubscriptionFetcher() }

    val settingsRepository by lazy { SettingsRepository(application) }
    val scannerRepository by lazy {
        ScannerRepository(
            configNodeDao = database.configNodeDao(),
            subscriptionDao = database.subscriptionDao(),
            subscriptionFetcher = subscriptionFetcher,
            networkTester = networkTester,
            geoIpService = geoIpService
        )
    }
}

class PingYabApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
