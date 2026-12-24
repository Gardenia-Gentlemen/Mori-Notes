package com.mori.notebook.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 纯日期运算的单测（不依赖 Android 框架）。 */
class CountdownTimeTest {

    @Test
    void ymdAndMillisRoundTrip() {
        long t = CountdownTime.millisOf(2024, 2, 29);
        int[] a = CountdownTime.ymd(t);
        assertEquals(2024, a[0]);
        assertEquals(2, a[1]);
        assertEquals(29, a[2]);
    }

    @Test
    void dayDiffKeepsSign() {
        long a = CountdownTime.millisOf(2024, 1, 1);
        long b = CountdownTime.millisOf(2024, 1, 11);
        assertEquals(10, CountdownTime.dayDiff(a, b));
        assertEquals(-10, CountdownTime.dayDiff(b, a));
        assertEquals(0, CountdownTime.dayDiff(a, a));
    }

    @Test
    void dayNumberHandlesPreEpoch() {
        long a = CountdownTime.millisOf(1969, 12, 31);
        assertTrue(CountdownTime.dayNumber(a) < 0);
        assertEquals(1, CountdownTime.dayDiff(a, CountdownTime.millisOf(1970, 1, 1)));
    }

    @Test
    void daysInMonthHandlesLeapYear() {
        assertEquals(29, CountdownTime.daysInMonth(2024, 2));
        assertEquals(28, CountdownTime.daysInMonth(2023, 2));
        assertEquals(30, CountdownTime.daysInMonth(2024, 4));
        assertEquals(31, CountdownTime.daysInMonth(2024, 12));
    }

    @Test
    void addDaysCrossesMonth() {
        long t = CountdownTime.millisOf(2024, 1, 30);
        int[] a = CountdownTime.ymd(CountdownTime.addDays(t, 3));
        assertEquals(2, a[1]);
        assertEquals(2, a[2]);
        a = CountdownTime.ymd(CountdownTime.addDays(t, -30));
        assertEquals(2023, a[0]);
        assertEquals(12, a[1]);
        assertEquals(31, a[2]);
    }

    @Test
    void addMonthsClampsDay() {
        int[] a = CountdownTime.ymd(CountdownTime.addMonths(CountdownTime.millisOf(2024, 1, 31), 1));
        assertEquals(2, a[1]);
        assertEquals(29, a[2]);
        a = CountdownTime.ymd(CountdownTime.addMonths(CountdownTime.millisOf(2024, 3, 31), -1));
        assertEquals(2, a[1]);
        assertEquals(29, a[2]);
        a = CountdownTime.ymd(CountdownTime.addMonths(CountdownTime.millisOf(2024, 1, 15), -13));
        assertEquals(2022, a[0]);
        assertEquals(12, a[1]);
        assertEquals(15, a[2]);
    }

    @Test
    void addYearsClampsLeapDay() {
        int[] a = CountdownTime.ymd(CountdownTime.addYears(CountdownTime.millisOf(2024, 2, 29), 1));
        assertEquals(2025, a[0]);
        assertEquals(2, a[1]);
        assertEquals(28, a[2]);
    }

    @Test
    void customCountOnlyOnMultiples() {
        assertEquals(3, CountdownTime.customCount(30, 10));
        assertEquals(0, CountdownTime.customCount(31, 10));
        assertEquals(0, CountdownTime.customCount(0, 10));
        assertEquals(0, CountdownTime.customCount(30, 0));
        assertEquals(0, CountdownTime.customCount(-30, 10));
    }

    @Test
    void visualWidthCountsFullWidthAsOne() {
        assertEquals(1.0, CountdownTime.visualWidth("ab"), 1e-9);
        assertEquals(2.0, CountdownTime.visualWidth("\u4e2d\u6587"), 1e-9);
        assertEquals(0.0, CountdownTime.visualWidth(null), 1e-9);
        assertEquals(1.5, CountdownTime.visualWidth("a\u4e2d"), 1e-9);
    }

    @Test
    void prettyFoldsWhitespace() {
        assertEquals("a b", CountdownTime.pretty("  a\n\tb  "));
        assertEquals("", CountdownTime.pretty(null));
        assertEquals("\u4e2d\u6587", CountdownTime.pretty("\u4e2d\u6587"));
    }
}
