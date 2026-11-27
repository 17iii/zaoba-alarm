package com.zaoba.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.UUID

private val DAY_NAMES = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun TimetableScreen(
    courses: List<Course>,
    settings: AppSettings,
    alarmCount: Map<String, Int>,
    onEditCourse: (Course) -> Unit
) {
    val today = LocalDate.now()
    val week = WeekCalc.currentWeek(settings.semesterStart, today)
    val todayIdx = today.dayOfWeek.value

    // 同一时段有多门课时，先让用户选是哪一门
    var picker by remember { mutableStateOf<List<Course>?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("课表", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (week > 0) "第 $week 周 · ${if (week % 2 == 1) "单周" else "双周"}"
                    else "还没设周次，去设置里填「本周是第几周」",
                    color = if (week > 0) Brand else TextDim,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        if (courses.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .card()
                    .padding(20.dp)
            ) {
                Column {
                    Text("还没有课程", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点右下角 + 加一门。\n只录有早八的那几门就够用。",
                        color = TextDim,
                        fontSize = 13.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        } else {
            GridHeader(todayIdx)
            Spacer(Modifier.height(6.dp))

            (1..5).forEach { p ->
                Row(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .width(42.dp)
                            .height(66.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            Periods.short(p),
                            color = TextFaint,
                            fontSize = 10.sp
                        )
                    }
                    (1..5).forEach { d ->
                        val cell = courses.filter { it.day == d && it.period == p }
                        val c = cell.firstOrNull()
                        Box(Modifier.weight(1f).height(66.dp).padding(2.dp)) {
                            if (c != null) {
                                CourseCell(
                                    c = c,
                                    // 同一时段常有两门课（单周 A、双周 B）。以前 firstOrNull
                                    // 只画一门，另一门既看不见也点不进去 —— 用户以为课没录上。
                                    extra = cell.size - 1,
                                    hasAlarm = (alarmCount[c.id] ?: 0) > 0,
                                    // 不是本周的课（单双周对不上）灰显，而不是直接消失
                                    active = WeekCalc.isCourseActive(c, week),
                                    onClick = {
                                        // 有第二门就弹选择，别让另一门永远点不到
                                        if (cell.size > 1) picker = cell else onEditCourse(c)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            val weekend = courses.filter { it.day >= 6 }
                .sortedWith(compareBy({ it.day }, { it.period }))
            if (weekend.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("周末", color = TextFaint, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                weekend.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .card(radius = 12.dp)
                            .clickable { onEditCourse(c) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("周${DAY_NAMES[c.day - 1]}", color = TextDim, fontSize = 11.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(Periods.short(c.period), color = Brand, fontSize = 11.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(c.name, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (c.room.isNotBlank()) Text(c.room, color = TextFaint, fontSize = 11.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(96.dp))
    }

    // 同一格多门课：列出来让用户自己挑，而不是默认只有第一门能被编辑
    val options = picker
    if (options != null) {
        AlertDialog(
            onDismissRequest = { picker = null },
            title = {
                Text(
                    "这个时段有 ${options.size} 门课",
                    color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Medium
                )
            },
            text = {
                Column {
                    options.forEach { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    picker = null
                                    onEditCourse(c)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(Periods.short(c.period), color = Brand, fontSize = 12.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                c.name,
                                color = TextMain, fontSize = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (c.parity == 1) "单周" else if (c.parity == 2) "双周" else "每周",
                                color = TextFaint, fontSize = 11.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picker = null }) {
                    Text("取消", color = TextDim, fontSize = 13.sp)
                }
            },
            containerColor = Surface1
        )
    }
}

@Composable
private fun GridHeader(todayIdx: Int) {
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(42.dp))
        (1..5).forEach { d ->
            Text(
                "周${DAY_NAMES[d - 1]}",
                color = if (d == todayIdx) Brand else TextFaint,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CourseCell(c: Course, extra: Int, hasAlarm: Boolean, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .card(Surface1, 10.dp)
            .clickable { onClick() }
    ) {
        // 有闹钟的课：左侧一条竖线。这是课程表 App 的通用语言，比角落里一个小圆点好认
        if (hasAlarm) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(2.dp)
                    .fillMaxHeight()
                    .padding(vertical = 7.dp)
                    .background(Brand, RoundedCornerShape(1.dp))
                    .alpha(if (active) 1f else 0.32f)
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = if (hasAlarm) 9.dp else 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .alpha(if (active) 1f else 0.32f)
        ) {
            Text(
                c.name,
                color = TextMain,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                c.room,
                color = TextFaint,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // 同格还有别的课：标个 +N，至少让人知道没丢
        if (extra > 0) {
            Text(
                "+$extra",
                color = Brand,
                fontSize = 9.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 4.dp)
            )
        }
    }
}

@Composable
fun CourseEditor(
    initial: Course?,
    periodRanges: String,
    linkedAlarmCount: Int,
    onDismiss: () -> Unit,
    onSave: (Course) -> Unit,
    onDelete: (() -> Unit)?,
    onMakeAlarm: ((Course) -> Unit)?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var room by remember { mutableStateOf(initial?.room ?: "") }
    var day by remember { mutableIntStateOf(initial?.day ?: 1) }
    var period by remember { mutableIntStateOf(initial?.period ?: 1) }
    var from by remember { mutableStateOf((initial?.weekFrom ?: 1).toString()) }
    var to by remember { mutableStateOf((initial?.weekTo ?: 16).toString()) }
    var parity by remember { mutableIntStateOf(initial?.parity ?: 0) }

    val valid = name.isNotBlank() && from.toIntOrNull() != null && to.toIntOrNull() != null

    Column(
        Modifier
            .fillMaxSize()
            .background(BgDeep)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        TopBar(
            title = if (initial == null) "添加课程" else "编辑课程",
            onBack = onDismiss
        )

        Spacer(Modifier.height(22.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("课程名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = room,
            onValueChange = { room = it },
            label = { Text("教室") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        SectionLabel("周几")
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DAY_NAMES.forEachIndexed { i, n ->
                FilterChip(
                    selected = day == i + 1,
                    onClick = { day = i + 1 },
                    label = { Text(n, fontSize = 12.sp) },
                    colors = chipColors()
                )
            }
        }

        SectionLabel("第几大节")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Periods.labels.forEachIndexed { i, label ->
                val p = i + 1
                Row(
                    Modifier
                        .fillMaxWidth()
                        .card(if (period == p) Surface2 else Surface1, 12.dp)
                        .clickable { period = p }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .background(
                                if (period == p) Brand else Surface2,
                                CircleShape
                            )
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        label,
                        color = if (period == p) TextMain else TextDim,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(Periods.rangeText(p, periodRanges), color = TextFaint, fontSize = 11.sp)
                }
            }
        }

        SectionLabel("周次范围")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = from,
                onValueChange = { from = it.filter { c -> c.isDigit() } },
                label = { Text("从第几周") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = to,
                onValueChange = { to = it.filter { c -> c.isDigit() } },
                label = { Text("到第几周") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        SectionLabel("单双周")
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("每周" to 0, "单周" to 1, "双周" to 2).forEach { (label, p) ->
                FilterChip(
                    selected = parity == p,
                    onClick = { parity = p },
                    label = { Text(label, fontSize = 12.sp) },
                    colors = chipColors()
                )
            }
        }

        Spacer(Modifier.height(26.dp))

        Button(
            onClick = {
                onSave(
                    Course(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        name = name.trim(),
                        room = room.trim(),
                        day = day,
                        period = period,
                        weekFrom = from.toIntOrNull() ?: 1,
                        weekTo = to.toIntOrNull() ?: 16,
                        parity = parity
                    )
                )
            },
            enabled = valid,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = BgDeep),
            shape = RoundedCornerShape(14.dp)
        ) { Text("保存", fontSize = 15.sp) }

        // 一门课可以挂多个闹钟（7:20 一个、7:40 一个），不限制，只提示现状
        if (onMakeAlarm != null && initial != null) {
            if (linkedAlarmCount > 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "已经有 $linkedAlarmCount 个闹钟关联这门课。可以再加，比如 7:20 一个、7:40 一个，两个都会响。",
                    color = TextDim,
                    fontSize = 11.sp,
                    lineHeight = 17.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onMakeAlarm(initial) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Surface2,
                    contentColor = Brand
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    if (linkedAlarmCount > 0) "再设一个闹钟" else "为这门课设一个闹钟",
                    fontSize = 14.sp
                )
            }
        }

        if (onDelete != null) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Surface1,
                    contentColor = MaterialTheme.colorScheme.error
                ),
                shape = RoundedCornerShape(14.dp)
            ) { Text("删除这门课", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
internal fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(40.dp)
                .clickable { onBack() },
            contentAlignment = Alignment.CenterStart
        ) {
            Text("←", color = TextDim, fontSize = 22.sp)
        }
        Spacer(Modifier.width(4.dp))
        Text(title, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun SectionLabel(t: String) {
    Spacer(Modifier.height(20.dp))
    Text(t, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(9.dp))
}

@Composable
internal fun chipColors() = androidx.compose.material3.FilterChipDefaults.filterChipColors(
    selectedContainerColor = Brand,
    selectedLabelColor = BgDeep,
    containerColor = Surface1,
    labelColor = TextDim
)
