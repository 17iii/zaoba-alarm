package com.zaoba.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 周次算错一天 = 闹钟不响。这是全项目唯一必须有测试的地方。
 */
class WeekCalcTest {

    private val start = "2026-09-01" // 周二

    @Test
    fun `开学当天是第1周`() {
        assertEquals(1, WeekCalc.weekOf(start, LocalDate.of(2026, 9, 1)))
    }

    @Test
    fun `第7天仍在第1周`() {
        assertEquals(1, WeekCalc.weekOf(start, LocalDate.of(2026, 9, 7)))
    }

    @Test
    fun `第8天进入第2周`() {
        assertEquals(2, WeekCalc.weekOf(start, LocalDate.of(2026, 9, 8)))
    }

    @Test
    fun `开学前一天返回0`() {
        assertEquals(0, WeekCalc.weekOf(start, LocalDate.of(2026, 8, 31)))
    }

    @Test
    fun `未设置开学日期返回0`() {
        assertEquals(0, WeekCalc.weekOf("", LocalDate.of(2026, 9, 1)))
    }

    @Test
    fun `跨年也能算`() {
        assertEquals(18, WeekCalc.weekOf(start, LocalDate.of(2026, 12, 29)))
    }

    @Test
    fun `单双周匹配`() {
        assertTrue(WeekCalc.parityMatches(1, 1))
        assertFalse(WeekCalc.parityMatches(2, 1))
        assertTrue(WeekCalc.parityMatches(2, 2))
        assertFalse(WeekCalc.parityMatches(1, 2))
        assertTrue(WeekCalc.parityMatches(3, 0))
    }

    @Test
    fun `课程周次与单双周组合过滤`() {
        val c = Course(
            id = "1", name = "高数", day = 1, period = 1,
            weekFrom = 1, weekTo = 8, parity = 1
        )
        assertTrue(WeekCalc.isCourseActive(c, 1))
        assertFalse(WeekCalc.isCourseActive(c, 2))
        assertFalse(WeekCalc.isCourseActive(c, 9))
    }

    /**
     * v2.0 的回归测试：没设周次时若返回 false，
     * 关联课程会全部失效，响铃页会误报「今天没有关联课程」。
     */
    @Test
    fun `没设周次时每周课仍然有效`() {
        val weekly = Course(id = "1", name = "高数", day = 1, period = 1, parity = 0)
        val odd = Course(id = "2", name = "线代", day = 1, period = 2, parity = 1)
        assertTrue(WeekCalc.isCourseActive(weekly, 0))
        assertFalse(WeekCalc.isCourseActive(odd, 0))
    }

    @Test
    fun `当天课程按节次升序`() {
        val list = listOf(
            Course(id = "a", name = "线代", day = 3, period = 3),
            Course(id = "b", name = "高数", day = 3, period = 1),
            Course(id = "c", name = "英语", day = 3, period = 2)
        )
        val r = WeekCalc.coursesOn(list, LocalDate.of(2026, 9, 2), 1) // 9-2 是周三
        assertEquals(listOf("b", "c", "a"), r.map { it.id })
    }

    @Test
    fun `本周第几周反推之后能还原`() {
        val today = LocalDate.of(2026, 11, 26) // 周四
        val s = WeekCalc.startFromCurrentWeek(12, today)
        assertEquals(12, WeekCalc.weekOf(s, today))
        assertEquals(13, WeekCalc.weekOf(s, today.plusWeeks(1)))
    }

    @Test
    fun `时间解析拒绝非法输入`() {
        assertEquals(480, WeekCalc.minutesOf("08:00"))
        assertEquals(0, WeekCalc.minutesOf("00:00"))
        assertEquals(1439, WeekCalc.minutesOf("23:59"))
        assertEquals(480, WeekCalc.minutesOf("8:0"))
        assertEquals(Int.MAX_VALUE, WeekCalc.minutesOf("25:00"))
        assertEquals(Int.MAX_VALUE, WeekCalc.minutesOf("08:60"))
        assertEquals(Int.MAX_VALUE, WeekCalc.minutesOf(""))
    }

    @Test
    fun `节次时间表完整且递增`() {
        assertEquals(5, Periods.labels.size)
        assertEquals("早上第一大节", Periods.label(1))
        assertEquals("晚自习", Periods.label(5))
        val mins = Periods.defaults().map { WeekCalc.minutesOf(it.first) }
        assertEquals(mins.sorted(), mins)
        assertEquals("08:00", Periods.startTime(1, ""))
        assertEquals("08:00-09:50", Periods.rangeText(1, ""))
    }

    @Test
    fun `自定义节次时间生效，写坏了回退默认`() {
        val custom = "09:00-10:30,10:40-12:00,14:00-15:30,15:40-17:10,19:00-20:30"
        assertEquals("09:00", Periods.startTime(1, custom))
        assertEquals("19:00", Periods.startTime(5, custom))
        assertEquals(540, Periods.startMinutes(1, custom))
        // 段数不够 / 时间非法，都整体回退默认，不给半对半错的结果
        assertEquals("08:00", Periods.startTime(1, "09:00-10:30"))
        assertEquals("08:00", Periods.startTime(1, "乱写的,10:40-12:00,14:00-15:30,15:40-17:10,19:00-20:30"))
    }
}
