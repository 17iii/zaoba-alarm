package com.zaoba.alarm

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("alarm_id") ?: return

        // 看门狗醒来时，闹钟可能已经被正常关掉了 —— 读落盘标记，别白叫一次
        if (intent.getBooleanExtra(AlarmService.EXTRA_WATCHDOG, false) &&
            !Health.isRinging(context)
        ) return

        val svc = Intent(context, AlarmService::class.java).apply {
            putExtra("alarm_id", id)
            putExtra(AlarmService.EXTRA_FORCE, intent.getBooleanExtra(AlarmService.EXTRA_FORCE, false))
        }

        val err = runCatching {
            ContextCompat.startForegroundService(context, svc)
        }.exceptionOrNull()

        if (err != null) {
            // 起不来就说出来。静默吞掉只会让用户以为闹钟坏了，却不知道为什么。
            Health.mark(context, Health.FAILED, "响铃服务启动失败：" + (err.message ?: ""))
            notifyFailure(context, err.message ?: "")
        }
    }

    private fun notifyFailure(ctx: Context, msg: String) {
        val n = Notification.Builder(ctx, App.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("闹钟没能响起来")
            .setContentText("系统拦住了后台启动，去设置里把省电策略改成「无限制」")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "系统拦住了闹钟的后台启动。\n\n" +
                        "去「设置 → 应用设置 → 应用管理 → 早八闹钟」：\n" +
                        "1. 省电策略改成「无限制」\n" +
                        "2. 打开「自启动」\n" +
                        "3. 最近任务里给这个应用加锁\n\n" +
                        "技术原因：$msg"
                )
            )
            .setAutoCancel(true)
            .build()
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(9001, n)
        }
    }
}
