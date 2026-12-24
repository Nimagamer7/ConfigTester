package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.TestStatus
import com.example.data.ConfigNodeEntity
import com.example.ui.CountrySummary
import com.example.ui.ScanStats
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalRadarColors

@Composable
fun LtrMonoText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: TextUnit = 12.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    maxLines: Int = 1
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = JetBrainsMonoFontFamily,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HeroRadarBanner(
    isScanning: Boolean,
    scanCompleted: Int,
    scanTotal: Int,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_scanner_hero_1798119629545)
    } else {
        null
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val borderColor = LocalRadarColors.current.cardBorder

    val pulseTransition = rememberInfiniteTransition(label = "radar_pulse")
    val pulseRadius by pulseTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = CardDefaults.cardColors(containerColor = surfaceColor)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = R.drawable.img_scanner_hero_1798119629545,
                contentDescription = "بنر رادار شبکه جهانی",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Gradient scrim so Persian copy stays razor-sharp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xD90B1120),
                                Color(0xB30B1120),
                                Color(0x400B1120)
                            )
                        )
                    )
            )

            // Animated subtle radar ring when actively scanning
            if (isScanning) {
                Canvas(
                    modifier = Modifier
                        .size(120.dp)
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f
                    drawCircle(
                        color = primaryColor.copy(alpha = (1f - pulseRadius) * 0.65f),
                        radius = maxR * pulseRadius,
                        center = center,
                        style = Stroke(width = 3f)
                    )
                    drawCircle(
                        color = secondaryColor,
                        radius = 6f,
                        center = center
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = primaryColor.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isScanning) secondaryColor else primaryColor)
                        )
                        Text(
                            text = if (isScanning && scanTotal > 0) {
                                "در حال تست ($scanCompleted از $scanTotal)"
                            } else {
                                "موتور تست واقعی TCP / TLS / GeoIP"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE0F2FE)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Config Tester · رادار کانفیگ",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "تست سلامت واقعی سرور و تشخیص دقیق کشور و دیتاسنتر",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1),
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
fun StatsSummaryRow(
    stats: ScanStats,
    modifier: Modifier = Modifier
) {
    val radar = LocalRadarColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatTile(
            label = "کل",
            value = stats.total.toString(),
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        StatTile(
            label = "سالم",
            value = stats.online.toString(),
            accent = radar.online,
            modifier = Modifier.weight(1f)
        )
        StatTile(
            label = "ناموفق",
            value = stats.failed.toString(),
            accent = radar.offline,
            modifier = Modifier.weight(1f)
        )
        StatTile(
            label = "کشور",
            value = stats.countriesCount.toString(),
            accent = radar.medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalRadarColors.current.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LtrMonoText(
                text = value,
                color = accent,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun CountrySummaryChip(
    summary: CountrySummary,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val borderColor = if (selected) primary else LocalRadarColors.current.cardBorder
    val bgColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("country_chip_${summary.countryCode}"),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = summary.flagEmoji,
                fontSize = 18.sp
            )
            Column {
                Text(
                    text = "${summary.countryPersian} (${summary.totalCount})",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (summary.bestPingMs != null) {
                    LtrMonoText(
                        text = "${summary.bestPingMs} ms",
                        fontSize = 10.sp,
                        color = LocalRadarColors.current.online
                    )
                }
            }
        }
    }
}

@Composable
fun ConfigNodeCard(
    node: ConfigNodeEntity,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onRetest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val radar = LocalRadarColors.current
    val status = runCatching { TestStatus.valueOf(node.status) }.getOrDefault(TestStatus.PENDING)

    val (badgeBg, badgeFg, badgeText) = when (status) {
        TestStatus.ONLINE -> {
            val ping = node.minPingMs ?: 999
            when {
                ping < 180 -> Triple(radar.onlineContainer, radar.onOnlineContainer, "${ping} ms")
                ping < 400 -> Triple(radar.mediumContainer, radar.onMediumContainer, "${ping} ms")
                else -> Triple(radar.offlineContainer, radar.onOfflineContainer, "${ping} ms")
            }
        }
        TestStatus.TESTING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            "..."
        )
        TestStatus.UDP_CHECK -> Triple(radar.mediumContainer, radar.onMediumContainer, "UDP")
        TestStatus.FAILED -> Triple(radar.offlineContainer, radar.onOfflineContainer, "قطع")
        TestStatus.PENDING -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "در صف"
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("config_node_card_${node.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (status == TestStatus.ONLINE && (node.minPingMs ?: 999) < 180) {
                radar.online.copy(alpha = 0.35f)
            } else {
                radar.cardBorder
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Flag avatar circle
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (status == TestStatus.TESTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = node.flagEmoji ?: "🌐",
                            fontSize = 22.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.remark,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (node.countryPersian != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        val locationText = buildString {
                            append(node.countryPersian ?: "در انتظار تشخیص لوکیشن")
                            val city = node.city?.takeIf { it.isNotBlank() && it != "نامشخص" }
                            if (city != null) append(" · $city")
                        }
                        Text(
                            text = locationText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Latency badge(s): shows TCP ping and/or Real delay cleanly
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = badgeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (status == TestStatus.FAILED) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = "قطع",
                                    modifier = Modifier.size(13.dp),
                                    tint = badgeFg
                                )
                            } else if (status == TestStatus.ONLINE) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = "پینگ TCP",
                                    modifier = Modifier.size(13.dp),
                                    tint = badgeFg
                                )
                            }
                            LtrMonoText(
                                text = if (status == TestStatus.ONLINE && node.realPingMs != null) {
                                    "TCP $badgeText"
                                } else {
                                    badgeText
                                },
                                color = badgeFg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (status == TestStatus.ONLINE && node.realPingMs != null) {
                        val realColor = when {
                            node.realPingMs < 350 -> radar.online
                            node.realPingMs < 800 -> radar.medium
                            else -> radar.offline
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = realColor.copy(alpha = 0.14f)
                        ) {
                            LtrMonoText(
                                text = "REAL ${node.realPingMs} ms",
                                color = realColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Technical telemetry chips + quick actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniTag(text = node.protocol, isAccent = true)
                    if (node.security.isNotBlank() && node.security != "none") {
                        MiniTag(
                            text = node.security.uppercase(),
                            leadingIcon = if (node.tlsVerified == true) Icons.Rounded.Security else null
                        )
                    }
                    if (node.tlsMs != null) {
                        MiniTag(text = "TLS ${node.tlsMs}ms")
                    }
                    if (node.httpStatusCode != null) {
                        MiniTag(text = "HTTP ${node.httpStatusCode}")
                    }
                    node.resolvedIp?.let { ip ->
                        LtrMonoText(
                            text = ip,
                            color = radar.monoMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                IconButton(
                    onClick = onRetest,
                    modifier = Modifier.testTag("retest_node_${node.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "تست مجدد کانفیگ",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("copy_node_${node.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "کپی کانفیگ",
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (status == TestStatus.FAILED && !node.errorMessage.isNullOrBlank()) {
                Text(
                    text = node.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = radar.offline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (!node.isp.isNullOrBlank() && node.isp != "نامشخص") {
                LtrMonoText(
                    text = buildString {
                        if (!node.asn.isNullOrBlank()) append("${node.asn} · ")
                        append(node.isp)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniTag(
    text: String,
    isAccent: Boolean = false,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = if (isAccent) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(11.dp),
                    tint = LocalRadarColors.current.online
                )
            }
            LtrMonoText(
                text = text,
                fontSize = 10.sp,
                color = if (isAccent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun EmptyRadarState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_radar_1798119629922)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(
            model = R.drawable.img_empty_radar_1798119629922,
            contentDescription = "رادار خالی در انتظار اسکن",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(156.dp)
                .aspectRatio(1f)
                .clip(CircleShape)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
