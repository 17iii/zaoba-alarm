package com.zaoba.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

class RingActivity : ComponentActivity() {

    private var alarmId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        alarmId = intent.getStringExtra("alarm_id").orEmpty()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 不再强制拉到最亮：早上刚醒那一下太刺眼。保持常亮即可，亮度交给系统

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* 返回键不关闭闹钟 */ }
        })

        setContent {
            ZaobaTheme { RingScreen(alarmId = alarmId, onClose = { dismissAlarm() }) }
        }
    }

    /**
     * singleTop 下，页面已存在时新的触发走这里而不是 onCreate。
     * 换成另一个闹钟就重建界面；同一个闹钟重复触发只重新亮屏解锁。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getStringExtra("alarm_id").orEmpty()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (id.isNotEmpty() && id != alarmId) {
            alarmId = id
            recreate()
        }
    }

    private fun dismissAlarm() {
        runCatching {
            startService(Intent(this, AlarmService::class.java).apply {
                action = AlarmService.ACTION_STOP
            })
        }
        finishAndRemoveTask()
    }
}

@Composable
fun RingScreen(alarmId: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var alarm by remember { mutableStateOf<Alarm?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var todayCourses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var now by remember { mutableStateOf(LocalTime.now()) }

    // 离开 App 就把当前这一段作废：回来题目重出、输入清空
    var resetKey by rememberSaveable { mutableIntStateOf(0) }
    var leftApp by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> leftApp = true
                Lifecycle.Event.ON_START -> if (leftApp) {
                    leftApp = false
                    resetKey += 1
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1000)
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            val a = Store.loadAlarms(ctx).find { it.id == alarmId }
            alarm = a
            val s = Store.loadSettings(ctx)
            val all = Store.loadCourses(ctx)
            val today = LocalDate.now()
            val w = WeekCalc.weekOf(s.semesterStart, today)
            todayCourses = WeekCalc.coursesOn(all, today, w)
        }
        // 读不到闹钟不能一直卡在「正在起床…」：页面没有按钮、返回键被拦、
        // 通知也关不掉 —— 那就只能重启手机。3 秒后给一个逃生门。
        if (alarm == null) {
            delay(3000)
            loadFailed = true
        }
    }

    val a = alarm
    if (a == null) {
        Box(Modifier.fillMaxSize().background(BgDeep), contentAlignment = Alignment.Center) {
            if (!loadFailed) {
                Text("正在起床…", color = TextDim, fontSize = 14.sp)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("闹钟数据读不出来", color = TextMain, fontSize = 17.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "声音还在响。先按下面这个按钮停掉，再去检查闹钟是不是被删了。",
                        color = TextDim, fontSize = 13.sp, lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 36.dp)
                    )
                    Spacer(Modifier.height(22.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.65f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Surface1)
                            .clickable { onClose() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("停止响铃", color = TextMain, fontSize = 15.sp)
                    }
                }
            }
        }
        return
    }

    // 「有课」= 没有继续睡这条出口；「没课」= 给两个选择。和是否关联课程独立
    val linked = if (a.courseIds.isEmpty()) emptyList()
    else todayCourses.filter { it.id in a.courseIds }
    val forced = a.strictMode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .statusBarsPadding()
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = TextMain,
            fontSize = 76.sp,
            fontWeight = FontWeight.Light,
            fontFamily = FontFamily.Monospace
        )
        Text(text = dateLabel(), color = TextDim, fontSize = 13.sp)

        Spacer(Modifier.height(18.dp))

        // 没课模式不显示任何课程信息：它跟课表无关，
        // 显示「今天第一节 物理」只会让人以为自己还在有课模式
        if (forced) {
            CourseEvidence(
                linkedCount = a.courseIds.size,
                linked = linked
            )
        }

        Spacer(Modifier.weight(1f))

        if (forced) {
            TaskFlow(
                tasks = a.tasks.ifEmpty { listOf(Alarm.TASK_DIGITS) },
                passwordLength = a.passwordLength,
                resetKey = resetKey,
                onAllDone = onClose
            )
        } else {
            ChoicePanel(onSleep = onClose)
        }

        Spacer(Modifier.weight(1f))

        if (forced) {
            Text(
                text = "这个闹钟设成了「有课」，没有其他关闭方式",
                color = TextDim.copy(alpha = 0.55f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun dateLabel(): String {
    val d = LocalDate.now()
    val w = listOf("一", "二", "三", "四", "五", "六", "日")[d.dayOfWeek.value - 1]
    return "${d.monthValue} 月 ${d.dayOfMonth} 日 · 周$w"
}

@Composable
private fun CourseEvidence(
    linkedCount: Int,
    linked: List<Course>
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Column {
            when {
                linkedCount > 0 && linked.isNotEmpty() -> {
                    Text("今天这门课", color = Brand, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    linked.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                Periods.label(c.period),
                                color = Brand,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                c.name,
                                color = TextMain,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (c.room.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(c.room, color = TextDim, fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                linkedCount > 0 -> {
                    Text("今天没有关联课程", color = Brand, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "这个闹钟关联了 $linkedCount 门课，今天一门都没排。",
                        color = TextDim,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                }
                else -> {
                    Text("有课模式", color = Brand, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "没关联课表也没关系，这个闹钟就是要求你输密码才能关。",
                        color = TextDim,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoicePanel(onSleep: () -> Unit) {
    var pressing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pressing) {
        if (!pressing) {
            progress = 0f
            return@LaunchedEffect
        }
        val start = System.currentTimeMillis()
        while (true) {
            val elapsed = System.currentTimeMillis() - start
            progress = (elapsed / 3000f).coerceIn(0f, 1f)
            if (elapsed >= 3000L) {
                onSleep()
                break
            }
            delay(30)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("要起床吗", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text(
            "这个闹钟设成了「没课」。\n想接着睡，按住下面的按钮 3 秒。",
            color = TextDim,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(26.dp))

        // 只有一个按钮。按住 3 秒才关，中间松手就归零 —— 半睡状态下单击太容易误触
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Surface1)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressing = true
                            tryAwaitRelease()
                            pressing = false
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(Brand.copy(alpha = 0.28f))
            )
            Text(
                text = if (pressing) "别松手…" else "按住 3 秒 · 继续睡",
                color = if (pressing) Brand else TextDim,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun PasswordPad(passwordLength: Int, onSuccess: () -> Unit) {
    var extra by rememberSaveable { mutableIntStateOf(0) }
    var target by rememberSaveable { mutableStateOf(randomDigits(passwordLength)) }
    var input by rememberSaveable { mutableStateOf("") }
    var attempts by rememberSaveable { mutableIntStateOf(0) }

    val len = passwordLength + extra
    val lines = target.chunked(8)

    val fontSize: TextUnit = when {
        target.length <= 4 -> 42.sp
        target.length <= 8 -> 32.sp
        target.length <= 12 -> 24.sp
        else -> 20.sp
    }

    fun press(k: String) {
        if (k == "DEL") {
            input = input.dropLast(1)
            return
        }
        if (input.length >= len) return
        val next = input + k
        input = next
        if (next.length == len) {
            if (next == target) {
                onSuccess()
            } else {
                attempts += 1
                input = ""
                if (attempts % 3 == 0) {
                    extra += 4
                    target = randomDigits(passwordLength + extra)
                }
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("输入下面这串数字", color = TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))

        // 每 8 位一行，位数越多字号越小，16 位也不会溢出
        lines.forEach { line ->
            Text(
                text = line.chunked(4).joinToString("  "),
                color = Brand,
                fontSize = fontSize,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
        }

        Spacer(Modifier.height(14.dp))

        // 圆点指示，输入一个亮一个。已输入的略大，未输入的略小，比一排等宽竖条有层次
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(len) { i ->
                val filled = i < input.length
                Box(
                    modifier = Modifier
                        .size(if (filled) 9.dp else 7.dp)
                        .background(
                            if (filled) Brand else Border,
                            RoundedCornerShape(50)
                        )
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = if (attempts == 0) "输错 3 次会再加长 4 位" else "已输错 $attempts 次",
            color = if (attempts > 0) MaterialTheme.colorScheme.error else TextDim.copy(alpha = 0.5f),
            fontSize = 11.sp
        )

        Spacer(Modifier.height(16.dp))

        DigitsPad(onKey = { press(it) })
    }
}

private fun randomDigits(n: Int): String {
    val sb = StringBuilder(n)
    repeat(n) { sb.append(Random.nextInt(0, 10)) }
    return sb.toString()
}

/**
 * 任务串联：按 [tasks] 顺序一段段完成，全部通过才 [onAllDone]。
 * [resetKey] 变了就让当前这一段重来（重新出题、清空输入）。
 */
@Composable
private fun TaskFlow(
    tasks: List<String>,
    passwordLength: Int,
    resetKey: Int,
    onAllDone: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val total = tasks.size
    val current = tasks.getOrNull(step).orEmpty()

    fun advance() {
        if (step < total - 1) step += 1 else onAllDone()
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (total > 1) {
            Text(
                "第 ${step + 1} 步 / 共 $total 步",
                color = TextFaint,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(12.dp))
        }

        key(step, resetKey) {
            when (current) {
                Alarm.TASK_MATH -> MathTask(onSuccess = { advance() })
                else -> PasswordPad(passwordLength = passwordLength, onSuccess = { advance() })
            }
        }
    }
}

@Composable
private fun MathTask(onSuccess: () -> Unit) {
    val a = remember { Random.nextInt(12, 49) }
    val b = remember { Random.nextInt(3, 10) }
    val answer = a * b
    var input by remember { mutableStateOf("") }

    LaunchedEffect(input) {
        if (input.isEmpty()) return@LaunchedEffect
        if (input.toIntOrNull() == answer) {
            onSuccess()
        } else if (input.length >= 3) {
            delay(350)
            input = ""
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("算出来才能关", color = TextDim, fontSize = 12.sp)

        Spacer(Modifier.height(16.dp))

        Text(
            "$a × $b =",
            color = Brand,
            fontSize = 38.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .background(Surface2, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (input.isEmpty()) "输入答案" else input,
                color = if (input.isEmpty()) TextFaint else TextMain,
                fontSize = if (input.isEmpty()) 14.sp else 30.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(Modifier.height(18.dp))

        DigitsPad { k ->
            if (k == "DEL") {
                input = input.dropLast(1)
            } else if (input.length < 3) {
                input += k
            }
        }
    }
}

@Composable
private fun DigitsPad(onKey: (String) -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "DEL")
    )
    rows.forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { k ->
                if (k.isEmpty()) {
                    Spacer(Modifier.size(64.dp))
                } else {
                    val isDel = k == "DEL"
                    // clip 必须在 background 之前，否则水波纹和底色会溢出成方角
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isDel) Surface2 else Surface1)
                            .then(
                                if (isDel) Modifier
                                else Modifier.border(0.5.dp, Border, RoundedCornerShape(18.dp))
                            )
                            .clickable { onKey(k) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isDel) "⌫" else k,
                            color = if (isDel) TextDim else TextMain,
                            fontSize = if (isDel) 19.sp else 24.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
