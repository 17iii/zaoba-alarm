package com.zaoba.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object AlarmScheduler {

    fun pendingIntent(ctx: Context, alarmId: String): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).apply {
            action = "com.zaoba.alarm.FIRE"
            data = Uri.parse("zaoba://alarm/$alarmId")
            putExtra("alarm_id", alarmId)
        }
        return PendingIntent.getBroadcast(
            ctx, alarmId.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
        return PendingIntent.getActivity(
            ctx, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun canScheduleExact(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
    }

    /** 计算下一次触发时刻（毫秒）。无匹配返回 null */
    fun nextTrigger(
        alarm: Alarm,
        semesterStart: String,
        now: LocalDateTime = LocalDateTime.now()
    ): Long? {
        if (alarm.days.isEmpty()) {
            var t = now.toLocalDate().atTime(alarm.hour, alarm.minute)
            if (!t.isAfter(now)) t = t.plusDays(1)
            return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        // 单双周最多需要等两周，给 14 天窗口
        for (i in 0..14) {
            val d: LocalDate = now.toLocalDate().plusDays(i.toLong())
            if (d.dayOfWeek.value !in alarm.days) continue
            val t = d.atTime(alarm.hour, alarm.minute)
            if (!t.isAfter(now)) continue
            if (alarm.parity != 0) {
                val w = WeekCalc.weekOf(semesterStart, d)
                // w <= 0 表示「周次没填」。这时既不知道单双周也无从判断，
                // 按「每周」处理 —— 宁可多响一次，也不能配好了却永远不响。
                if (w > 0 && !WeekCalc.parityMatches(w, alarm.parity)) continue
            }
            return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return null
    }

    fun schedule(ctx: Context, alarm: Alarm, semesterStart: String) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(ctx, alarm.id)
        if (!alarm.enabled) {
            am.cancel(pi)
            return
        }
        val trigger = nextTrigger(alarm, semesterStart)
        if (trigger == null) {
            // 以前这里直接 cancel 返回，Health 一个字都不记 —— 设置页于是继续显示
            // 上一条「排程成功」，而这次根本没排上。失败必须可观测。
            am.cancel(pi)
            Health.mark(ctx, Health.FAILED, "没有可排的日期，检查单双周和重复日")
            return
        }
        // 绝不静默降级到 set()：Doze 下会被推迟几十分钟，用户以为设了其实没设。
        // 失败就如实记下来，让设置页能看见，而不是偷偷换成不可靠的方式。
        val err = runCatching {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, showIntent(ctx)), pi)
        }.exceptionOrNull()

        if (err == null) {
            Health.mark(ctx, Health.OK)
        } else {
            Health.mark(ctx, Health.FAILED, err.message ?: "设置闹钟失败")
            // 仍然试一次 setExactAndAllowWhileIdle，比 set() 准（同样需要权限，也不行就算了）
            runCatching {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        }
    }

    fun cancel(ctx: Context, alarmId: String) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pendingIntent(ctx, alarmId))
    }

    suspend fun rescheduleAll(ctx: Context) {
        val alarms = Store.loadAlarms(ctx)
        val s = Store.loadSettings(ctx)
        alarms.forEach { cancel(ctx, it.id) }
        alarms.filter { it.enabled }.forEach { schedule(ctx, it, s.semesterStart) }
    }
}
