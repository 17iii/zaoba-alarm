package com.zaoba.alarm

import android.content.Context

/**
 * 排程健康状态。用 SharedPreferences 同步读写 ——
 * 广播接收器里没法等协程，DataStore 在这儿会拖死 onReceive。
 */
object Health {
    private const val FILE = "zaoba_health"
    const val OK = "ok"
    const val FAILED = "failed"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mark(ctx: Context, state: String, reason: String = "") {
        sp(ctx).edit()
            .putString("state", state)
            .putString("reason", reason.take(160))
            .putLong("at", System.currentTimeMillis())
            .apply()
    }

    fun state(ctx: Context): String = sp(ctx).getString("state", "").orEmpty()
    fun reason(ctx: Context): String = sp(ctx).getString("reason", "").orEmpty()
    fun at(ctx: Context): Long = sp(ctx).getLong("at", 0L)

    /** 响铃时「拉起页面」这一步的结果。启动成功 ≠ 页面真的显示了，只表示请求发出去了 */
    fun markLaunch(ctx: Context, ok: Boolean, reason: String) {
        sp(ctx).edit()
            .putBoolean("launch_ok", ok)
            .putString("launch_reason", reason.take(160))
            .putLong("launch_at", System.currentTimeMillis())
            .apply()
    }

    fun launchOk(ctx: Context): Boolean = sp(ctx).getBoolean("launch_ok", false)
    fun launchReason(ctx: Context): String =
        sp(ctx).getString("launch_reason", "").orEmpty()

    /**
     * 「当前是否正在响铃」要落盘，不能只放内存：
     * 进程被划掉后内存全丢，看门狗醒来时得靠这个标记判断还要不要继续叫。
     */
    fun markRinging(ctx: Context, ringing: Boolean) {
        sp(ctx).edit().putBoolean("ringing", ringing).apply()
    }

    fun isRinging(ctx: Context): Boolean = sp(ctx).getBoolean("ringing", false)
}
