package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.TestMode
import com.example.data.ConfigNodeEntity
import com.example.data.SubscriptionEntity
import com.example.ui.FilteredScannerData
import com.example.ui.NodeFilter
import com.example.ui.NodeSort
import com.example.ui.ScannerUiState
import com.example.ui.components.ConfigNodeCard
import com.example.ui.components.CountrySummaryChip
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.HeroRadarBanner
import com.example.ui.components.StatsSummaryRow
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalRadarColors

@Composable
fun ScannerScreen(
    uiState: ScannerUiState,
    testMode: TestMode,
    filteredData: FilteredScannerData,
    subscriptions: List<SubscriptionEntity>,
    onTestModeChange: (TestMode) -> Unit,
    onInputChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClearInput: () -> Unit,
    onScanClick: () -> Unit,
    onStopClick: () -> Unit,
    onRetestAllClick: () -> Unit,
    onFilterChange: (NodeFilter) -> Unit,
    onSortChange: (NodeSort) -> Unit,
    onCountryToggle: (String?) -> Unit,
    onClearSubscriptionFilter: () -> Unit,
    onNodeClick: (ConfigNodeEntity) -> Unit,
    onCopyNode: (ConfigNodeEntity) -> Unit,
    onRetestNode: (ConfigNodeEntity) -> Unit,
    onCopyAllHealthy: () -> Unit,
    onShareReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val radar = LocalRadarColors.current
    val activeSubscription = subscriptions.find { it.id == uiState.selectedSubscriptionFilterId }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hero") {
                HeroRadarBanner(
                    isScanning = uiState.isScanning || uiState.isFetchingSubscription,
                    scanCompleted = uiState.scanCompleted,
                    scanTotal = uiState.scanTotal
                )
            }

            item(key = "input_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, radar.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "ورودی کانفیگ یا لینک اشتراک",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = onPasteClick,
                                    modifier = Modifier.testTag("paste_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_paste))
                                }

                                if (uiState.inputText.isNotEmpty()) {
                                    IconButton(
                                        onClick = onClearInput,
                                        modifier = Modifier.testTag("clear_input_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = stringResource(R.string.action_clear),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = uiState.inputText,
                                onValueChange = onInputChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("config_input_field"),
                                placeholder = {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                        Text(
                                            text = "https://sub.example.com/... یا vless:// · vmess:// · trojan:// · ss:// · hy2://",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                        )
                                    }
                                },
                                textStyle = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = radar.cardBorder,
                                    focusedContainerColor = MaterialTheme.colorScheme.background,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.background
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val modeOptions = listOf(TestMode.BOTH, TestMode.REAL, TestMode.TCP)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                modeOptions.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = testMode == mode,
                                        onClick = { onTestModeChange(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = modeOptions.size
                                        ),
                                        modifier = Modifier.testTag("test_mode_${mode.name}")
                                    ) {
                                        Text(
                                            text = mode.shortLabel,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                            Text(
                                text = testMode.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (uiState.isScanning) {
                                Button(
                                    onClick = onStopClick,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("stop_scan_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = radar.offline,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    )
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_stop))
                                }
                            } else {
                                Button(
                                    onClick = onScanClick,
                                    enabled = !uiState.isFetchingSubscription,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scan_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    if (uiState.isFetchingSubscription) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("دریافت اشتراک…")
                                    } else {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_scan))
                                    }
                                }
                            }

                            if (filteredData.stats.total > 0) {
                                OutlinedButton(
                                    onClick = onRetestAllClick,
                                    enabled = !uiState.isFetchingSubscription,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("retest_all_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, radar.cardBorder)
                                ) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.action_retest_all),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = uiState.isScanning && uiState.scanTotal > 0) {
                            Column(modifier = Modifier.padding(top = 12.dp)) {
                                val progress = (uiState.scanCompleted.toFloat() / uiState.scanTotal.coerceAtLeast(1))
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "پیشرفت اسکن: ${uiState.scanCompleted} از ${uiState.scanTotal}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${(progress * 100).toInt()}٪",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (activeSubscription != null) {
                item(key = "active_sub_banner") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "نمایش اشتراک: ${activeSubscription.title}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onClearSubscriptionFilter,
                                modifier = Modifier.testTag("clear_sub_filter_button")
                            ) {
                                Text("نمایش همه")
                            }
                        }
                    }
                }
            }

            if (filteredData.stats.total > 0) {
                item(key = "stats") {
                    StatsSummaryRow(stats = filteredData.stats)
                }

                if (filteredData.countrySummaries.isNotEmpty()) {
                    item(key = "countries_strip") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "موقعیت‌های شناسایی‌شده (برای فیلتر لمس کنید)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = filteredData.countrySummaries,
                                    key = { it.countryCode }
                                ) { summary ->
                                    CountrySummaryChip(
                                        summary = summary,
                                        selected = uiState.selectedCountryCode.equals(summary.countryCode, ignoreCase = true),
                                        onClick = { onCountryToggle(summary.countryCode) }
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "filters_and_export") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NodeFilter.entries.forEach { filter ->
                                val selected = uiState.filter == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = { onFilterChange(filter) },
                                    label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("filter_chip_${filter.name}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                OutlinedButton(
                                    onClick = { sortMenuExpanded = true },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, radar.cardBorder),
                                    modifier = Modifier.testTag("sort_button")
                                ) {
                                    Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(uiState.sort.label, style = MaterialTheme.typography.labelMedium)
                                }

                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    NodeSort.entries.forEach { sortOption ->
                                        DropdownMenuItem(
                                            text = { Text(sortOption.label) },
                                            onClick = {
                                                onSortChange(sortOption)
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = onCopyAllHealthy,
                                    enabled = filteredData.stats.online > 0,
                                    modifier = Modifier.testTag("copy_healthy_button")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_copy_healthy))
                                }

                                IconButton(
                                    onClick = onShareReport,
                                    enabled = filteredData.stats.online > 0,
                                    modifier = Modifier.testTag("share_report_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.Share,
                                        contentDescription = stringResource(R.string.action_share),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredData.nodes.isEmpty()) {
                item(key = "empty") {
                    EmptyRadarState(
                        title = if (filteredData.stats.total == 0) {
                            stringResource(R.string.empty_scanner_title)
                        } else {
                            "نتیجه‌ای با این فیلتر پیدا نشد"
                        },
                        subtitle = if (filteredData.stats.total == 0) {
                            stringResource(R.string.empty_scanner_subtitle)
                        } else {
                            "فیلتر وضعیت یا کشور را تغییر دهید تا کانفیگ‌های دیگر نمایش داده شوند."
                        }
                    )
                }
            } else {
                items(
                    items = filteredData.nodes,
                    key = { it.id }
                ) { node ->
                    ConfigNodeCard(
                        node = node,
                        onClick = { onNodeClick(node) },
                        onCopy = { onCopyNode(node) },
                        onRetest = { onRetestNode(node) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}
