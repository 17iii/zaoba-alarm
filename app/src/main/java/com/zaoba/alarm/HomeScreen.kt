package com.zaoba.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

private val DAY_CHARS = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun HomeScreen(
    alarms: List<Alarm>,
    courses: List<Course>,
    settings: AppSettings,
    onToggle: (Alarm, Boolean) -> Unit,
    onEdit: (Alarm) -> Unit
) {
    val sorted = alarms.sortedBy { it.hour * 60 + it.minute }
    val enabledCount = sorted.count { it.enabled }
    val next = sorted.filter { it.enabled }
        .mapNotNull { a -> AlarmScheduler.nextTrigger(a, settings.semesterStart)?.let { it to a } }
        .minByOrNull { it.first }
    val ctx = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(20.dp))
        Text("早八闹钟", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text("没有跳过按钮", color = TextFaint, fontSize = 12.sp)

        Spacer(Modifier.height(20.dp))

        NextCard(next, courses, enabledCount)

        Spacer(Modifier.height(12.dp))
        FullScreenBanner()

        Spacer(Modifier.height(22.dp))

        if (sorted.isEmpty()) {
            Box(Modifier.fillMaxWidth().card().padding(20.dp)) {
                Column {
                    Text("还没有闹钟", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点右下角 + 加一个。\n建议先设 3 分钟后的，锁屏试一次再睡。",
                        color = TextDim, fontSize = 13.sp, lineHeight = 21.sp
                    )
                }
            }
        } else {
            Text("全部闹钟", color = TextFaint, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            sorted.forEach { a ->
                AlarmCard(a, courses, onToggle = { onToggle(a, it) }, onEdit = { onEdit(a) })
                Spacer(Modifier.height(10.dp))
            }
        }

        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun FullScreenBanner() {
    val ctx = LocalContext.current
    if (!FullScreenCheck.blocked(ctx)) return
    val dnd = FullScreenCheck.dndOn(ctx)
    Box(
        Modifier
            .fillMaxWidth()
            .card(Surface2)
            .clickable { FullScreenCheck.openSettings(ctx) }
            .padding(16.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    "响铃时任务页可能弹不出来",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (dnd) "勿扰模式开着，系统会拒掉全屏提醒。闹钟照样响，但页面不会自己弹出来 —— 点这里去关勿扰。"
                else "页面不会自己弹出来。\n小米 / 红米：设置 → 应用设置 → 应用管理 → 早八闹钟 → 权限管理 → 打开「后台弹出界面」。\n其他机型：特殊权限 → 全屏通知。",
                color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun NextCard(next: Pair<Long, Alarm>?, courses: List<Course>, enabledCount: Int) {
    Box(Modifier.fillMaxWidth().card(Surface2).padding(20.dp)) {
        Column {
            Text("下一次响铃", color = TextFaint, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))

            if (next == null) {
                // 有启用却算不出下一次 = 排程失败。以前这里一律说「还没有启用的闹钟」，
                // 等于把故障说成正常 —— 用户以为关了，其实配好了永远不响。
                Text(
                    if (enabledCount > 0) "$enabledCount 个闹钟无法排程" else "还没有启用的闹钟",
                    color = if (enabledCount > 0) MaterialTheme.colorScheme.error else TextDim,
                    fontSize = 17.sp
                )
            } else {
                val dt = Instant.ofEpochMilli(next.first).atZone(ZoneId.systemDefault())
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "%02d:%02d".format(dt.hour, dt.minute),
                        color = Brand,
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Light,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        dayLabelOf(next.first),
                        color = TextDim, fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                val a = next.second
                val linked = courses.filter { it.id in a.courseIds }
                if (a.strictMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).background(Brand, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (linked.isEmpty()) "有课模式 · 必须输密码"
                            else linked.joinToString("、") { it.name } + " · 必须输密码",
                            color = Brand, fontSize = 12.sp
                        )
                    }
                } else {
                    Text("没课模式 · 响铃后可以长按继续睡", color = TextFaint, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun AlarmCard(a: Alarm, courses: List<Course>, onToggle: (Boolean) -> Unit, onEdit: () -> Unit) {
    val linked = courses.filter { it.id in a.courseIds }

    Row(
        Modifier
            .fillMaxWidth()
            .card()
            .clickable { onEdit() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(if (a.strictMode) 54.dp else 0.dp)
                .background(Brand, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(15.dp))

        Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
            Text(
                "%02d:%02d".format(a.hour, a.minute),
                color = if (a.enabled) TextMain else TextFaint,
                fontSize = 30.sp,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(2.dp))
            Text(repeatLabel(a), color = TextFaint, fontSize = 11.sp)
            if (a.strictMode && linked.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    linked.joinToString("、") { it.name },
                    color = Brand, fontSize = 11.sp, maxLines = 1
                )
            }
        }

        Switch(
            checked = a.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgDeep,
                checkedTrackColor = Brand,
                uncheckedThumbColor = TextFaint,
                uncheckedTrackColor = Surface2
            ),
            modifier = Modifier.padding(end = 16.dp)
        )
    }
}

private fun repeatLabel(a: Alarm): String {
    if (a.days.isEmpty()) return "仅一次"
    val s = if (a.days == listOf(1, 2, 3, 4, 5)) "周一到周五"
    else a.days.sorted().joinToString(" ") { "周" + DAY_CHARS[it - 1] }
    return when (a.parity) {
        1 -> "$s · 单周"
        2 -> "$s · 双周"
        else -> s
    }
}

private fun dayLabelOf(ts: Long): String {
    val dt = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDateTime.now().toLocalDate(), dt.toLocalDate())
    return when (days) {
        0L -> "今天"
        1L -> "明天"
        else -> "周" + DAY_CHARS[dt.dayOfWeek.value - 1]
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditor(
    initial: Alarm?,
    prefillCourse: Course?,
    courses: List<Course>,
    periodRanges: String,
    semesterStart: String,
    onDismiss: () -> Unit,
    onSave: (Alarm) -> Unit,
    onDelete: (() -> Unit)?
) {
    val base = initial ?: prefillCourse?.let { c ->
        val mins = Periods.startMinutes(c.period, periodRanges)
        val shifted = if (mins == Int.MAX_VALUE) 7 * 60 else (mins - 40 + 1440) % 1440
        Alarm(
            id = UUID.randomUUID().toString(),
            hour = shifted / 60,
            minute = shifted % 60,
            days = listOf(c.day),
            courseIds = listOf(c.id),
            strictMode = true
        )
    }

    var days by remember { mutableStateOf(base?.days ?: listOf(1, 2, 3, 4, 5)) }
    var parity by remember { mutableIntStateOf(base?.parity ?: 0) }
    var pwLen by remember { mutableIntStateOf(base?.passwordLength ?: 8) }
    var volume by remember { mutableStateOf((base?.startVolume ?: 30).toFloat()) }
    var linkedIds by remember { mutableStateOf(base?.courseIds ?: emptyList()) }
    var strict by remember { mutableStateOf(base?.strictMode ?: true) }
    var tasks by remember {
        mutableStateOf(base?.tasks?.ifEmpty { listOf(Alarm.TASK_DIGITS) } ?: listOf(Alarm.TASK_DIGITS))
    }
    var showCoursePicker by remember { mutableStateOf(false) }

    val tp = rememberTimePickerState(
        initialHour = base?.hour ?: 7,
        initialMinute = base?.minute ?: 20,
        is24Hour = true
    )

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
            title = if (initial == null) "新建闹钟" else "编辑闹钟",
            onBack = onDismiss
        )

        if (prefillCourse != null && initial == null) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().card(Surface2, 14.dp).padding(14.dp)) {
                Text(
                    "从「${prefillCourse.name}」生成：${Periods.label(prefillCourse.period)} 提前 40 分钟，已自动关联",
                    color = Brand, fontSize = 12.sp, lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(state = tp)
        }

        SectionLabel("重复")
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DAY_CHARS.forEachIndexed { i, n ->
                val d = i + 1
                FilterChip(
                    selected = d in days,
                    onClick = { days = if (d in days) days - d else (days + d).sorted() },
                    label = { Text(n, fontSize = 12.sp) },
                    colors = chipColors()
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(
                "每天" to listOf(1, 2, 3, 4, 5, 6, 7),
                "工作日" to listOf(1, 2, 3, 4, 5),
                "仅一次" to emptyList<Int>()
            ).forEach { (label, set) ->
                TextButton(onClick = { days = set }) {
                    Text(label, color = TextFaint, fontSize = 11.sp)
                }
            }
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
        // 单双周依赖「本周是第几周」。没填的话系统不知道哪天是单周，
        // 会按每周响 —— 不提示的话用户会觉得"我明明选了双周"
        if (parity != 0 && semesterStart.isBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "还没设「本周是第几周」，单双周判断不了，这个闹钟会先按每周响。" +
                    "去设置页填一下就能按周算。",
                color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 17.sp
            )
        }

        SectionLabel("关闭方式")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerCard(
                title = "有课",
                sub = "只能输密码",
                selected = strict,
                modifier = Modifier.weight(1f),
                onClick = { strict = true }
            )
            PickerCard(
                title = "没课",
                sub = "可以继续睡",
                selected = !strict,
                modifier = Modifier.weight(1f),
                onClick = { strict = false }
            )        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (strict) "响铃后没有继续睡出口，必须完成下面的任务。没录课表也能用。"
            else "响铃后给一个「继续睡」按钮，长按 3 秒才关。",
            color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
        )

        SectionLabel("关闭任务")
        if (strict) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerCard(
                    title = "输入数字",
                    sub = "照着屏幕敲",
                    selected = Alarm.TASK_DIGITS in tasks,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        tasks = if (Alarm.TASK_DIGITS in tasks) {
                            // 至少留一个，不允许两个都取消
                            if (tasks.size == 1) tasks else tasks - Alarm.TASK_DIGITS
                        } else tasks + Alarm.TASK_DIGITS
                    }
                )
                PickerCard(
                    title = "数学题",
                    sub = "算两位数乘法",
                    selected = Alarm.TASK_MATH in tasks,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        tasks = if (Alarm.TASK_MATH in tasks) {
                            if (tasks.size == 1) tasks else tasks - Alarm.TASK_MATH
                        } else tasks + Alarm.TASK_MATH
                    }
                )
            }

            // 位数是「输入数字」这个任务的参数，紧贴它，不隔着别的设置项
            if (Alarm.TASK_DIGITS in tasks) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "数字位数",
                        color = TextMain,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.width(12.dp))
                    listOf(4, 8, 16).forEach { n ->
                        FilterChip(
                            selected = pwLen == n,
                            onClick = { pwLen = n },
                            label = { Text("$n 位", fontSize = 12.sp) },
                            colors = chipColors()
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (tasks.size > 1) "两段依次完成：先输入数字，再算数学题。中途离开 App，当前这段重来。"
                else "只做这一段。中途离开 App，回来要从头再来。",
                color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
            )
        } else {
            // 没课模式就一条路：长按 3 秒。再挂任务就是自相矛盾
            Box(Modifier.fillMaxWidth().card(Surface1, 14.dp).padding(14.dp)) {
                Text(
                    "没课模式不设任务。\n响铃后只有一个「继续睡」按钮，按住 3 秒关闭。",
                    color = TextFaint,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        SectionLabel("关联课程（可选）")
        if (strict) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .card()
                    .clickable { showCoursePicker = !showCoursePicker }
                    .padding(16.dp)
            ) {
                Column {
                    val linked = courses.filter { it.id in linkedIds }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (linkedIds.isEmpty()) "没有关联课程" else "已关联 ${linkedIds.size} 门",
                            color = if (linkedIds.isEmpty()) TextDim else Brand,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.weight(1f))
                        Text(if (showCoursePicker) "收起" else "选择", color = Brand, fontSize = 12.sp)
                    }
                    if (linked.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            linked.joinToString("、") { it.name },
                            color = TextMain, fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "可以多选。响铃时按周几自动挑出今天那门课的课名和教室。",
                        color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
                    )
                }
            }

            if (showCoursePicker) {
                Spacer(Modifier.height(10.dp))
                if (courses.isEmpty()) {
                    Text("课表是空的，先去「课表」页加课程。", color = TextDim, fontSize = 12.sp)
                } else {
                    // 紧凑列表：一屏能看八九门，不用滚半天
                    courses.sortedWith(compareBy({ it.day }, { it.period })).forEach { c ->
                        val checked = c.id in linkedIds
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { linkedIds = if (checked) linkedIds - c.id else linkedIds + c.id }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    linkedIds = if (checked) linkedIds - c.id else linkedIds + c.id
                                },
                                colors = CheckboxDefaults.colors(checkedColor = Brand),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("周${DAY_CHARS[c.day - 1]}", color = TextFaint, fontSize = 11.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(Periods.short(c.period), color = Brand, fontSize = 11.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                c.name,
                                color = if (checked) TextMain else TextDim,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (c.room.isNotBlank()) {
                                Text(c.room, color = TextFaint, fontSize = 10.sp)
                            }
                        }
                        HorizontalDivider(color = Border, thickness = 0.5.dp)
                    }

                    // 选了课之后，重复日大概率应该跟课程对齐
                    val courseDays = courses.filter { it.id in linkedIds }.map { it.day }.distinct().sorted()
                    if (courseDays.isNotEmpty() && courseDays != days) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { days = courseDays }) {
                            Text(
                                "这些课在 ${courseDays.joinToString("、") { "周" + DAY_CHARS[it - 1] }}，按它同步重复日",
                                color = Brand, fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        } else {
            // 没课模式没有「必须起床」的语义，关联课程没有意义
            Box(
                Modifier
                    .fillMaxWidth()
                    .card(Surface1, 14.dp)
                    .padding(14.dp)
            ) {
                Text(
                    "没课模式不需要关联课程。\n想把课程信息显示在响铃页，把上面切成「有课」。",
                    color = TextFaint,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        SectionLabel("起始音量 ${volume.toInt()}%")
        Slider(value = volume, onValueChange = { volume = it }, valueRange = 5f..100f)
        Text("宿舍场景建议 10%~20%，10 秒后往上爬", color = TextFaint, fontSize = 11.sp)

        Spacer(Modifier.height(26.dp))

        Button(
            onClick = {
                onSave(
                    Alarm(
                        id = initial?.id ?: base?.id ?: UUID.randomUUID().toString(),
                        hour = tp.hour,
                        minute = tp.minute,
                        enabled = initial?.enabled ?: true,
                        days = days,
                        parity = parity,
                        passwordLength = pwLen,
                        startVolume = volume.toInt(),
                        courseIds = if (strict) linkedIds else emptyList(),
                        strictMode = strict,
                        // 没课模式用不到任务，存默认值，别留一份用不上的配置
                        tasks = if (strict) {
                            tasks.distinct()
                                .sortedBy { if (it == Alarm.TASK_DIGITS) 0 else 1 }
                                .ifEmpty { listOf(Alarm.TASK_DIGITS) }
                        } else listOf(Alarm.TASK_DIGITS)
                    )
                )
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = BgDeep),
            shape = RoundedCornerShape(14.dp)
        ) { Text("保存", fontSize = 15.sp, fontWeight = FontWeight.Medium) }

        if (onDelete != null) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Surface1, contentColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp)
            ) { Text("删除这个闹钟", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun PickerCard(
    title: String,
    sub: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .background(if (selected) BrandGhost else Surface1, RoundedCornerShape(14.dp))
            .border(
                0.5.dp,
                if (selected) Brand else Border,
                RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 14.dp)
    ) {
        Column {
            Text(
                title,
                color = if (selected) Brand else TextDim,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(3.dp))
            Text(sub, color = TextFaint, fontSize = 11.sp)
        }
    }
}
