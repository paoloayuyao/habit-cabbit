package com.habitcabbit

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HabitStoreTest {
    private val today = LocalDate.of(2026, 8, 11)

    @Test fun streakCountsBackFromToday() {
        val done = setOf("2026-08-11", "2026-08-10", "2026-08-09")
        assertEquals(3, HabitStore.streak(done, today))
    }

    @Test fun streakAllowsTodayNotYetDone() {
        // today missing, but yesterday + before -> streak still alive at 2
        val done = setOf("2026-08-10", "2026-08-09")
        assertEquals(2, HabitStore.streak(done, today))
    }

    @Test fun streakBreaksOnGap() {
        val done = setOf("2026-08-11", "2026-08-09") // 08-10 missing
        assertEquals(1, HabitStore.streak(done, today))
    }

    @Test fun streakZeroWhenColdTwoDays() {
        assertEquals(0, HabitStore.streak(setOf("2026-08-01"), today))
    }

    @Test fun longestStreakFindsBestRun() {
        // runs: 01-03 (3), 10-11 (2) -> longest 3
        val done = setOf("2026-08-01", "2026-08-02", "2026-08-03", "2026-08-10", "2026-08-11")
        assertEquals(3, HabitStore.longestStreak(done))
        assertEquals(0, HabitStore.longestStreak(emptySet()))
    }

    @Test fun perfectStreakNeedsAllHabits() {
        val a = Habit("A", mutableSetOf("2026-08-10", "2026-08-11", "2026-08-12"))
        val b = Habit("B", mutableSetOf("2026-08-11", "2026-08-12")) // both done 11 & 12 only
        assertEquals(2, HabitStore.perfectStreak(listOf(a, b)))
        assertEquals(0, HabitStore.perfectStreak(emptyList()))
    }

    @Test fun jsonRoundTrips() {
        val habits = listOf(
            Habit("Water", mutableSetOf("2026-08-11", "2026-08-10")),
            Habit("Read", mutableSetOf())
        )
        val back = HabitStore.fromJson(HabitStore.toJson(habits))
        assertEquals(2, back.size)
        assertEquals("Water", back[0].name)
        assertEquals(setOf("2026-08-11", "2026-08-10"), back[0].done)
        assertEquals(emptySet<String>(), back[1].done)
    }
}
