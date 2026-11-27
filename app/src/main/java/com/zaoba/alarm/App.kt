package com.zaoba.alarm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val ch = NotificationChannel(CHANNEL_ALARM, "闹钟", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "闹钟响铃通知"
            // 原来这里调了 setBypassDnd(true)。没有 ACCESS_NOTIFICATION_POLICY 时它是空转，
            // 系统里记的仍然是 mBypassDnd=false —— 留着只会让人以为已经绕过勿扰。
            // 改成由 FullScreenCheck 检测并引导用户去设置，不再假装。
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    companion object {
        const val CHANNEL_ALARM = "alarm"
    }
}
