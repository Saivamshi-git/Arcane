package dev.mp.arcane.util

import dev.mp.arcane.data.model.StudyGoal
import java.time.*

object GoalAnalytics {

    /**
     * Returns true if today is one of the goal's selected active days.
     */
    fun isTodayGoalActive(goal: StudyGoal): Boolean {
        val today = LocalDate.now().dayOfWeek
        return today in goal.selectedDays
    }

    /**
     * Returns total focus minutes logged today from FocusStats sessions.
     */
    fun getTodayFocusMinutes(): Int {
        val sessions = FocusStats.sessionsToday()
        return (sessions.sumOf { it.totalFocusTime } / 60_000).toInt()
    }

    /**
     * Returns true if today's focus minutes meet or exceed the goal target,
     * AND today is an active goal day.
     */
    fun isTodayGoalMet(goal: StudyGoal): Boolean {
        if (!isTodayGoalActive(goal)) return false
        return getTodayFocusMinutes() >= goal.requiredMinutesPerDay
    }

    /**
     * Calculates the current streak by walking backwards from today.
     * For each day that is in the goal's selectedDays, checks whether
     * the user logged enough focus time. Stops at the first missed day
     * or when passing before the goal's start date.
     *
     * If today is an active day and the goal is already met, today is counted.
     * If today is active but not yet met, we start checking from yesterday
     * (today could still be completed later).
     */
    fun calculateCurrentStreak(goal: StudyGoal): Int {
        val allSessions = FocusStats.sessions.value
        val zone = ZoneId.systemDefault()
        var streak = 0
        var date = LocalDate.now()

        // If today is an active day but the goal is NOT yet met, skip today
        // (user may still complete it) and start counting from yesterday.
        val todayDow = date.dayOfWeek
        if (todayDow in goal.selectedDays && !isTodayGoalMet(goal)) {
            date = date.minusDays(1)
        }

        while (true) {
            val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = date.atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()

            // Stop if we've gone before the goal's start date
            if (dayEnd < goal.startDate) break

            val dow = date.dayOfWeek
            if (dow in goal.selectedDays) {
                val totalMinutes = allSessions
                    .filter { it.startTimestamp in dayStart..dayEnd }
                    .sumOf { it.totalFocusTime } / 60_000

                if (totalMinutes >= goal.requiredMinutesPerDay) {
                    streak++
                } else {
                    break
                }
            }

            date = date.minusDays(1)
        }

        return streak
    }
}
