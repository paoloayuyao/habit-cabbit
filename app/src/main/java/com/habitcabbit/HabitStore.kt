package com.habitcabbit

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** A habit and the set of ISO dates ("2026-08-11") it was completed on. */
data class Habit(
    val name: String,
    val done: MutableSet<String> = mutableSetOf(),
    var archived: Boolean = false,
    val reminders: MutableList<String> = mutableListOf(),   // daily times "HH:mm", max 3
)

/** Pure, JVM-testable persistence + streak logic. No Android imports. */
object HabitStore {

    fun toJson(habits: List<Habit>): String {
        val arr = JSONArray()
        for (h in habits) {
            arr.put(
                JSONObject().put("name", h.name)
                    .put("done", JSONArray(h.done.sorted()))
                    .put("archived", h.archived)
                    .put("reminders", JSONArray(h.reminders))
            )
        }
        return JSONObject().put("habits", arr).toString()
    }

    fun fromJson(s: String): MutableList<Habit> {
        val list = mutableListOf<Habit>()
        if (s.isBlank()) return list
        val arr = JSONObject(s).optJSONArray("habits") ?: return list
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val done = mutableSetOf<String>()
            val d = o.optJSONArray("done") ?: JSONArray()
            for (j in 0 until d.length()) done.add(d.getString(j))
            val reminders = mutableListOf<String>()
            val ra = o.optJSONArray("reminders")
            if (ra != null) {
                for (k in 0 until ra.length()) reminders.add(ra.getString(k))
            } else if (!o.isNull("reminder")) {   // migrate old single-reminder field
                o.optString("reminder", "").ifEmpty { null }?.let { reminders.add(it) }
            }
            list.add(Habit(o.getString("name"), done, o.optBoolean("archived", false), reminders))
        }
        return list
    }

    fun load(file: File): MutableList<Habit> =
        if (file.exists()) fromJson(file.readText()) else mutableListOf()

    fun save(file: File, habits: List<Habit>) = file.writeText(toJson(habits))

    /** Consecutive completed days ending today, or ending yesterday if today isn't done yet. */
    fun streak(done: Set<String>, today: LocalDate): Int {
        var day = today
        if (day.toString() !in done) {
            day = today.minusDays(1)
            if (day.toString() !in done) return 0
        }
        var count = 0
        while (day.toString() in done) { count++; day = day.minusDays(1) }
        return count
    }

    /** Longest run of consecutive completed days anywhere in history. */
    fun longestStreak(done: Set<String>): Int {
        val days = done.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
        var best = 0; var cur = 0; var prev: LocalDate? = null
        for (d in days) {
            cur = if (prev != null && prev.plusDays(1) == d) cur + 1 else 1
            if (cur > best) best = cur
            prev = d
        }
        return best
    }

    /** Longest run of consecutive days on which *every* habit was completed. */
    fun perfectStreak(habits: List<Habit>): Int {
        if (habits.isEmpty()) return 0
        val common = habits.map { it.done.toSet() }.reduce { a, b -> a intersect b }
        return longestStreak(common)
    }
}
