package dev.mp.arcane.data

import android.content.Context
import dev.mp.arcane.data.model.StudyGoal
import kotlinx.serialization.json.Json
import java.io.File

object GoalStorage {

    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var file: File

    private var _goal: StudyGoal? = null

    fun init(context: Context) {
        file = File(context.filesDir, "study_goal.json")
        if (file.exists()) {
            runCatching {
                _goal = json.decodeFromString<StudyGoal>(file.readText())
            }
        }
    }

    fun saveGoal(goal: StudyGoal) {
        _goal = goal
        runCatching { file.writeText(json.encodeToString(goal)) }
    }

    fun getGoal(): StudyGoal? = _goal

    fun clearGoal() {
        _goal = null
        runCatching { if (file.exists()) file.delete() }
    }
}
