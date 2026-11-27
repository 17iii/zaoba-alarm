package com.zaoba.alarm

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 周次计算。全项目唯一必须写单元测试的地方 —— 算错一天 = 闹钟不响。
 */
/**
 * 节次。学生记的是「早上第一大节」，不是「08:00」。
 * 时间段可以在设置里改，改坏了自动回退默认，不会半对半错。
 */
object Periods {
    val labels = listOf("早上第一大节", "早上第二大节", "下午第一大节", "下午第二大节", "晚自习")
    val shorts = listOf("早一", "早二", "下一", "下二", "晚")

    const val DEFAULT = "08:00-09:50,10:10-11:50,14:30-16:20,16:30-18:10,19:00-20:40"

    fun defaults(): List<Pair<String, String>> = DEFAULT.split(",").map {
        val p = it.split("-")
        p[0] to p[1]
    }

    fun ranges(custom: String): List<Pair<String, String>> {
        if (custom.isBlank()) return defaults()
        val parsed = custom.split(",").mapNotNull { seg ->
            val p = seg.split("-")
            if (p.size == 2 &&
                WeekCalc.minutesOf(p[0].trim()) != Int.MAX_VALUE &&
                WeekCalc.minutesOf(p[1].trim()) != Int.MAX_VALUE
            ) p[0].trim() to p[1].trim() else null
        }
        return if (parsed.size == 5) parsed else defaults()
    }

    fun label(p: Int): String = labels.getOrElse(p - 1) { "第 ${p} 节" }

    fun short(p: Int): String = shorts.getOrElse(p - 1) { "?" }

    fun startTime(p: Int, custom: String = ""): String =
        ranges(custom).getOrElse(p - 1) { "08:00" to "09:50" }.first

    fun rangeText(p: Int, custom: String = ""): String =
        ranges(custom).getOrElse(p - 1) { "08:00" to "09:50" }.let { "${it.first}-${it.second}" }

    fun startMinutes(p: Int, custom: String = ""): Int =
        WeekCalc.minutesOf(startTime(p, custom))
}

object WeekCalc {

    private val FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s, FMT) }.getOrNull()

    fun formatDate(d: LocalDate): String = d.format(FMT)

    /** 返回 date 在学期里的周次（1 起）。未设开学日、或早于开学日，返回 0 */
    fun weekOf(semesterStart: String, date: LocalDate): Int {
        val start = parseDate(semesterStart) ?: return 0
        if (date.isBefore(start)) return 0
        val days = ChronoUnit.DAYS.between(start, date)
        return (days / 7).toInt() + 1
    }

    /** 单双周是否匹配。0=每周，1=单周，2=双周 */
    fun parityMatches(week: Int, parity: Int): Boolean = when (parity) {
        1 -> week % 2 == 1
        2 -> week % 2 == 0
        else -> true
    }

    fun isCourseActive(c: Course, week: Int): Boolean {
        // 还没设「本周第几周」时，周次和单双周都无从判断，按每周都有处理。
        // v2.0 在这里返回 false，导致关联课程全部失效 —— 不要再犯
        if (week <= 0) return c.parity == 0
        return week in c.weekFrom..c.weekTo && parityMatches(week, c.parity)
    }

    /** 某一天要显示的课程，按节次顺序排 */
    fun coursesOn(courses: List<Course>, date: LocalDate, week: Int): List<Course> =
        courses.filter { it.day == date.dayOfWeek.value && isCourseActive(it, week) }
            .sortedBy { it.period }

    /** "08:00" -> 分钟数，解析失败返回 Int.MAX_VALUE 以便排到最后 */
    fun minutesOf(hhmm: String): Int {
        val p = hhmm.split(":")
        if (p.size != 2) return Int.MAX_VALUE
        val h = p[0].toIntOrNull() ?: return Int.MAX_VALUE
        val m = p[1].toIntOrNull() ?: return Int.MAX_VALUE
        if (h !in 0..23 || m !in 0..59) return Int.MAX_VALUE
        return h * 60 + m
    }

    /**
     * 用户只知道「这周是第几周」，不知道也不关心开学日期。
     * 这里把「本周第 N 周」反推成学期第 1 周的周一，之后系统自己往下推。
     */
    fun startFromCurrentWeek(currentWeek: Int, today: LocalDate = LocalDate.now()): String {
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val start = monday.minusWeeks((currentWeek - 1).coerceAtLeast(0).toLong())
        return start.format(FMT)
    }

    fun currentWeek(semesterStart: String, today: LocalDate = LocalDate.now()): Int =
        weekOf(semesterStart, today)
}
