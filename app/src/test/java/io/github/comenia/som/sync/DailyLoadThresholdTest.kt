package io.github.comenia.som.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyLoadThresholdTest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, seoul).toInstant().toEpochMilli()

    @Test
    fun afterSevenUsesToday() {
        assertEquals(at(15, 7), dailyLoadThreshold(at(15, 9, 30), seoul))
        assertEquals(at(15, 7), dailyLoadThreshold(at(15, 7), seoul))
    }

    @Test
    fun beforeSevenUsesYesterday() {
        assertEquals(at(14, 7), dailyLoadThreshold(at(15, 6, 59), seoul))
        assertEquals(at(14, 7), dailyLoadThreshold(at(15, 0, 5), seoul))
    }
}
