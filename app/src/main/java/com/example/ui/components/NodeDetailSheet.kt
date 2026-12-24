package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.TestMode
import com.example.core.TestStatus
import com.example.data.ConfigNodeEntity
import com.example.ui.theme.LocalRadarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeDetailSheet(
    node: ConfigNodeEntity,
    onDismiss: () -> Unit,
    onCopyUri: () -> Unit,
    onShare: () -> Unit,
    onRetest: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val radar = LocalRadarColors.current
    val status = runCatching { TestStatus.valueOf(node.status) }.getOrDefault(TestStatus.PENDING)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = node.flagEmoji ?: "🌐", fontSize = 28.sp)
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.remark,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(node.countryPersian ?: "موقعیت نامشخص")
                            if (!node.city.isNullOrBlank() && node.city != "نامشخص") append(" · ${node.city}")
                            if (!node.region.isNullOrBlank() && node.region != node.city) append(" (${node.region})")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Latency Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox(
                    title = "پینگ TCP",
                    value = node.minPingMs?.let { "$it ms" } ?: "—",
                    accent = when {
                        node.minPingMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        node.minPingMs < 180 -> radar.online
                        node.minPingMs < 400 -> radar.medium
                        else -> radar.offline
                    },
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "تست واقعی",
                    value = node.realPingMs?.let { "$it ms" } ?: "—",
                    accent = when {
                        node.realPingMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        node.realPingMs < 350 -> radar.online
                        node.realPingMs < 800 -> radar.medium
                        else -> radar.offline
                    },
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "TLS هندشیک",
                    value = when {
                        node.tlsMs != null -> "${node.tlsMs} ms"
                        node.tlsVerified == false -> "ناموفق"
                        else -> "—"
                    },
                    accent = if (node.tlsVerified == true) radar.online else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, radar.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    DetailRow("وضعیت تست", when (status) {
                        TestStatus.ONLINE -> "سالم (${node.successProbes}/${node.totalProbes} پاسخ موفق)"
                        TestStatus.UDP_CHECK -> "پروتکل UDP (تست DNS و موقعیت)"
                        TestStatus.FAILED -> node.errorMessage ?: "ناموفق"
                        TestStatus.TESTING -> "در حال تست…"
                        TestStatus.PENDING -> "در صف"
                    }, isMono = false)
                    DetailDivider()
                    val modeLabel = runCatching { TestMode.valueOf(node.testMode).label }
                        .getOrDefault(TestMode.BOTH.label)
                    DetailRow("حالت تست", modeLabel, isMono = false)
                    if (node.avgPingMs != null) {
                        DetailDivider()
                        DetailRow("میانگین / جیتر TCP", "${node.avgPingMs} ms / ${node.jitterMs ?: 0} ms")
                    }
                    if (node.httpStatusCode != null) {
                        DetailDivider()
                        DetailRow("پاسخ HTTP سرور", "HTTP ${node.httpStatusCode}")
                    }
                    DetailDivider()
                    DetailRow("پروتکل / انتقال", "${node.protocol} · ${node.transport.uppercase()} · ${node.security.uppercase()}")
                    DetailDivider()
                    DetailRow("آدرس اصلی", "${node.host}:${node.port}")
                    DetailDivider()
                    DetailRow("آی‌پی واقعی (Resolved)", node.resolvedIp ?: "—")
                    DetailDivider()
                    DetailRow("زمان DNS", node.dnsMs?.let { "$it ms" } ?: "—")
                    if (!node.sni.isNullOrBlank()) {
                        DetailDivider()
                        DetailRow("SNI / Host", node.sni)
                    }
                    DetailDivider()
                    DetailRow("سرویس‌دهنده (ISP)", node.isp ?: "—")
                    if (!node.asn.isNullOrBlank()) {
                        DetailDivider()
                        DetailRow("شماره ASN", node.asn)
                    }
                    if (!node.timezone.isNullOrBlank()) {
                        DetailDivider()
                        DetailRow("منطقه زمانی", node.timezone)
                    }
                    if (node.latitude != null && node.longitude != null) {
                        DetailDivider()
                        DetailRow(
                            "مختصات سرور",
                            String.format(java.util.Locale.US, "%.4f, %.4f", node.latitude, node.longitude)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Raw URI preview box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                LtrMonoText(
                    text = node.rawUri,
                    fontSize = 11.sp,
                    maxLines = 4,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCopyUri,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_copy_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("کپی کانفیگ")
                }

                OutlinedButton(
                    onClick = onRetest,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_retest_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تست مجدد")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("sheet_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اشتراک‌گذاری گزارش")
                }

                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("sheet_delete_button")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = radar.offline
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("حذف", color = radar.offline)
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    title: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, LocalRadarColors.current.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LtrMonoText(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, isMono: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        if (isMono) {
            LtrMonoText(
                text = value,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DetailDivider() {
    HorizontalDivider(color = LocalRadarColors.current.cardBorder.copy(alpha = 0.5f))
}
