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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.CountryUtils
import com.example.core.TestStatus
import com.example.data.ConfigNodeEntity
import com.example.data.SubscriptionEntity
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.LocalRadarColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SubscriptionsScreen(
    subscriptions: List<SubscriptionEntity>,
    allNodes: List<ConfigNodeEntity>,
    isBusy: Boolean,
    onRefreshSubscription: (SubscriptionEntity) -> Unit,
    onOpenInScanner: (SubscriptionEntity) -> Unit,
    onCopyUrl: (SubscriptionEntity) -> Unit,
    onDeleteSubscription: (SubscriptionEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<SubscriptionEntity?>(null) }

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "مدیریت لینک‌های اشتراک",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "وضعیت حجم، انقضا و به‌روزرسانی سریع اشتراک‌های اسکن‌شده",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (subscriptions.isEmpty()) {
                item(key = "empty") {
                    EmptyRadarState(
                        title = stringResource(R.string.empty_subscriptions_title),
                        subtitle = stringResource(R.string.empty_subscriptions_subtitle)
                    )
                }
            } else {
                items(items = subscriptions, key = { it.id }) { sub ->
                    val subNodes = allNodes.filter { it.subscriptionId == sub.id }
                    val onlineCount = subNodes.count { it.status == TestStatus.ONLINE.name }
                    SubscriptionCard(
                        sub = sub,
                        onlineCount = onlineCount,
                        totalTracked = subNodes.size.takeIf { it > 0 } ?: sub.nodeCount,
                        isBusy = isBusy,
                        onRefresh = { onRefreshSubscription(sub) },
                        onOpenInScanner = { onOpenInScanner(sub) },
                        onCopyUrl = { onCopyUrl(sub) },
                        onDeleteClick = { pendingDelete = sub }
                    )
                }
            }
        }
    }

    pendingDelete?.let { sub ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("حذف اشتراک؟") },
            text = { Text("اشتراک «${sub.title}» و تمام کانفیگ‌های مربوط به آن حذف می‌شوند.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSubscription(sub)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_sub")
                ) {
                    Text("حذف", color = LocalRadarColors.current.offline)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("انصراف")
                }
            }
        )
    }
}

@Composable
private fun SubscriptionCard(
    sub: SubscriptionEntity,
    onlineCount: Int,
    totalTracked: Int,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onOpenInScanner: () -> Unit,
    onCopyUrl: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val radar = LocalRadarColors.current
    val usedBytes = sub.uploadBytes + sub.downloadBytes
    val hasQuota = sub.totalBytes > 0L
    val quotaProgress = if (hasQuota) {
        (usedBytes.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val formattedDate = remember(sub.lastUpdatedAt) {
        SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(sub.lastUpdatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subscription_card_${sub.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, radar.cardBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sub.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LtrMonoText(
                        text = sub.url,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onCopyUrl,
                    modifier = Modifier.testTag("copy_sub_${sub.id}")
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "کپی لینک اشتراک",
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = radar.onlineContainer
                ) {
                    Text(
                        text = "$onlineCount سالم / $totalTracked کل",
                        style = MaterialTheme.typography.labelSmall,
                        color = radar.onOnlineContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = CountryUtils.formatRemainingTime(sub.expireEpochSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (hasQuota) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "مصرف حجم",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LtrMonoText(
                        text = "${CountryUtils.formatBytes(usedBytes)} / ${CountryUtils.formatBytes(sub.totalBytes)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { quotaProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = if (quotaProgress > 0.85f) radar.offline else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "آخرین بررسی: $formattedDate",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRefresh,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("refresh_sub_${sub.id}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("به‌روزرسانی و تست")
                }

                OutlinedButton(
                    onClick = onOpenInScanner,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("view_sub_${sub.id}"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, radar.cardBorder)
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = "نمایش در اسکنر", modifier = Modifier.size(18.dp))
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_sub_${sub.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف اشتراک",
                        tint = radar.offline,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
