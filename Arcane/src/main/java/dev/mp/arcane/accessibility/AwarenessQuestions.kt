package dev.mp.arcane.accessibility

object AwarenessQuestions {
    private val questions = listOf(
        "What are you looking for right now?",
        "Did you plan to open this app?",
        "Are you bored or avoiding something?",
        "Will this help you long term?",
        "How will you feel after 10 minutes here?",
        "What emotion are you feeling right now?",
        "Are you tired or distracted?",
        "Is this productive or passive?",
        "Would you regret 30 minutes here?",
        "Is this adding value to your day?",
        "Are you seeking dopamine?",
        "Is this improving your focus muscle?",
        "Would stopping now feel powerful?"
    )

    fun getRandomQuestion(): String = questions.random()
}