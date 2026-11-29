@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ai.racore.biandan.ui

import ai.racore.biandan.core.*
import ai.racore.biandan.session.Session
import ai.racore.biandan.theme.*
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class Subject(val title: String) { Tasks("任务"), Ai("AI 识别"), Imports("导入同步") }
private class Tile(val title: String, val value: String, val caption: String? = null, val warn: Boolean = false)

/** 设置 › 数据 › 统计 (Swift IOSStatsView). Decision-model stats are not shown: the Android app has no decision model call to record. */
@Composable
fun StatsPage(st: AppState, session: Session) {
    var subject by rememberSaveable { mutableStateOf(Subject.Tasks) }
    var range by rememberSaveable { mutableStateOf(StatsRange.MONTH) }
    val weekly = range.bucketDays == 7
    val per = if (weekly) "按周" else "按天"
    val ctx = LocalContext.current
    val ai by produceState<List<AiUsageRecord>>(emptyList(), subject) { value = withContext(Dispatchers.IO) { st.aiUsageRecords() } }
    val logs by produceState<List<ImportSyncLog>>(emptyList(), subject) {
        value = withContext(Dispatchers.IO) {
            val names = session.importer.sources().associate { it.id to it.name }
            // The log is per source; sources removed since keep their rows under a generic name.
            session.importer.sources().flatMap { src -> session.importer.logs(src.id, 500).map { ImportSyncLog(src.id, src.name, it.at, it.added, it.updated, it.removed, it.error) } }
                .also { names.size }
        }
    }
    PageFrame("统计", onBack = { st.page = Page.Settings }) {
        Card {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Subject.entries.forEach { s -> Chip(s.title, selected = subject == s, onClick = { subject = s }) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { StatsRange.entries.forEach { r -> Chip(r.title, selected = range == r, onClick = { range = r }) } }
        }
        when (subject) {
            Subject.Tasks -> {
                if (st.snapshot.tasks.isEmpty() && st.snapshot.focus.isEmpty()) { Empty("还没有可统计的数据", "同步完成后，这里会显示完成趋势和分布"); return@PageFrame }
                val s = StatsCalculator.summary(st.snapshot, range, st.today, st.settings.weekStart)
                Tiles(listOf(
                    Tile("完成", "${s.completed}"), Tile("按期完成率", UsageFormat.percent(s.onTimeRate), "${s.dueCompleted}/${s.dueTotal} 项"),
                    Tile("当前逾期", "${s.overdue}", warn = s.overdue > 0), Tile("日均完成", "%.1f".format(s.dailyAverage)),
                    Tile("专注", StatsCalculator.durationText(s.focusMinutes), "${s.focusCount} 次"),
                ))
                Text("按期完成率 = 这段时间内到期的项里已完成的比例，已放弃和逾期未完成的都算在分母里。当前逾期不随时间范围变化。", fontSize = 12.sp, color = InkSecondary)
                ChartCard("完成趋势", "$per 统计完成的实例", s.buckets.map { it.start }, listOf(s.buckets.map { it.completed.toFloat() }), listOf(BiandanAccent), listOf("完成"), "个")
                ChartCard("专注时长", "$per · 合计 ${StatsCalculator.durationText(s.focusMinutes)}", s.buckets.map { it.start }, listOf(s.buckets.map { Math.round(it.focusMinutes).toFloat() }), listOf(QuadrantUrgentImportant), listOf("专注"), "分钟")
                ShareCard("象限分布", "待完成的任务（含逾期）", s.quadrants.map { Triple(it.quadrant.title, it.count, quadrantColor(it.quadrant)) })
                ShareCard("分类分布", "待完成的任务（含逾期）", s.lists.map { Triple(it.name, it.count, listColorOf(st.snapshot, it.id)) })
            }
            Subject.Ai -> {
                if (ai.isEmpty()) { Empty("还没有 AI 识别记录", "在「设置 → AI 智能识别」接入后，每次识别的用时、token 和预估费用会记在本机"); return@PageFrame }
                val s = UsageStats.ai(ai, range, st.today, st.settings.weekStart)
                Tiles(listOf(
                    Tile("调用", "${s.calls}", "成功 ${s.successes} · 失败 ${s.failures}"), Tile("成功率", UsageFormat.percent(s.successRate)),
                    Tile("平均用时", UsageFormat.seconds(s.averageSeconds), "P95 " + UsageFormat.seconds(s.p95Seconds)), Tile("Token", UsageFormat.tokens(s.totalTokens)),
                    Tile("预估费用", if (s.costKnown) UsageFormat.cost(s.cost) else "—"), Tile("识别日程", "${s.events}"),
                ))
                ChartCard("调用趋势", per, s.buckets.map { it.start }, listOf(s.buckets.map { (it.calls - it.failures).toFloat() }, s.buckets.map { it.failures.toFloat() }), listOf(BiandanAccent, DangerRed), listOf("成功", "失败"), "次")
                ShareCard("模型占比", "按调用次数", s.models.map { Triple(it.title, it.count, BiandanAccent) })
                ShareCard("触发方式", "按调用次数", s.triggers.map { Triple(it.title, it.count, QuadrantUrgentImportant) })
                if (s.errors.isNotEmpty()) ShareCard("失败原因", "按次数", s.errors.map { Triple(it.title, it.count, DangerRed) })
                Text("费用按 DeepSeek 官方价目估算，仅含本机记录；统计里不保存识别的文字。", fontSize = 12.sp, color = InkSecondary)
                OutlinedButton(onClick = {
                    val file = File(File(ctx.cacheDir, "diagnostics").apply { mkdirs() }, "ai-usage.csv")
                    file.writeText(UsageStats.csv(ai))
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.diagnostics", file)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "导出 AI 识别记录 CSV"))
                }, Modifier.fillMaxWidth()) { Text("导出 CSV", color = InkColor) }
            }
            Subject.Imports -> {
                if (logs.isEmpty()) { Empty("还没有导入同步记录", "添加导入来源并同步后，这里会显示同步次数、写入条数和失败原因"); return@PageFrame }
                val s = ImportStats.summary(logs, range, st.today, st.settings.weekStart)
                Tiles(listOf(
                    Tile("同步", "${s.syncs}", "成功 ${s.successes} · 失败 ${s.failures}"), Tile("成功率", UsageFormat.percent(s.successRate)),
                    Tile("新增", "${s.added}", "更新 ${s.updated} · 移除 ${s.removed}"),
                ))
                ChartCard("同步结果", per, s.buckets.map { it.start }, listOf(s.buckets.map { (it.calls - it.failures).toFloat() }, s.buckets.map { it.failures.toFloat() }), listOf(BiandanAccent, DangerRed), listOf("成功", "失败"), "次")
                ShareCard("来源占比", "按同步次数", s.sources.map { Triple(it.name, it.syncs, BiandanAccent) })
                if (s.errors.isNotEmpty()) ShareCard("失败原因", "按次数", s.errors.map { Triple(it.title, it.count, DangerRed) })
            }
        }
    }
}

@Composable private fun Empty(title: String, hint: String) = Card { Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkColor); Text(hint, fontSize = 13.sp, color = InkSecondary) }

@Composable
private fun Tiles(tiles: List<Tile>) {
    tiles.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { t ->
                Surface(shape = RoundedCornerShape(20.dp), color = CardColor.copy(alpha = 0.92f), modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(14.dp).heightIn(min = 64.dp)) {
                        Text(t.title, fontSize = 13.sp, color = InkSecondary)
                        Text(t.value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (t.warn) DangerRed else InkColor)
                        t.caption?.let { Text(it, fontSize = 12.sp, color = InkSecondary) }
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Self-drawn stacked bar chart on a Compose Canvas (no chart dependency). Tap a bar to read its value. */
@Composable
private fun ChartCard(title: String, subtitle: String, days: List<LocalDate>, series: List<List<Float>>, colors: List<Color>, names: List<String>, unit: String) {
    var selected by remember(days, series) { mutableStateOf<Int?>(null) }
    Card {
        Row(verticalAlignment = Alignment.Bottom) { Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkColor); Spacer(Modifier.width(8.dp)); Text(subtitle, fontSize = 12.sp, color = InkSecondary) }
        val totals = days.indices.map { i -> series.sumOf { it[i].toDouble() }.toFloat() }
        val top = niceTop(totals.maxOrNull() ?: 0f)
        Text(selected?.let { i -> "${days[i].month}/${days[i].day}：" + names.indices.joinToString("，") { k -> "${names[k]} ${fmt(series[k][i])}" } + " $unit" } ?: "点柱子查看数值", fontSize = 12.sp, color = InkSecondary)
        val grid = InkSecondary.copy(alpha = 0.25f)
        Canvas(Modifier.fillMaxWidth().height(160.dp).pointerInput(days) {
            detectTapGestures { p -> val w = size.width / days.size; selected = (p.x / w).toInt().coerceIn(0, days.size - 1) }
        }) {
            val w = size.width / days.size
            for (frac in listOf(0f, 0.5f, 1f)) drawLine(grid, Offset(0f, size.height * (1 - frac)), Offset(size.width, size.height * (1 - frac)), strokeWidth = 1f)
            days.indices.forEach { i ->
                var y = size.height
                series.indices.forEach { k ->
                    val h = series[k][i] / top * size.height
                    if (h > 0f) {
                        drawRect(colors[k].copy(alpha = if (selected == null || selected == i) 1f else 0.45f), Offset(i * w + w * 0.15f, y - h), Size(w * 0.7f, h))
                        y -= h
                    }
                }
            }
            selected?.let { drawRect(grid, Offset(it * w, 0f), Size(w, size.height), style = Stroke(1f)) }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("0", fontSize = 11.sp, color = InkSecondary, modifier = Modifier.weight(1f))
            Text("${days.first().month}/${days.first().day}", fontSize = 11.sp, color = InkSecondary)
            Spacer(Modifier.weight(2f))
            Text("${days.last().month}/${days.last().day}  最高 ${fmt(top)}", fontSize = 11.sp, color = InkSecondary)
        }
        if (series.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { names.indices.forEach { k -> Text("● ${names[k]}", fontSize = 12.sp, color = colors[k]) } }
    }
}

private fun fmt(v: Float) = if (v == Math.rint(v.toDouble()).toFloat()) v.toInt().toString() else "%.1f".format(v)
private fun niceTop(max: Float): Float = when { max <= 1f -> 1f; max <= 5f -> Math.ceil(max.toDouble()).toFloat(); else -> { val mag = Math.pow(10.0, Math.floor(Math.log10(max.toDouble()))).toFloat(); Math.ceil((max / mag).toDouble()).toFloat() * mag } }

@Composable
private fun ShareCard(title: String, subtitle: String, rows: List<Triple<String, Int, Color>>) {
    Card {
        Row(verticalAlignment = Alignment.Bottom) { Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkColor); Spacer(Modifier.width(8.dp)); Text(subtitle, fontSize = 12.sp, color = InkSecondary) }
        val max = (rows.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        if (rows.all { it.second == 0 }) Text("没有数据", fontSize = 13.sp, color = InkSecondary)
        else rows.filter { it.second > 0 }.forEach { (name, n, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 13.sp, color = InkColor, modifier = Modifier.width(88.dp), maxLines = 1)
                Box(Modifier.weight(1f).height(10.dp)) { Box(Modifier.fillMaxHeight().fillMaxWidth(n.toFloat() / max).background(color, RoundedCornerShape(5.dp))) }
                Text("  $n", fontSize = 13.sp, color = InkSecondary)
            }
        }
    }
}
