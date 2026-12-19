package org.cqutosp.hydros.ui.screens

import android.content.Context
import org.cqutosp.hydros.R
import org.cqutosp.hydros.ui.theme.IosTokens
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.cqutosp.hydros.ui.components.*
import org.cqutosp.hydros.ui.state.*
import org.cqutosp.hydros.ui.theme.LocalFeedbackSettings
import org.cqutosp.hydros.data.storage.HistoryLine
import java.time.YearMonth
import kotlinx.coroutines.*

@Composable internal fun experiencePrefs() = LocalContext.current.getSharedPreferences("experience", Context.MODE_PRIVATE)

@Composable internal fun SessionCapsule(session: SessionUi, modifier: Modifier, open: () -> Unit) {
    var now by remember(session.startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(session.endedAt) {
        while (session.endedAt == null) { delay(1000); now = System.currentTimeMillis() }
    }
    val warning = session.stage != SessionStage.USING
    Surface(modifier.widthIn(max = 300.dp), shape = RoundedCornerShape(IosTokens.PillRadius),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
        Column(Modifier.combinedClickable(onClick = open, onLongClick = { expanded = !expanded })
            .padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph(R.drawable.ic_water, modifier = Modifier.size(16.dp),
                    tint = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Text(session.stage.label, style = MaterialTheme.typography.labelLarge)
                Text(elapsed((((session.endedAt ?: now) - session.startedAt) / 1000).coerceAtLeast(0)),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
            }
            if (expanded) Text(session.message ?: session.device.name, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable internal fun ExperienceOptions() {
    val prefs = experiencePrefs()
    @Composable fun option(key: String, title: String, initial: Boolean = true) {
        var enabled by remember(key) { mutableStateOf(prefs.getBoolean(key, initial)) }
        SwitchRow(title, enabled, { enabled = it; prefs.edit().putBoolean(key, it).apply() })
    }
    PageColumn {
        Section("首页") {
            option("favorites", "显示我的设备")
            SubtleDivider()
            option("nearby", "优先显示可用设备", false)
            SubtleDivider()
            option("recent", "显示最近消费", false)
        }
        Section("用水提醒") {
            option("minute10", "用水满 10 分钟")
            SubtleDivider()
            option("minute20", "用水满 20 分钟")
            SubtleDivider()
            option("unknown", "状态待确认超过 1 分钟")
            SubtleDivider()
            option("low", "余额低于 5 元")
        }
        Text("提醒需要通知权限，不会自动结束用水。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section("桌面图标") { LauncherChoices() }
    }
}

@Composable internal fun FavoriteGestures(device: DeviceUi, move: (String,Int) -> Unit, open: () -> Unit, content: @Composable () -> Unit) {
    var menu by remember(device.id) { mutableStateOf(false) }
    val mover by rememberUpdatedState(move)
    Box(Modifier.fillMaxWidth().pointerInput(device.id) {
        var travel = 0f
        detectDragGesturesAfterLongPress(onDragStart = { travel = 0f },
            onDragEnd = {
                val shift = (travel / 56.dp.toPx()).toInt()
                if (shift == 0) menu = true else mover(device.id, shift)
            }, onDrag = { change, delta -> change.consume(); travel += delta.y })
    }) {
        content()
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("设备详情") }, onClick = { menu = false; open() })
            DropdownMenuItem(text = { Text("移到最前") }, onClick = { menu = false; move(device.id, -10000) })
        }
    }
}

internal fun csvCell(value: String): String {
    val guarded = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'" + value else value
    return "\"" + guarded.replace("\"", "\"\"") + "\""
}

@Composable internal fun BillTools(search: String, update: (String) -> Unit, rows: List<BillUi>, archive: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("") }
    var snapshot by remember { mutableStateOf<List<BillUi>?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val data = snapshot
        snapshot = null
        if (uri != null && data != null) scope.launch {
            result = try {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { out ->
                        out.write("\uFEFF时间,类型,项目,金额（元）,用水量\r\n")
                        data.forEach { row ->
                            out.write(listOf(row.time.toString(), if (row.recharge) "充值" else "消费", row.title,
                                money(row.amountCents), row.waterText.orEmpty()).joinToString(",") { csvCell(it) } + "\r\n")
                        }
                    }
                }
                "已导出 " + data.size + " 条账单"
            } catch (e: CancellationException) { throw e } catch (_: Exception) { "导出失败，请重新选择保存位置" }
        }
    }
    var tools by remember { mutableStateOf(false) }
    val snackbar = LocalHydrosSnackbar.current
    LaunchedEffect(result) { if (result.isNotEmpty()) { snackbar.show(result); result = "" } }
    TextAction(if (search.isEmpty()) "账单工具" else "筛选中") { tools = true }
    if (tools) HydrosBottomSheetContainer(onDismiss = { tools = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(20.dp)) {
            FormField(search, update, "搜索项目、地点、日期或金额")
            MenuRow(R.drawable.ic_wallet, "查看结果", "共 " + rows.size + " 条") { tools = false }
            SubtleDivider()
            MenuRow(R.drawable.ic_history, "年度报告与离线账单") { tools = false; archive() }
            if (rows.isNotEmpty()) {
                SubtleDivider()
                MenuRow(R.drawable.ic_download, "导出 CSV", "仅导出当前结果") {
                    snapshot = rows
                    export.launch("Hydros-" + rows.first().month + ".csv")
                    tools = false
                }
            }
            if (search.isNotEmpty()) TextAction("清除筛选") { update("") }
        }
    }
}

@Composable internal fun ArchivePage(model: HydrosViewModel, state: HydrosUiState) {
    val current = YearMonth.now()
    var year by rememberSaveable { mutableIntStateOf(current.year) }
    var selected by remember(year) { mutableStateOf("") }
    var records by remember(state.account.phone) { mutableStateOf<Map<String,List<HistoryLine>>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var request by remember { mutableIntStateOf(0) }
    LaunchedEffect(request, state.account.phone, state.demoMode) {
        loading = true
        try {
            records = if (state.demoMode) state.bills.filterNot { it.recharge }.groupBy({ it.month.toString() },
                { HistoryLine(it.time.toString(), it.title, it.amountCents, it.waterText) })
            else model.archivedBills(if (request > 0) year else null) { status = "正在核实 " + it + " 月" }
            status = if (request > 0 && (1..12).any { YearMonth.of(year, it) <= current && YearMonth.of(year,it).toString() !in records })
                "部分月份未同步，可稍后重试。" else ""
        } catch (e: CancellationException) { throw e } catch (_: Exception) { status = "暂时无法读取缓存" }
        finally { loading = false }
    }
    val months = records.filterKeys { it.startsWith(year.toString() + "-") }.toSortedMap()
    val all = months.values.flatten()
    PageColumn {
        val years = listOf(current.year - 1, current.year)
        SegmentedControl(years.map { it.toString() + " 年" }, years.indexOf(year),
            { if (!loading) { year = years[it]; status = "" } })
        Section("年度概览") {
            InfoRow("已同步月份", months.size.toString() + " 个月")
            SubtleDivider(horizontalPadding = 0.dp)
            InfoRow("消费次数", all.size.toString() + " 次")
            SubtleDivider(horizontalPadding = 0.dp)
            InfoRow("已知支出", if (months.isEmpty()) "—" else "¥ " + money(all.sumOf { it.cents ?: 0L }))
        }
        if (!state.demoMode) TextAction("补齐本年账单", loading = loading) { request++ }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        if (months.isNotEmpty()) Section("离线账单") {
            months.entries.reversed().forEach { (m, lines) ->
                MenuRow(R.drawable.ic_calendar, m.substringAfter("-").toInt().toString() + " 月",
                    lines.size.toString() + " 次消费", IconTone.PRIMARY,
                    trailing = { Text("¥ " + money(lines.sumOf { it.cents ?: 0L })) }) {
                    selected = if (selected == m) "" else m
                }
                if (selected == m) lines.forEach { line ->
                    MineRow(line.title, supporting = line.time.take(16).replace('T',' ') + "  " + line.liters.orEmpty(),
                        trailing = { Text("¥ " + money(line.cents)) })
                }
                SubtleDivider(horizontalPadding = 0.dp)
            }
        }
    }
}

@Composable internal fun UsageCharts(report: WaterUsageReport, trend: Boolean) {
    val days = report.dailyUsages
    if (days.size < 2) return
    val ink = MaterialTheme.colorScheme.primary
    val colors = listOf(ink, ink.copy(alpha = 0.63f), ink.copy(alpha = 0.33f))
    if (trend) {
    Text("每日支出 · 元", style = MaterialTheme.typography.titleMedium)
    Canvas(Modifier.fillMaxWidth().height(116.dp).padding(10.dp)) {
        val peak = days.maxOf { it.cents }.coerceAtLeast(1)
        val line = Path()
        days.forEachIndexed { i, d ->
            val x = i.toFloat() / days.lastIndex * size.width
            val y = size.height * (1f - d.cents.toFloat() / peak)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        drawLine(ink.copy(alpha = 0.25f), Offset(0f,size.height), Offset(size.width,size.height))
        drawPath(line, ink, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
    }
    return
    }
    if (report.categories.isEmpty()) Text("暂无用途记录")
    else Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(84.dp).padding(8.dp)) {
            var start = -90f
            report.categories.forEach { (category,count) ->
                val sweep = 360f * count / report.categories.values.sum()
                drawArc(colors[category.ordinal], start, sweep, false, style = Stroke(12.dp.toPx()))
                start += sweep
            }
        }
        Column(Modifier.padding(start = 16.dp)) {
            report.categories.forEach { (category,count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(colors[category.ordinal], androidx.compose.foundation.shape.CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(category.label + "  " + count + " 次", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun LauncherChoices() {
    val context = LocalContext.current
    val pm = context.packageManager
    val icons = listOf("ClassicLauncher", "NightLauncher")
    fun component(name: String) = android.content.ComponentName(context, context.packageName + "." + name)
    var current by remember { mutableIntStateOf(if (pm.getComponentEnabledSetting(component(icons[1])) ==
        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) 1 else 0) }
    SegmentedControl(listOf("经典", "深海"), current, { i ->
        if (i != current) {
            val name = icons[i]
                pm.setComponentEnabledSetting(component(name), android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP)
                pm.setComponentEnabledSetting(component(icons[current]), android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP)
                current = i
        }
    })
}

internal val LocalSharedDevice = compositionLocalOf<Pair<SharedTransitionScope,AnimatedVisibilityScope>?> { null }

@Composable internal fun deviceMotion(id: String): Modifier {
    val (scope, visibility) = LocalSharedDevice.current ?: return Modifier
    if (LocalFeedbackSettings.current.reduceMotionEnabled) return Modifier
    return with(scope) {
        Modifier.sharedElement(rememberSharedContentState("favorite-" + id), visibility)
    }
}
