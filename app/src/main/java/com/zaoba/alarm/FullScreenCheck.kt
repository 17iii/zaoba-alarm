package com.zaoba.alarm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * 响铃时任务页到底能不能弹出来。
 *
 * 两个原因会让 setFullScreenIntent 被系统拒掉，通知上会标 `FSI_REQUESTED_BUT_DENIED`：
 * 1. Android 14+ 用户关掉了本应用的「全屏通知」；
 * 2. 勿扰策略里 visualEffects.fullScreenIntent = disallow。
 *
 * 被拒 ≠ 闹钟不响：声音照放，但用户看不到输密码的页面，而通知又不能划掉 ——
 * 对半睡的人等于「关不掉」。所以必须在响铃之前就把这件事说出来。
 */
object FullScreenCheck {

    fun allowed(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        } else true

    fun dndOn(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter !=
            NotificationManager.INTERRUPTION_FILTER_ALL

    /** 只要有一条成立，就别指望任务页会自己弹出来 */
    fun blocked(ctx: Context): Boolean = !allowed(ctx) || dndOn(ctx)

    /**
     * 按优先级尝试打开系统页。第一站是小米的权限编辑页 ——
     * 「后台弹出界面」是这类 ROM 上能不能拉起页面的真正开关，比全屏通知更关键。
     */
    fun openSettings(ctx: Context): Boolean {
        val list = ArrayList<Intent>()

        // 小米 / 红米：应用权限编辑页（含「后台弹出界面」）
        list.add(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
                putExtra("extra_pkgname", ctx.packageName)
            }
        )
        list.add(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.AppPermissionsEditorActivity"
                )
                putExtra("extra_pkgname", ctx.packageName)
            }
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            list.add(
                Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT")
                    .setData(Uri.parse("package:" + ctx.packageName))
            )
        }
        list.add(Intent("android.settings.ZEN_MODE_PRIORITY_SETTINGS"))
        list.add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:" + ctx.packageName))
        )
        list.add(Intent(Settings.ACTION_SETTINGS))

        for (i in list) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { ctx.startActivity(i) }.isSuccess) return true
        }
        return false
    }
}
