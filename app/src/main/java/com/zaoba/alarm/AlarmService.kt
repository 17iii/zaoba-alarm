package com.zaoba.alarm

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.min

/**
 * 响铃服务。三件事必须保证：
 * 1. 不会静默失败（铃声加载不到就振动，绝不无声退出）
 * 2. 用户按音量键也压不下去
 * 3. 3 分钟降级、5 分钟排后备闹钟，但任何阶段都不放行关闭
 */
class AlarmService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(Dispatchers.IO)
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var alarmId = ""
    private var startedAt = 0L
    private var phase = 1
    private var currentVolume = 0.3f
    private var lastBumpAt = 0L
    private var cycleStart = 0L

    /**
     * 正在响的时候又来了新闹钟（比如 13:50 和 14:00 都关联了同一批课），
     * 不能直接忽略——否则前一个关掉后，后一个就再也不会响。
     * 排队，等当前这个关掉立刻接着响。
     */
    private val pending = mutableListOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * 锁屏状态下应用被禁止拉起界面，但「用户刚解锁」是一个明确的用户动作 ——
     * 系统对这个时机宽容得多。所以挂一个解锁监听：铃声照响，人一解锁页面就出来。
     */
    private val userPresent = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT && startedAt > 0L) {
                handler.post { tryBringUpRingScreen() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching {
            val f = IntentFilter(Intent.ACTION_USER_PRESENT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // 收系统广播必须用 EXPORTED，NOT_EXPORTED 只收自己应用发的，注册会直接失败
                registerReceiver(userPresent, f, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(userPresent, f)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRinging()
            return START_NOT_STICKY
        }
        val id = intent?.getStringExtra("alarm_id").orEmpty()
        if (id.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        // 后备闹钟（阶段 3 排的那个）到点时，服务多半还活着。
        // 照常走早退分支的话，这次触发会被自己吞掉 —— 通知里「5 分钟后会再响一次」就成了空话。
        // 带 force_replay 的触发直接重置这一轮，重新播。
        val force = intent?.getBooleanExtra(EXTRA_FORCE, false) == true

        if (force) {
            handler.removeCallbacksAndMessages(null)
            strongVibrate(false)
            releasePlayer()
            startedAt = 0L
            phase = 1
            currentVolume = 0.3f
            lastBumpAt = 0L
            cycleStart = 0L
        } else {
            // 已经有一个在响（或正在启动）就排队。
            // 用 alarmId 判断而不是 startedAt —— startedAt 是异步设置的，
            // 两个闹钟在同一分钟触发时，第二次进来 startedAt 还是 0，会覆盖掉第一个。
            if (alarmId.isNotEmpty() && alarmId != id) {
                if (id !in pending) pending.add(id)
                return START_STICKY
            }
            if (alarmId == id && startedAt > 0L) {
                return START_STICKY
            }
        }

        alarmId = id

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification("该起了", "输入密码才能关闭"), type)

        io.launch {
            val alarm = Store.loadAlarms(this@AlarmService).find { it.id == id }
            val custom = Store.loadSettings(this@AlarmService).ringtoneUri
            val pct = alarm?.startVolume ?: 30
            handler.post { beginPlayback(pct, custom) }
        }
        // 全屏意图不一定弹得出来（小米要「后台弹出界面」权限，其他机型要「全屏通知」）。
        // 先亮屏，再两次尝试拉起页面；已经在前面就不重复拉。
        wakeScreen()
        handler.postDelayed({ tryBringUpRingScreen() }, 900)
        handler.postDelayed({ tryBringUpRingScreen() }, 3500)
        return START_STICKY
    }

    private fun tryBringUpRingScreen() {
        if (startedAt <= 0L) return
        val am = getSystemService(ActivityManager::class.java)
        val visible = runCatching {
            am.appTasks.any {
                it.taskInfo.topActivity?.className?.contains("RingActivity") == true
            }
        }.getOrDefault(false)
        if (visible) {
            Health.markLaunch(this, true, "页面已在前台")
            return
        }

        val err = runCatching {
            startActivity(
                Intent(this, RingActivity::class.java).apply {
                    putExtra("alarm_id", alarmId)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
            )
        }.exceptionOrNull()

        // 启动成功也不代表页面真的显示了（系统可以静默吞掉），至少把「请求发出去了」记下来
        if (err == null) {
            Health.markLaunch(this, true, "已请求打开页面")
        } else {
            Health.markLaunch(this, false, "打开被拒：" + (err.message ?: "未知"))
        }
    }

    /**
     * 息屏时由服务负责点亮屏幕。
     * Activity 自己的 turnScreenOn 只有在它成功启动后才生效 —— 而起不来的情况恰恰需要先亮屏，
     * 否则用户看到的是一片黑，还以为是手机坏了。
     */
    private fun wakeScreen() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            if (pm.isInteractive) return
            wakeLock?.release()
            wakeLock = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "zaoba:alarm_screen"
            ).apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
        }
    }

    /**
     * 看门狗：响铃期间每 90 秒排一次自唤醒。
     * 用 setAlarmClock 而不是 setExactAndAllowWhileIdle —— 只有精确闹钟触发的广播
     * 才带「允许启动前台服务」的豁免，后者在 Android 12+ 会被直接拒掉。
     */
    private fun scheduleWatchdog() {
        runCatching {
            val am = getSystemService(AlarmManager::class.java)
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(
                    System.currentTimeMillis() + 90_000L,
                    ringPendingIntent()
                ),
                watchdogPendingIntent()
            )
        }
    }

    private fun watchdogPendingIntent(): PendingIntent {
        val i = Intent(this, AlarmReceiver::class.java).apply {
            action = "com.zaoba.alarm.FIRE"
            data = Uri.parse("zaoba://alarm/watchdog/$alarmId")
            putExtra("alarm_id", alarmId)
            putExtra(EXTRA_FORCE, true)
            putExtra(EXTRA_WATCHDOG, true)
        }
        return PendingIntent.getBroadcast(
            this, 9912, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelWatchdog() {
        runCatching {
            getSystemService(AlarmManager::class.java).cancel(watchdogPendingIntent())
        }
    }

    /**
     * 用户从最近任务划掉应用时，系统会连进程一起杀 —— 铃声当场就停了。
     * 拿 stopWithTask="false" 换来这个回调，立刻排一个 3 秒后的自唤醒。
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (startedAt > 0L && alarmId.isNotEmpty()) {
            runCatching {
                val am = getSystemService(AlarmManager::class.java)
                val i = Intent(this, AlarmReceiver::class.java).apply {
                    action = "com.zaoba.alarm.FIRE"
                    data = Uri.parse("zaoba://alarm/revive/$alarmId")
                    putExtra("alarm_id", alarmId)
                    putExtra(EXTRA_FORCE, true)
                    putExtra(EXTRA_WATCHDOG, true)
                }
                val pi = PendingIntent.getBroadcast(
                    this, 9911, i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                // 同样必须用 setAlarmClock，否则广播有、服务起不来
                am.setAlarmClock(
                    AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 2500L, pi),
                    pi
                )
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        strongVibrate(false)
        releasePlayer()
        runCatching { wakeLock?.release() }
        wakeLock = null
        runCatching { unregisterReceiver(userPresent) }
        super.onDestroy()
    }

    private fun beginPlayback(startVolumePct: Int, customUri: String) {
        if (startedAt > 0L) return
        startedAt = SystemClock.elapsedRealtime()
        lastBumpAt = startedAt
        currentVolume = startVolumePct.coerceIn(1, 100) / 100f

        Health.markRinging(this, true)
        scheduleWatchdog()

        val uri = resolveRingtone(customUri)

        if (uri != null) {
            runCatching {
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    setVolume(currentVolume, currentVolume)
                    start()
                }
            }.onFailure { player = null }
        }

        // 铃声失败也必须让用户感知到，退化为长振动
        vibrate(800)
        handler.post(tick)
    }

    /**
     * 选自定义铃声，文件被删或授权失效时静默降级到系统默认，
     * 绝不能因为铃声读不出来就不响。
     */
    private fun resolveRingtone(custom: String): Uri? {
        if (custom.isNotBlank()) {
            val u = runCatching { Uri.parse(custom) }.getOrNull()
            if (u != null && runCatching {
                    contentResolver.openAssetFileDescriptor(u, "r")?.use { true } ?: false
                }.getOrDefault(false)
            ) return u
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private val tick = object : Runnable {
        override fun run() {
            val elapsed = (SystemClock.elapsedRealtime() - startedAt) / 1000
            forceAlarmVolume()

            when (phase) {
                1 -> {
                    if (elapsed >= 180) {
                        enterPhase2()
                    } else {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastBumpAt >= 10_000) {
                            lastBumpAt = now
                            currentVolume = min(1f, currentVolume + 0.08f)
                            player?.setVolume(currentVolume, currentVolume)
                        }
                    }
                }
                2 -> {
                    if (elapsed >= 300) {
                        enterPhase3()
                    } else {
                        // 60 秒周期内：响 10 秒，其余时间静默振动
                        val now = SystemClock.elapsedRealtime()
                        val inCycle = now - cycleStart
                        if (inCycle >= 60_000) {
                            cycleStart = now
                            runCatching { player?.start() }
                        } else if (inCycle >= 10_000) {
                            runCatching { if (player?.isPlaying == true) player?.pause() }
                        }
                    }
                }
                3 -> {
                    // 阶段 3 的振动由 strongVibrate(true) 一直保持，这里不再补点状振动
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun enterPhase2() {
        phase = 2
        cycleStart = SystemClock.elapsedRealtime()
        runCatching { player?.pause() }
        strongVibrate(true)
        updateNotification("先别吵室友", "每 60 秒再响 10 秒，仍然需要密码")
    }

    private fun enterPhase3() {
        phase = 3
        runCatching { player?.pause() }
        scheduleBackup()
        strongVibrate(true)
        updateNotification("已排后备闹钟", "5 分钟后会再响一次")
    }

    /** 5 分钟兜底：确保还有下一次响铃 */
    private fun scheduleBackup() {
        val trigger = System.currentTimeMillis() + 5 * 60_000L
        val i = Intent(this, AlarmReceiver::class.java).apply {
            action = "com.zaoba.alarm.FIRE"
            data = Uri.parse("zaoba://alarm/backup/$alarmId")
            putExtra("alarm_id", alarmId)
            // 关键：告诉服务「这是后备触发，别走同 id 早退」
            putExtra(EXTRA_FORCE, true)
        }
        val pi = PendingIntent.getBroadcast(
            this, ("backup_$alarmId").hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            getSystemService(AlarmManager::class.java)
                .setAlarmClock(AlarmManager.AlarmClockInfo(trigger, null), pi)
        }
    }

    private fun cancelBackup() {
        val i = Intent(this, AlarmReceiver::class.java).apply {
            action = "com.zaoba.alarm.FIRE"
            data = Uri.parse("zaoba://alarm/backup/$alarmId")
            putExtra("alarm_id", alarmId)
        }
        val pi = PendingIntent.getBroadcast(
            this, ("backup_$alarmId").hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching { getSystemService(AlarmManager::class.java).cancel(pi) }
    }

    /** 把闹钟流音量按回去，防止用户半夜按音量减键蒙混过关 */
    private fun forceAlarmVolume() {
        runCatching {
            val am = getSystemService(AudioManager::class.java)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = (max * 0.8f).toInt().coerceAtLeast(1)
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < target) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
            }
        }
    }

    private var vibrator: Vibrator? = null

    /**
     * 阶段 2/3 的连续强振动。PRD 6.2 要求「停响，转强振动」——
     * 原来每 30 秒只振 500ms，那不叫强振动，叫提醒。
     */
    private fun strongVibrate(on: Boolean) {
        runCatching {
            if (!on) {
                vibrator?.cancel()
                return@runCatching
            }
            val v = vibrator ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }).also { vibrator = it }
            // 振 1.2 秒、停 0.8 秒，无限循环（repeat=0）
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 1200, 800), 0))
        }
    }

    private fun vibrate(ms: Long) {
        runCatching {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private fun releasePlayer() {
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        strongVibrate(false)
        releasePlayer()
        cancelBackup()

        val finished = alarmId
        if (finished.isNotEmpty()) {
            // 停服务前同步落盘，避免协程被回收导致下次排不上
            runBlocking {
                runCatching {
                    val list = Store.loadAlarms(this@AlarmService)
                    val a = list.find { it.id == finished }
                    if (a != null) {
                        if (a.days.isEmpty()) {
                            Store.saveAlarms(
                                this@AlarmService,
                                list.map { if (it.id == finished) it.copy(enabled = false) else it }
                            )
                        } else {
                            val s = Store.loadSettings(this@AlarmService)
                            AlarmScheduler.schedule(this@AlarmService, a, s.semesterStart)
                        }
                    }
                }
            }
        }

        // 排队的闹钟还在等着：立刻接着响，不退出服务
        if (pending.isNotEmpty()) {
            val next = pending.removeAt(0)
            alarmId = next
            startedAt = 0L
            phase = 1
            currentVolume = 0.3f
            lastBumpAt = 0L
            cycleStart = 0L
            updateNotification("该起了", "输入密码才能关闭")
            io.launch {
                val a = Store.loadAlarms(this@AlarmService).find { it.id == next }
                val custom = Store.loadSettings(this@AlarmService).ringtoneUri
                handler.post { beginPlayback(a?.startVolume ?: 30, custom) }
            }
            return
        }

        Health.markRinging(this, false)
        cancelWatchdog()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ringPendingIntent(): PendingIntent {
        // 必须带 CLEAR_TASK：系统把「新建任务」当作合法启动，而「把已有任务提到前台」会被后台启动限制拦掉。
        // v3.2.3 去掉这个 flag 后连亮屏都不弹了，就是证据。
        val full = Intent(this, RingActivity::class.java).apply {
            putExtra("alarm_id", alarmId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return PendingIntent.getActivity(
            this, 0, full,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(title: String, text: String): Notification {
        val pi = ringPendingIntent()
        // 全屏意图被系统拒掉时，用户唯一能进任务页的入口就是点这条通知，
        // 文案必须跟着变 —— 否则「输入密码才能关闭」会把人引向一个根本不出现的页面。
        val body = if (FullScreenCheck.blocked(this)) "$text · 点一下打开关闭页面" else text
        return Notification.Builder(this, App.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(title: String, text: String) {
        runCatching {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else 0
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(title, text), type)
        }
    }

    companion object {
        const val ACTION_STOP = "com.zaoba.alarm.STOP"
        const val NOTIF_ID = 1001

        /** 后备闹钟触发时带这个标记，跳过「同 id 早退」，强制重播一轮 */
        const val EXTRA_FORCE = "force_replay"

        /** 看门狗/自唤醒触发的，闹钟已经关掉的话不该再叫 */
        const val EXTRA_WATCHDOG = "watchdog"
    }
}
