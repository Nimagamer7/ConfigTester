package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.CountryUtils
import com.example.core.TestMode
import com.example.core.TestStatus
import com.example.data.ConfigNodeEntity
import com.example.data.ScannerRepository
import com.example.data.ScannerSettings
import com.example.data.SettingsRepository
import com.example.data.SubscriptionEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

enum class NodeFilter(val label: String) {
    ALL("همه"),
    ONLINE("سالم"),
    FAILED("ناموفق"),
    TLS("TLS"),
    UDP("UDP")
}

enum class NodeSort(val label: String) {
    PING("کمترین پینگ"),
    RECENT("جدیدترین"),
    COUNTRY("کشور"),
    NAME("نام")
}

data class CountrySummary(
    val countryCode: String,
    val countryPersian: String,
    val flagEmoji: String,
    val totalCount: Int,
    val onlineCount: Int,
    val bestPingMs: Int?
)

data class ScanStats(
    val total: Int = 0,
    val online: Int = 0,
    val failed: Int = 0,
    val udp: Int = 0,
    val testing: Int = 0,
    val countriesCount: Int = 0
)

data class ScannerUiState(
    val inputText: String = "",
    val filter: NodeFilter = NodeFilter.ALL,
    val sort: NodeSort = NodeSort.PING,
    val selectedCountryCode: String? = null,
    val selectedSubscriptionFilterId: Long? = null,
    val isFetchingSubscription: Boolean = false,
    val isScanning: Boolean = false,
    val scanCompleted: Int = 0,
    val scanTotal: Int = 0,
    val selectedNode: ConfigNodeEntity? = null
)

data class FilteredScannerData(
    val nodes: List<ConfigNodeEntity> = emptyList(),
    val countrySummaries: List<CountrySummary> = emptyList(),
    val stats: ScanStats = ScanStats()
)

class MainViewModel(
    private val scannerRepository: ScannerRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val settings: StateFlow<ScannerSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ScannerSettings()
        )

    val subscriptions: StateFlow<List<SubscriptionEntity>> = scannerRepository.allSubscriptions
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allNodes: StateFlow<List<ConfigNodeEntity>> = scannerRepository.allNodes
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val filteredData: StateFlow<FilteredScannerData> = combine(
        scannerRepository.allNodes,
        _uiState
    ) { nodes, state ->
        val scopedNodes = if (state.selectedSubscriptionFilterId != null) {
            nodes.filter { it.subscriptionId == state.selectedSubscriptionFilterId }
        } else {
            nodes
        }

        val stats = ScanStats(
            total = scopedNodes.size,
            online = scopedNodes.count { it.status == TestStatus.ONLINE.name },
            failed = scopedNodes.count { it.status == TestStatus.FAILED.name },
            udp = scopedNodes.count { it.status == TestStatus.UDP_CHECK.name },
            testing = scopedNodes.count { it.status == TestStatus.TESTING.name },
            countriesCount = scopedNodes.mapNotNull { it.countryCode?.takeIf(String::isNotBlank) }.distinct().size
        )

        val countrySummaries = scopedNodes
            .filter { !it.countryCode.isNullOrBlank() }
            .groupBy { it.countryCode!!.uppercase() }
            .map { (cc, list) ->
                val onlineList = list.filter { it.status == TestStatus.ONLINE.name && it.minPingMs != null }
                CountrySummary(
                    countryCode = cc,
                    countryPersian = list.firstNotNullOfOrNull { it.countryPersian }
                        ?: CountryUtils.toPersianName(cc, list.firstNotNullOfOrNull { it.countryEnglish }),
                    flagEmoji = list.firstNotNullOfOrNull { it.flagEmoji } ?: CountryUtils.toFlagEmoji(cc),
                    totalCount = list.size,
                    onlineCount = onlineList.size,
                    bestPingMs = onlineList.minOfOrNull { it.minPingMs!! }
                )
            }
            .sortedWith(
                compareByDescending<CountrySummary> { it.onlineCount }
                    .thenBy { it.bestPingMs ?: Int.MAX_VALUE }
            )

        val filtered = scopedNodes.filter { node ->
            val matchesCountry = state.selectedCountryCode == null ||
                node.countryCode?.equals(state.selectedCountryCode, ignoreCase = true) == true

            val matchesFilter = when (state.filter) {
                NodeFilter.ALL -> true
                NodeFilter.ONLINE -> node.status == TestStatus.ONLINE.name
                NodeFilter.FAILED -> node.status == TestStatus.FAILED.name
                NodeFilter.TLS -> node.security.equals("tls", true) || node.security.equals("reality", true)
                NodeFilter.UDP -> node.status == TestStatus.UDP_CHECK.name ||
                    node.protocol in setOf("HYSTERIA2", "TUIC", "WIREGUARD")
            }
            matchesCountry && matchesFilter
        }

        val sorted = when (state.sort) {
            NodeSort.PING -> filtered.sortedWith(
                compareBy<ConfigNodeEntity>(
                    {
                        when (it.status) {
                            TestStatus.ONLINE.name -> 0
                            TestStatus.TESTING.name -> 1
                            TestStatus.UDP_CHECK.name -> 2
                            TestStatus.PENDING.name -> 3
                            else -> 4
                        }
                    },
                    { it.minPingMs ?: Int.MAX_VALUE },
                    { it.remark.lowercase() }
                )
            )
            NodeSort.RECENT -> filtered.sortedByDescending { it.lastTestedAt.takeIf { t -> t > 0 } ?: it.createdAt }
            NodeSort.COUNTRY -> filtered.sortedWith(
                compareBy<ConfigNodeEntity>(
                    { it.countryPersian ?: "ی" },
                    { it.minPingMs ?: Int.MAX_VALUE }
                )
            )
            NodeSort.NAME -> filtered.sortedBy { it.remark.lowercase() }
        }

        FilteredScannerData(
            nodes = sorted,
            countrySummaries = countrySummaries,
            stats = stats
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FilteredScannerData()
    )

    private var scanJob: Job? = null

    fun onInputChange(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun clearInput() {
        _uiState.update { it.copy(inputText = "") }
    }

    fun setFilter(filter: NodeFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setSort(sort: NodeSort) {
        _uiState.update { it.copy(sort = sort) }
    }

    fun toggleCountryFilter(countryCode: String?) {
        _uiState.update { current ->
            val next = if (current.selectedCountryCode == countryCode) null else countryCode
            current.copy(selectedCountryCode = next)
        }
    }

    fun filterBySubscription(subscriptionId: Long?) {
        _uiState.update {
            it.copy(
                selectedSubscriptionFilterId = subscriptionId,
                selectedCountryCode = null,
                filter = NodeFilter.ALL
            )
        }
    }

    fun selectNode(node: ConfigNodeEntity?) {
        _uiState.update { it.copy(selectedNode = node) }
    }

    fun scanInput() {
        val raw = _uiState.value.inputText.trim()
        if (raw.isEmpty()) {
            emitMessage("لطفاً یک کانفیگ یا لینک اشتراک وارد کنید.")
            return
        }

        if (scannerRepository.isSubscriptionUrl(raw)) {
            fetchAndScanSubscription(raw)
        } else {
            val parsed = scannerRepository.parseBatch(raw)
            if (parsed.isEmpty()) {
                emitMessage("هیچ کانفیگ معتبری شناسایی نشد. فرمت لینک را بررسی کنید.")
                return
            }
            viewModelScope.launch {
                val saved = scannerRepository.saveParsedConfigs(parsed, subscriptionId = null)
                _uiState.update {
                    it.copy(
                        inputText = "",
                        selectedSubscriptionFilterId = null,
                        selectedCountryCode = null,
                        filter = NodeFilter.ALL
                    )
                }
                emitMessage("${saved.size} کانفیگ شناسایی شد. تست واقعی آغاز شد…")
                runBatchScan(saved)
            }
        }
    }

    fun refreshSubscription(sub: SubscriptionEntity) {
        fetchAndScanSubscription(sub.url, filterToSub = true)
    }

    private fun fetchAndScanSubscription(url: String, filterToSub: Boolean = true) {
        if (_uiState.value.isFetchingSubscription) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingSubscription = true) }
            val result = scannerRepository.fetchSubscription(url)
            _uiState.update { it.copy(isFetchingSubscription = false) }

            result.onSuccess { fetchResult ->
                val subId = scannerRepository.upsertSubscription(fetchResult)
                val savedNodes = scannerRepository.saveParsedConfigs(
                    configs = fetchResult.configs,
                    subscriptionId = subId
                )
                _uiState.update {
                    it.copy(
                        inputText = if (it.inputText.trim() == url.trim()) "" else it.inputText,
                        selectedSubscriptionFilterId = if (filterToSub) subId else it.selectedSubscriptionFilterId,
                        selectedCountryCode = null,
                        filter = NodeFilter.ALL
                    )
                }
                emitMessage("${savedNodes.size} کانفیگ از «${fetchResult.title}» دریافت شد.")
                runBatchScan(savedNodes)
            }.onFailure { err ->
                emitMessage(err.message ?: "خطا در دریافت لینک اشتراک.")
            }
        }
    }

    fun retestAll() {
        viewModelScope.launch {
            val currentList = filteredData.value.nodes.ifEmpty { scannerRepository.getAllNodesSnapshot() }
            if (currentList.isEmpty()) {
                emitMessage("کانفیگی برای تست مجدد وجود ندارد.")
                return@launch
            }
            emitMessage("تست مجدد ${currentList.size} کانفیگ آغاز شد…")
            runBatchScan(currentList)
        }
    }

    fun retestSingle(node: ConfigNodeEntity) {
        viewModelScope.launch {
            val currentSettings = settings.value
            scannerRepository.markTesting(node)
            val result = scannerRepository.testAndPersist(node, currentSettings)
            val updated = scannerRepository.getAllNodesSnapshot().find { it.id == node.id }
            if (_uiState.value.selectedNode?.id == node.id && updated != null) {
                _uiState.update { it.copy(selectedNode = updated) }
            }
            when (result.status) {
                TestStatus.ONLINE -> {
                    val metrics = buildString {
                        if (result.minPingMs != null) append("TCP ${result.minPingMs}ms")
                        if (result.realPingMs != null && result.testMode != TestMode.TCP) {
                            if (isNotEmpty()) append(" · ")
                            append("واقعی ${result.realPingMs}ms")
                        }
                    }
                    emitMessage("$metrics · ${result.geoInfo?.countryPersian ?: "موقعیت نامشخص"}")
                }
                TestStatus.UDP_CHECK -> emitMessage("پروتکل UDP · IP و لوکیشن به‌روزرسانی شد.")
                else -> emitMessage(result.errorMessage ?: "اتصال برقرار نشد.")
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(isScanning = false) }
        emitMessage("اسکن متوقف شد.")
    }

    private fun runBatchScan(nodes: List<ConfigNodeEntity>) {
        scanJob?.cancel()
        val currentSettings = settings.value
        val semaphore = Semaphore(currentSettings.concurrency.coerceIn(2, 16))
        val completed = AtomicInteger(0)

        _uiState.update {
            it.copy(
                isScanning = true,
                scanCompleted = 0,
                scanTotal = nodes.size
            )
        }

        scanJob = viewModelScope.launch {
            try {
                // Mark all queued nodes as TESTING upfront so progress feels immediate
                nodes.forEach { scannerRepository.markTesting(it) }

                coroutineScope {
                    nodes.forEach { node ->
                        launch {
                            semaphore.withPermit {
                                scannerRepository.testAndPersist(node, currentSettings)
                                val done = completed.incrementAndGet()
                                _uiState.update { it.copy(scanCompleted = done) }
                            }
                        }
                    }
                }
                emitMessage("تست واقعی ${nodes.size} کانفیگ کامل شد.")
            } catch (_: CancellationException) {
                // Expected when user taps Stop or starts a new scan
            } finally {
                _uiState.update { it.copy(isScanning = false) }
            }
        }
    }

    fun deleteNode(node: ConfigNodeEntity) {
        viewModelScope.launch {
            scannerRepository.deleteNode(node.id)
            if (_uiState.value.selectedNode?.id == node.id) {
                _uiState.update { it.copy(selectedNode = null) }
            }
            emitMessage("کانفیگ حذف شد.")
        }
    }

    fun deleteSubscription(sub: SubscriptionEntity) {
        viewModelScope.launch {
            scannerRepository.deleteSubscription(sub.id)
            if (_uiState.value.selectedSubscriptionFilterId == sub.id) {
                _uiState.update { it.copy(selectedSubscriptionFilterId = null) }
            }
            emitMessage("اشتراک «${sub.title}» حذف شد.")
        }
    }

    fun clearAllData() {
        scanJob?.cancel()
        viewModelScope.launch {
            scannerRepository.clearAll()
            _uiState.update {
                it.copy(
                    isScanning = false,
                    scanCompleted = 0,
                    scanTotal = 0,
                    selectedCountryCode = null,
                    selectedSubscriptionFilterId = null,
                    selectedNode = null
                )
            }
            emitMessage("تمام تاریخچه و کش پاکسازی شد.")
        }
    }

    fun getHealthyConfigsText(): String {
        val list = filteredData.value.nodes.filter { it.status == TestStatus.ONLINE.name }
        return list.joinToString("\n") { it.rawUri }
    }

    fun getShareSummaryReport(): String {
        val data = filteredData.value
        val online = data.nodes.filter { it.status == TestStatus.ONLINE.name }
        val builder = StringBuilder()
        builder.appendLine("گزارش Config Tester (${data.stats.online} سالم از ${data.stats.total})")
        builder.appendLine()
        online.take(30).forEachIndexed { idx, node ->
            val flag = node.flagEmoji ?: "🌐"
            val country = node.countryPersian ?: "نامشخص"
            val city = node.city?.takeIf { it != "نامشخص" }?.let { " - $it" }.orEmpty()
            val tcpPart = node.minPingMs?.let { "TCP ${it}ms" } ?: "TCP -"
            val realPart = node.realPingMs?.let { " | واقعی ${it}ms" }.orEmpty()
            builder.appendLine("${idx + 1}. $flag $country$city | ${node.protocol} | $tcpPart$realPart | ${node.resolvedIp ?: node.host}")
        }
        return builder.toString().trim()
    }

    fun updateTestMode(mode: TestMode) {
        viewModelScope.launch { settingsRepository.setTestMode(mode) }
    }

    fun updateTimeout(value: Int) {
        viewModelScope.launch { settingsRepository.setTimeoutMs(value) }
    }

    fun updateConcurrency(value: Int) {
        viewModelScope.launch { settingsRepository.setConcurrency(value) }
    }

    fun updateProbes(value: Int) {
        viewModelScope.launch { settingsRepository.setProbesPerNode(value) }
    }

    fun updateTlsCheck(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEnableTlsCheck(enabled) }
    }

    fun updateGeoLookup(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEnableGeoLookup(enabled) }
    }

    fun updateDarkTheme(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDarkTheme(enabled) }
    }

    fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    class Factory(
        private val scannerRepository: ScannerRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(scannerRepository, settingsRepository) as T
        }
    }
}
