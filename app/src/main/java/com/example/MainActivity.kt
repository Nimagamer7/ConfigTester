package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ConfigNodeEntity
import com.example.ui.MainViewModel
import com.example.ui.components.NodeDetailSheet
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.theme.PingYabTheme

enum class AppDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    SCANNER("اسکنر", Icons.Rounded.Radar, Icons.Outlined.Radar, "nav_scanner"),
    SUBSCRIPTIONS("اشتراک‌ها", Icons.Rounded.CloudDownload, Icons.Outlined.CloudDownload, "nav_subscriptions"),
    SETTINGS("تنظیمات", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as PingYabApplication).container
        val factory = MainViewModel.Factory(
            scannerRepository = appContainer.scannerRepository,
            settingsRepository = appContainer.settingsRepository
        )

        setContent {
            val viewModel: MainViewModel = viewModel(factory = factory)
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            PingYabTheme(darkTheme = settings.darkTheme) {
                PingYabApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun PingYabApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.SCANNER) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filteredData by viewModel.filteredData.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val allNodes by viewModel.allNodes.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    if (currentDestination != AppDestination.SCANNER) {
        BackHandler {
            currentDestination = AppDestination.SCANNER
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentDestination) {
                        AppDestination.SCANNER -> ScannerScreen(
                            uiState = uiState,
                            testMode = settings.testMode,
                            filteredData = filteredData,
                            subscriptions = subscriptions,
                            onTestModeChange = viewModel::updateTestMode,
                            onInputChange = viewModel::onInputChange,
                            onPasteClick = {
                                val text = readFromClipboard(context)
                                if (!text.isNullOrBlank()) {
                                    viewModel.onInputChange(text)
                                    viewModel.emitMessage("متن از کلیپ‌بورد جای‌گذاری شد.")
                                } else {
                                    viewModel.emitMessage("کلیپ‌بورد خالی است.")
                                }
                            },
                            onClearInput = viewModel::clearInput,
                            onScanClick = viewModel::scanInput,
                            onStopClick = viewModel::stopScan,
                            onRetestAllClick = viewModel::retestAll,
                            onFilterChange = viewModel::setFilter,
                            onSortChange = viewModel::setSort,
                            onCountryToggle = viewModel::toggleCountryFilter,
                            onClearSubscriptionFilter = { viewModel.filterBySubscription(null) },
                            onNodeClick = viewModel::selectNode,
                            onCopyNode = { node ->
                                copyToClipboard(context, "config", node.rawUri)
                                viewModel.emitMessage("کانفیگ کپی شد.")
                            },
                            onRetestNode = viewModel::retestSingle,
                            onCopyAllHealthy = {
                                val healthy = viewModel.getHealthyConfigsText()
                                if (healthy.isNotBlank()) {
                                    copyToClipboard(context, "healthy_configs", healthy)
                                    val count = healthy.lineSequence().count()
                                    viewModel.emitMessage("$count کانفیگ سالم کپی شد.")
                                } else {
                                    viewModel.emitMessage("کانفیگ سالمی برای کپی نیست.")
                                }
                            },
                            onShareReport = {
                                val report = viewModel.getShareSummaryReport()
                                shareText(context, report)
                            }
                        )

                        AppDestination.SUBSCRIPTIONS -> SubscriptionsScreen(
                            subscriptions = subscriptions,
                            allNodes = allNodes,
                            isBusy = uiState.isFetchingSubscription || uiState.isScanning,
                            onRefreshSubscription = { sub ->
                                viewModel.refreshSubscription(sub)
                                currentDestination = AppDestination.SCANNER
                            },
                            onOpenInScanner = { sub ->
                                viewModel.filterBySubscription(sub.id)
                                currentDestination = AppDestination.SCANNER
                            },
                            onCopyUrl = { sub ->
                                copyToClipboard(context, "subscription_url", sub.url)
                                viewModel.emitMessage("لینک اشتراک کپی شد.")
                            },
                            onDeleteSubscription = viewModel::deleteSubscription
                        )

                        AppDestination.SETTINGS -> SettingsScreen(
                            settings = settings,
                            onTestModeChange = viewModel::updateTestMode,
                            onTimeoutChange = viewModel::updateTimeout,
                            onConcurrencyChange = viewModel::updateConcurrency,
                            onProbesChange = viewModel::updateProbes,
                            onTlsToggle = viewModel::updateTlsCheck,
                            onGeoToggle = viewModel::updateGeoLookup,
                            onDarkThemeToggle = viewModel::updateDarkTheme,
                            onClearAll = viewModel::clearAllData
                        )
                    }
                }
            }
        }
    }

    uiState.selectedNode?.let { node ->
        NodeDetailSheet(
            node = node,
            onDismiss = { viewModel.selectNode(null) },
            onCopyUri = {
                copyToClipboard(context, "config", node.rawUri)
                viewModel.emitMessage("کانفیگ کپی شد.")
            },
            onShare = {
                val report = buildSingleNodeReport(node)
                shareText(context, report)
            },
            onRetest = { viewModel.retestSingle(node) },
            onDelete = { viewModel.deleteNode(node) }
        )
    }
}

private fun readFromClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
    return item.coerceToText(context)?.toString()
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری گزارش Config Tester"))
}

private fun buildSingleNodeReport(node: ConfigNodeEntity): String = buildString {
    appendLine("${node.flagEmoji ?: "🌐"} ${node.remark}")
    appendLine("کشور: ${node.countryPersian ?: "نامشخص"} (${node.city ?: "-"})")
    appendLine("پروتکل: ${node.protocol} | ${node.transport.uppercase()} | ${node.security.uppercase()}")
    appendLine("آدرس: ${node.host}:${node.port}")
    appendLine("IP واقعی: ${node.resolvedIp ?: "-"}")
    appendLine("پینگ TCP: ${node.minPingMs?.let { "$it ms" } ?: "-"} (میانگین: ${node.avgPingMs?.let { "$it ms" } ?: "-"})")
    if (node.realPingMs != null) appendLine("تست واقعی (TLS/HTTP): ${node.realPingMs} ms")
    if (node.tlsMs != null) appendLine("TLS: ${node.tlsMs} ms")
    if (node.httpStatusCode != null) appendLine("HTTP: ${node.httpStatusCode}")
    if (!node.isp.isNullOrBlank()) appendLine("ISP: ${node.asn.orEmpty()} ${node.isp}".trim())
    appendLine()
    append(node.rawUri)
}
