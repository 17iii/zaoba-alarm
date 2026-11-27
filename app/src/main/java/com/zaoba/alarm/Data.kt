package com.zaoba.alarm

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.ds by preferencesDataStore(name = "zaoba")

@Serializable
data class Alarm(
    val id: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    /** 1=周一 … 7=周日；空集合表示只响一次 */
    val days: List<Int> = listOf(1, 2, 3, 4, 5),
    /** 0=每周 1=单周 2=双周 */
    val parity: Int = 0,
    val passwordLength: Int = 8,
    /** 起始音量百分比 0-100 */
    val startVolume: Int = 30,
    val label: String = "",
    /**
     * 关联的课程 id。可关联多门（比如周一早一的数据结构、周三早一的马原），
     * 响铃时按周几筛出今天那门显示。
     */
    val courseIds: List<String> = emptyList(),
    /**
     * true = 有课：只能输密码关闭。
     * false = 没课：给「我要起床 / 继续睡」两个出口。
     * 和 courseIds 独立，没录课表的人也要能选。
     */
    val strictMode: Boolean = true,
    /**
     * 关闭任务，按顺序执行。digits = 抄 8 位数字，math = 算一道两位数乘法。
     * 可只选一个，也可两个都选（先抄数字再算数学）。
     * 空列表按 digits 处理，兼容旧数据。
     */
    val tasks: List<String> = listOf(TASK_DIGITS)
) {
    companion object {
        const val TASK_DIGITS = "digits"
        const val TASK_MATH = "math"
    }
}

@Serializable
data class Course(
    val id: String,
    val name: String,
    val room: String = "",
    /** 1=周一 … 7=周日 */
    val day: Int,
    /** 1=早上第一大节 2=早上第二大节 3=下午第一大节 4=下午第二大节 5=晚自习 */
    val period: Int = 1,
    val weekFrom: Int = 1,
    val weekTo: Int = 16,
    /** 0=每周 1=单周 2=双周 */
    val parity: Int = 0
)

@Serializable
data class AppSettings(
    /** "2026-09-01"，空表示未设置 */
    val semesterStart: String = "",
    /**
     * 五个节次的时间段，逗号分隔 "08:00-09:50,10:10-11:50,..."。
     * 空 = 用默认值。
     */
    val periodRanges: String = "",
    /**
     * 自定义闹钟铃声的 content URI（通过系统文件选择器取得并持久化授权）。
     * 空 = 系统默认闹钟铃声。
     */
    val ringtoneUri: String = "",
    /** 0 = 跟随系统，1 = 日间，2 = 夜间 */
    val themeMode: Int = 0,
    /** 0 = 雾蓝，1 = 石墨，2 = 暖沙 */
    val themeScheme: Int = 0
)

object Store {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val K_ALARMS = stringPreferencesKey("alarms")
    private val K_COURSES = stringPreferencesKey("courses")
    private val K_SETTINGS = stringPreferencesKey("settings")

    suspend fun loadAlarms(ctx: Context): List<Alarm> {
        val raw = ctx.ds.data.first()[K_ALARMS] ?: return emptyList()
        return runCatching { json.decodeFromString<List<Alarm>>(raw) }.getOrElse { emptyList() }
    }

    suspend fun saveAlarms(ctx: Context, list: List<Alarm>) {
        ctx.ds.edit { it[K_ALARMS] = json.encodeToString(ListSerializer(Alarm.serializer()), list) }
    }

    suspend fun loadCourses(ctx: Context): List<Course> {
        val raw = ctx.ds.data.first()[K_COURSES] ?: return emptyList()
        return runCatching { json.decodeFromString<List<Course>>(raw) }.getOrElse { emptyList() }
    }

    suspend fun saveCourses(ctx: Context, list: List<Course>) {
        ctx.ds.edit { it[K_COURSES] = json.encodeToString(ListSerializer(Course.serializer()), list) }
    }

    suspend fun loadSettings(ctx: Context): AppSettings {
        val raw = ctx.ds.data.first()[K_SETTINGS] ?: return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(raw) }.getOrElse { AppSettings() }
    }

    suspend fun saveSettings(ctx: Context, s: AppSettings) {
        ctx.ds.edit { it[K_SETTINGS] = json.encodeToString(AppSettings.serializer(), s) }
    }
}
