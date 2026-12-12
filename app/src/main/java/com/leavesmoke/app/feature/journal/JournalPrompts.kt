package com.leavesmoke.app.feature.journal

/** A guided journaling prompt. [id] is stored on the entry (JournalEntry.promptId). */
data class JournalPrompt(val id: String, val title: String, val text: String)

/** Library of guided prompts. Pure Kotlin, no Android dependencies. */
object JournalPrompts {
    const val DAILY = "daily"
    const val CRAVING = "craving"
    const val SLIP = "slip"
    const val MILESTONE = "milestone"
    const val WHY = "why"
    const val PREPARE = "prepare"

    val daily = JournalPrompt(
        DAILY, "Evening check-in",
        "How did today go? Pick your mood and how strong the cravings were. Add a few words if you like: " +
            "one thing that was hard, and one thing you are proud of.",
    )
    val craving = JournalPrompt(
        CRAVING, "After a craving",
        "What was happening just before the urge? Where were you, who were you with, and how were you feeling? " +
            "What helped it pass, even a little?",
    )
    val slip = JournalPrompt(
        SLIP, "Learning from a slip",
        "A slip is information, not a verdict. What was going on around it? Looking back with kindness, " +
            "what might you try differently next time a moment like that comes up?",
    )
    val milestone = JournalPrompt(
        MILESTONE, "Milestone reached",
        "You reached a milestone. What has changed since you stopped? Notice your body, your mood, your money " +
            "and your time. What would you like to remember about this moment?",
    )
    val why = JournalPrompt(
        WHY, "Letter to future you",
        "Write a letter to yourself a few months from now. Why are you doing this? What do you hope life " +
            "looks like when smoking is behind you? What would you say to yourself on a hard day?",
    )
    private val prepare = JournalPrompt(
        PREPARE, "Getting ready",
        "Your quit day is coming. Which moments do you expect to be hardest, and what will you do instead " +
            "when they arrive?",
    )

    /** Day-based prompts, keyed by days since the quit date. */
    val dayPrompts: List<Pair<Int, JournalPrompt>> = listOf(
        0 to JournalPrompt("day_0", "Day one begins", "Today is the first day. How are you feeling right now, and what is one small thing that will help you get through today?"),
        1 to JournalPrompt("day_1", "Day 1", "You made it through your first full day. What surprised you? What was the hardest moment and how did you handle it?"),
        2 to JournalPrompt("day_2", "Day 2", "Cravings can feel strong around now. Which situations brought them on today, and what did you do while you waited for them to pass?"),
        3 to JournalPrompt("day_3", "Day 3", "Around day three nicotine is leaving your body. Many people feel irritable or restless. How is your body feeling today? Be gentle with yourself."),
        4 to JournalPrompt("day_4", "Day 4", "Which of your old smoking routines have you changed so far? What are you doing in those moments now?"),
        5 to JournalPrompt("day_5", "Day 5", "Who has noticed or supported you this week? Is there someone you would like to tell about your quit?"),
        6 to JournalPrompt("day_6", "Day 6", "Notice one thing that already feels a little better: taste, smell, breath, sleep, money or time. Describe it."),
        7 to JournalPrompt("week_1", "One week", "One week without smoking. Looking back over these seven days, what are you most proud of?"),
        10 to JournalPrompt("day_10", "Day 10", "What have you learned about your triggers so far? Which ones are getting easier?"),
        14 to JournalPrompt("week_2", "Two weeks", "Two weeks in. How has your daily routine changed? What new habit is starting to stick?"),
        21 to JournalPrompt("week_3", "Three weeks", "Three weeks. What do you do now when stress shows up? How does that compare to how you used to cope?"),
        30 to JournalPrompt("month_1", "One month", "One month smoke free. Write about the person you were a month ago. What would you tell them now?"),
        45 to JournalPrompt("day_45", "Day 45", "Some days the urge sneaks back when you least expect it. When did that last happen, and what got you through?"),
        60 to JournalPrompt("month_2", "Two months", "Two months. What are you doing with the money you are saving, or what would you like to do with it?"),
        90 to JournalPrompt("month_3", "Three months", "Three months is a big milestone. How do you see yourself now: as someone who is quitting, or someone who does not smoke?"),
        120 to JournalPrompt("day_120", "Four months", "Which situation used to feel impossible without a cigarette that now feels manageable?"),
        180 to JournalPrompt("month_6", "Six months", "Half a year. What has quitting given you that you did not expect?"),
        270 to JournalPrompt("month_9", "Nine months", "What advice would you give someone on their first day of quitting?"),
        365 to JournalPrompt("year_1", "One year", "One whole year. Write a thank you note to yourself for every hard moment you got through."),
    )

    /** Evergreen prompts used on days between the day-based ones, rotated by day number. */
    val evergreen: List<JournalPrompt> = listOf(
        JournalPrompt("ever_win", "Today's win", "What is one win from today, however small?"),
        JournalPrompt("ever_trigger", "Noticing triggers", "Was there a moment today when you thought about smoking? What was going on?"),
        JournalPrompt("ever_body", "Body check", "How does your body feel today? Breath, energy, sleep, taste. Anything you notice."),
        JournalPrompt("ever_support", "Support", "Who or what helped you today? How could you ask for a little more support tomorrow?"),
        JournalPrompt("ever_stress", "Stress", "What is weighing on you at the moment? What could you do for it that does not involve smoking?"),
        JournalPrompt("ever_future", "Looking ahead", "Is there a tricky situation coming up, like a party, a trip or a deadline? What is your plan for it?"),
        JournalPrompt("ever_gratitude", "Gratitude", "Name three things you are grateful for today."),
        JournalPrompt("ever_reason", "Your reason", "Think about why you decided to quit. Does that reason still feel the same, or has it grown?"),
    )

    private val fixed = listOf(daily, craving, slip, milestone, why, prepare)

    /** All prompts that can be looked up by id. */
    val all: List<JournalPrompt> = fixed + dayPrompts.map { it.second } + evergreen

    fun byId(id: String?): JournalPrompt? = if (id.isNullOrBlank()) null else all.firstOrNull { it.id == id }

    /**
     * The suggested prompt for a given number of whole days since the quit date.
     * Negative days (quit date still ahead) give a preparation prompt. Exact day-based milestones win,
     * other days rotate through the evergreen set so the suggestion changes daily.
     */
    fun promptForDay(daysSinceQuit: Long): JournalPrompt {
        if (daysSinceQuit < 0) return prepare
        dayPrompts.firstOrNull { it.first.toLong() == daysSinceQuit }?.let { return it.second }
        if (daysSinceQuit > 365 && daysSinceQuit % 365 == 0L) return dayPrompts.last().second
        return evergreen[(daysSinceQuit % evergreen.size).toInt()]
    }
}
