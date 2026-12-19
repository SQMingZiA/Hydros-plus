package org.cqutosp.hydros.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.cqutosp.hydros.ui.components.*
import org.cqutosp.hydros.ui.state.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private fun localTime(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(stamp)

@Composable
internal fun WaterBillContent(bill: BillUi, receipt: WaterReceipt?, pending: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = receipt?.category ?: bill.category
    val title = receipt?.device?.takeIf { it.isNotBlank() } ?: bill.title
    val place = receipt?.location?.takeIf { it.isNotBlank() } ?: bill.location
    val metrics = buildList {
        when {
            !bill.durationText.isNullOrBlank() -> add("使用时长" to bill.durationText)
            receipt?.seconds != null -> add("本机计时" to elapsed(requireNotNull(receipt.seconds)))
            pending -> add("使用时长" to "查询中…")
        }
        bill.waterText?.let { add("用水量" to it) }
    }
    GlassPanel(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                type?.let { Glyph(it.icon, modifier = Modifier.size(18.dp), tint = colors.primary) }
                Text(if (bill.amountMilli == null) "消费金额待查询" else "消费已结算",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Text(bill.amountCents?.let { "− ¥" + money(it) } ?: "—",
                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (place.isNotBlank() && place.trim() != title.trim()) {
                Text(place, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (metrics.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                SubtleDivider(horizontalPadding = 0.dp)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    metrics.forEach { (label, value) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
    val rows = buildList {
        receipt?.let {
            add("开始使用" to localTime(it.start))
            it.end?.let { end -> add("结束使用" to localTime(end)) }
            it.deposit?.takeIf { cents -> cents > 0 }?.let { cents -> add("预扣金额" to "¥" + money(cents)) }
        }
        bill.averageCostPerLiter()?.let { add("平均每升费用" to it) }
        add("消费时间" to bill.time.format(stamp))
        if (bill.consumeDate.length >= 10 && bill.consumeDate[4] == '-' &&
            bill.consumeDate.take(10) != bill.time.toLocalDate().toString()) {
            add("消费日期" to bill.consumeDate.take(10))
        }
        add("订单编号" to bill.id)
        bill.orderNo?.takeIf { it.isNotBlank() && it != bill.id }?.let { add("交易单号" to it) }
    }
    Section("结算明细") {
        rows.forEachIndexed { index, (key, value) ->
            if (index > 0) SubtleDivider()
            SelectionContainer { InfoRow(key, value) }
        }
    }
}
