package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.TestMode
import com.example.data.ScannerSettings
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.LocalRadarColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: ScannerSettings,
    onTestModeChange: (TestMode) -> Unit,
    onTimeoutChange: (Int) -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onProbesChange: (Int) -> Unit,
    onTlsToggle: (Boolean) -> Unit,
    onGeoToggle: (Boolean) -> Unit,
    onDarkThemeToggle: (Boolean) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClear by remember { mutableStateOf(false) }
    val radar = LocalRadarColors.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            item(key = "sliders") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, radar.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "حالت تست پیش‌فرض",
                                style = MaterialTheme.typography.titleSmall
                            )
                            val modeOptions = listOf(TestMode.BOTH, TestMode.REAL, TestMode.TCP)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                modeOptions.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = settings.testMode == mode,
                                        onClick = { onTestModeChange(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = modeOptions.size
                                        ),
                                        modifier = Modifier.testTag("settings_mode_${mode.name}")
                                    ) {
                                        Text(mode.shortLabel)
                                    }
                                }
                            }
                            Text(
                                text = settings.testMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(color = radar.cardBorder.copy(alpha = 0.5f))

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_timeout),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                LtrMonoText(
                                    text = "${settings.timeoutMs} ms",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = settings.timeoutMs.toFloat(),
                                onValueChange = { onTimeoutChange(((it / 500f).roundToInt() * 500).coerceIn(1000, 10000)) },
                                valueRange = 1000f..10000f,
                                modifier = Modifier.testTag("timeout_slider")
                            )
                        }

                        HorizontalDivider(color = radar.cardBorder.copy(alpha = 0.5f))

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_concurrency),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                LtrMonoText(
                                    text = "${settings.concurrency}x",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = settings.concurrency.toFloat(),
                                onValueChange = { onConcurrencyChange(it.roundToInt().coerceIn(2, 16)) },
                                valueRange = 2f..16f,
                                steps = 13,
                                modifier = Modifier.testTag("concurrency_slider")
                            )
                        }

                        HorizontalDivider(color = radar.cardBorder.copy(alpha = 0.5f))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_probes),
                                style = MaterialTheme.typography.titleSmall
                            )
                            val options = listOf(1, 2, 3, 5)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                options.forEachIndexed { index, count ->
                                    SegmentedButton(
                                        selected = settings.probesPerNode == count,
                                        onClick = { onProbesChange(count) },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                                        modifier = Modifier.testTag("probes_option_$count")
                                    ) {
                                        Text("$count بار")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "toggles") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, radar.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        SettingToggleRow(
                            icon = Icons.Rounded.Security,
                            title = stringResource(R.string.settings_tls),
                            subtitle = stringResource(R.string.settings_tls_desc),
                            checked = settings.enableTlsCheck,
                            onCheckedChange = onTlsToggle,
                            testTag = "toggle_tls"
                        )
                        HorizontalDivider(
                            color = radar.cardBorder.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        SettingToggleRow(
                            icon = Icons.Rounded.LocationSearching,
                            title = stringResource(R.string.settings_geo),
                            subtitle = stringResource(R.string.settings_geo_desc),
                            checked = settings.enableGeoLookup,
                            onCheckedChange = onGeoToggle,
                            testTag = "toggle_geo"
                        )
                        HorizontalDivider(
                            color = radar.cardBorder.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        SettingToggleRow(
                            icon = Icons.Rounded.DarkMode,
                            title = stringResource(R.string.settings_dark_mode),
                            subtitle = "حالت پیش‌فرض با کنتراست بالا و رنگ‌های نئونی ملایم",
                            checked = settings.darkTheme,
                            onCheckedChange = onDarkThemeToggle,
                            testTag = "toggle_dark_mode"
                        )
                    }
                }
            }

            item(key = "transparency") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "درباره دقت تست‌های واقعی",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.transparency_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "clear_all") {
                OutlinedButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("clear_all_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, radar.offline.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        tint = radar.offline,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_clear_all),
                        color = radar.offline
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("پاکسازی تمام داده‌ها؟") },
            text = { Text("تمام کانفیگ‌های اسکن‌شده، اشتراک‌های ذخیره‌شده و کش موقعیت مکانی پاک خواهند شد.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        confirmClear = false
                    },
                    modifier = Modifier.testTag("confirm_clear_all")
                ) {
                    Text("پاکسازی", color = radar.offline)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("انصراف")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
