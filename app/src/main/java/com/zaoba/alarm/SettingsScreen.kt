package com.zaoba.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(settings: AppSettings, onSave: (AppSettings) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val currentWeek = WeekCalc.currentWeek(settings.semesterStart)
    var weekText by remember {
        mutableStateOf(if (currentWeek > 0) currentWeek.toString() else "")
    }
    var ranges by remember { mutableStateOf(Periods.ranges(settings.periodRanges)) }
    var ringtone by remember { mutableStateOf(settings.ringtoneUri) }
    var themeMode by remember { mutableStateOf(settings.themeMode) }
    var themeScheme by remember { mutableStateOf(settings.themeScheme) }
    var preview by remember { mutableStateOf<MediaPlayer?>(null) }

    // 权限自检原来用 remember{ } 只求值一次：从系统设置授权完返回，红点还是红的。
    // 跟着 ON_RESUME 重新求值。
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick += 1
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val weekOk = weekText.toIntOrNull()?.let { it in 1..40 } == true
    val rangesOk = ranges.all {
        WeekCalc.minutesOf(it.first) != Int.MAX_VALUE && WeekCalc.minutesOf(it.second) != Int.MAX_VALUE
    }

    fun stopPreview() {
        runCatching { preview?.stop() }
        runCatching { preview?.release() }
        preview = null
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    // SAF 选文件：不需要任何存储权限，选完持久化读取授权
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            ringtone = uri.toString()
        }
    }

    fun playPreview() {
        stopPreview()
        val u: Uri? = if (ringtone.isBlank()) {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        } else Uri.parse(ringtone)
        if (u == null) return
        runCatching {
            preview = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(ctx, u)
                prepare()
                start()
            }
        }
        scope.launch {
            delay(6000)
            stopPreview()
        }
    }

    fun save() {
        // 清空输入框 = 清除周次。以前这里 `?: settings.semesterStart` 会退回旧值，
        // 界面显示空白、实际周次还在，用户永远回不到「未设置」。
        val newStart = if (weekText.isBlank()) "" else
            weekText.toIntOrNull()?.takeIf { it in 1..40 }
                ?.let { WeekCalc.startFromCurrentWeek(it) }
                ?: settings.semesterStart
        val newRanges = if (rangesOk) {
            ranges.joinToString(",") { "${it.first}-${it.second}" }
        } else settings.periodRanges
        onSave(
            settings.copy(
                semesterStart = newStart,
                periodRanges = newRanges,
                ringtoneUri = ringtone,
                themeMode = themeMode,
                themeScheme = themeScheme
            )
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(20.dp))
        Text("设置", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Medium)

        SectionLabel("外观")
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("跟随系统" to 0, "日间" to 1, "夜间" to 2).forEach { (label, m) ->
                FilterChip(
                    selected = themeMode == m,
                    onClick = { themeMode = m },
                    label = { Text(label, fontSize = 12.sp) },
                    colors = chipColors()
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("雾蓝" to 0, "石墨" to 1, "暖沙" to 2).forEach { (label, s) ->
                FilterChip(
                    selected = themeScheme == s,
                    onClick = { themeScheme = s },
                    label = { Text(label, fontSize = 12.sp) },
                    colors = chipColors()
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "换完点下面的「保存」生效。",
            color = TextFaint, fontSize = 11.sp
        )

        SectionLabel("本周是第几周")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = weekText,
                onValueChange = { weekText = it.filter { c -> c.isDigit() }.take(2) },
                label = { Text("第几周") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(118.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    if (currentWeek > 0) "第 $currentWeek 周 · ${if (currentWeek % 2 == 1) "单周" else "双周"}"
                    else "还没设",
                    color = if (currentWeek > 0) Brand else TextDim,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(2.dp))
                Text("填一次就行，之后每周自动 +1", color = TextFaint, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "不用填开学日期。你知道这周是开学的第几周就填第几，比如现在第 12 周就填 12。",
            color = TextDim, fontSize = 11.sp, lineHeight = 17.sp
        )

        SectionLabel("节次时间")
        Box(Modifier.fillMaxWidth().card().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Column {
                ranges.forEachIndexed { i, r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Periods.labels[i],
                            color = TextMain,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        SmallTimeField(
                            value = r.first,
                            onChange = {
                                ranges = ranges.toMutableList().also { l -> l[i] = it to l[i].second }
                            }
                        )
                        Text("~", color = TextFaint, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        SmallTimeField(
                            value = r.second,
                            onChange = {
                                ranges = ranges.toMutableList().also { l -> l[i] = l[i].first to it }
                            }
                        )
                    }
                    if (i != ranges.lastIndex) {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (!rangesOk) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "时间格式不对，应为 08:00 这样。不修好会沿用上一次设置。",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "只用于算闹钟提前量和课表排序，界面上显示的是「早上第一大节」这种说法。",
            color = TextDim, fontSize = 11.sp, lineHeight = 17.sp
        )

        SectionLabel("闹钟铃声")
        Box(Modifier.fillMaxWidth().card().padding(15.dp)) {
            Column {
                Text(
                    ringtoneLabel(ctx, ringtone),
                    color = if (ringtone.isBlank()) TextDim else Brand,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "选本地文件。MP3 / M4A / OGG 都行，不需要给存储权限——系统只把这一个文件借给应用。",
                    color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { picker.launch(arrayOf("audio/*")) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Surface2,
                            contentColor = Brand
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 16.dp, vertical = 9.dp
                        )
                    ) { Text("选择文件", fontSize = 13.sp) }

                    OutlinedButton(
                        onClick = { playPreview() },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 16.dp, vertical = 9.dp
                        )
                    ) { Text("试听", color = TextDim, fontSize = 13.sp) }

                    if (ringtone.isNotBlank()) {
                        TextButton(onClick = {
                            stopPreview()
                            ringtone = ""
                        }) {
                            Text("用回默认", color = TextFaint, fontSize = 12.sp)
                        }
                    }
                }
                if (ringtone.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "文件如果被删掉或移走，响铃时会自动退回系统默认铃声——不会不响。",
                        color = TextFaint, fontSize = 10.sp, lineHeight = 15.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Button(
            onClick = { stopPreview(); save() },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = BgDeep),
            shape = RoundedCornerShape(14.dp)
        ) { Text("保存", fontSize = 14.sp, fontWeight = FontWeight.Medium) }

        SectionLabel("权限自检")

        val exactOk = remember(resumeTick) { AlarmScheduler.canScheduleExact(ctx) }
        StatusRow(
            title = "精确闹钟权限",
            ok = exactOk,
            hint = if (exactOk) "已授予" else "没授予，闹钟可能晚几分钟才响",
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                .setData(Uri.parse("package:" + ctx.packageName))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        )

        Spacer(Modifier.height(8.dp))

        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        val ignoringBattery = remember(resumeTick) { pm.isIgnoringBatteryOptimizations(ctx.packageName) }
        StatusRow(
            title = "电池优化白名单",
            ok = ignoringBattery,
            hint = if (ignoringBattery) "已在白名单里"
            else "不在白名单。系统会冻结应用，闹钟到点也不响 —— 点这里加进去",
            onClick = {
                runCatching {
                    ctx.startActivity(
                        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                            .setData(Uri.parse("package:" + ctx.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )

        Spacer(Modifier.height(8.dp))

        val hState = remember(resumeTick) { Health.state(ctx) }
        val hReason = remember(resumeTick) { Health.reason(ctx) }
        StatusRow(
            title = "最近一次排程",
            ok = hState == Health.OK,
            hint = when (hState) {
                Health.OK -> "排程成功，系统到点会唤醒应用"
                Health.FAILED -> hReason.ifBlank { "排程失败，检查上面的精确闹钟权限" }
                else -> "还没排过"
            },
            onClick = { }
        )

        Spacer(Modifier.height(8.dp))

        val launchOk = remember { Health.launchOk(ctx) }
        val launchReason = remember { Health.launchReason(ctx) }
        StatusRow(
            title = "响铃时弹出页面",
            ok = launchOk,
            hint = when {
                launchReason.isBlank() -> "还没响过铃。这一项要响一次才知道结果"
                launchOk -> launchReason
                else -> "$launchReason —— 点这里去开「后台弹出界面」（小米）"
            },
            onClick = { FullScreenCheck.openSettings(ctx) }
        )

        Spacer(Modifier.height(8.dp))

        StatusRow(
            title = "后台保活（小米必看）",
            ok = false,
            neutral = true,
            hint = "这一项系统不开放查询，需你手动确认：设置 → 应用设置 → 应用管理 → 早八闹钟 → 省电策略「无限制」，再打开「自启动」。",
            onClick = {
                runCatching {
                    ctx.startActivity(
                        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.parse("package:" + ctx.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )

        SectionLabel("关于")
        Box(Modifier.fillMaxWidth().card().padding(16.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("早八闹钟", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Text("v3.2.7", color = TextFaint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.height(8.dp))
                Text("GPL-3.0 · 开源 · 不联网", color = TextDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "这个应用没有 INTERNET 权限，代码层面就不可能上传任何东西。闹钟和课表全部存在手机本地。",
                    color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp
                )
            }
        }

        Spacer(Modifier.height(96.dp))
    }
}

private fun ringtoneLabel(ctx: Context, uri: String): String {
    if (uri.isBlank()) return "系统默认闹钟"
    return runCatching {
        ctx.contentResolver.query(Uri.parse(uri), null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i) else null
            } else null
        }
    }.getOrNull() ?: "自定义铃声"
}

@Composable
private fun SmallTimeField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == ':' }) },
        singleLine = true,
        textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
        modifier = Modifier.width(74.dp).height(48.dp)
    )
}

@Composable
private fun StatusRow(
    title: String,
    ok: Boolean,
    hint: String,
    onClick: () -> Unit,
    neutral: Boolean = false
) {
    Row(
        Modifier
            .fillMaxWidth()
            .card(radius = 14.dp)
            .clickable { onClick() }
            .padding(15.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(7.dp)
                .background(
                    when {
                        ok -> Brand
                        // 没法自动检测的项（比如后台保活）用中性灰。
                        // 四个自检里三个真红一个假红，人很快就对红点麻木了。
                        neutral -> TextFaint
                        else -> MaterialTheme.colorScheme.error
                    },
                    CircleShape
                )
        )
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontSize = 13.sp)
            Spacer(Modifier.height(2.dp))
            Text(hint, color = TextFaint, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}
