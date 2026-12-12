package com.leavesmoke.app.coach.rules

import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.agent.CoachToolbox
import com.leavesmoke.app.coach.agent.CravingPatterns
import com.leavesmoke.app.coach.agent.StatsInfo
import com.leavesmoke.app.coach.agent.humanDuration
import com.leavesmoke.app.coach.engine.CoachEngine
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.engine.EngineStatus
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.domain.formatCurrency

data class RulesReply(val text: String, val actions: List<CoachAction>, val intent: CoachIntent)

/**
 * Deterministic offline coach. Detects the user's intent and answers with warm templates filled
 * with real numbers from the same tools the LLM agent uses. Always available.
 */
class RulesEngine(private val tools: CoachToolbox) : CoachEngine {
    override val kind = EngineKind.RULES

    override suspend fun status() = EngineStatus(true, "Always available. Fast, private and needs no download.")

    override suspend fun generate(system: String, prompt: String): String {
        val last = prompt.lines().lastOrNull { it.startsWith("User:") }?.removePrefix("User:")?.trim() ?: prompt
        return reply(last).text
    }

    /** Reply for a message the safety scanner marked as distress (not crisis). */
    suspend fun distressReply(seed: Int = 0): RulesReply {
        val st = tools.stats()
        val text = listOf(
            "That sounds really hard, and I'm glad you said it out loud. You don't have to carry this alone: talking " +
                "to someone you trust, or a helpline, can make a real difference. If a craving is part of it, a " +
                "short calming exercise might help right now.",
            "I hear you, and what you're feeling matters. Please consider reaching out to someone you trust or a " +
                "support line today. ${if (st.started) "You've already shown real strength by staying smoke-free for ${st.streakText}." else "You're not alone in this."}",
        ).pick(seed)
        return RulesReply(text, listOf(CoachAction.RESOURCES, CoachAction.SOS), CoachIntent.STRESS)
    }

    suspend fun reply(userText: String, seed: Int = 0): RulesReply {
        val detected = IntentDetector.detect(userText)
        val st = tools.stats()
        return when (detected.primary) {
            CoachIntent.CRAVING_NOW -> cravingNow(userText, detected, st, seed)
            CoachIntent.CRAVING_BEATEN -> cravingBeaten(userText, st, seed)
            CoachIntent.SLIPPED -> slipped(st, seed)
            CoachIntent.STATS -> stats(st, seed)
            CoachIntent.MONEY -> money(st, seed)
            CoachIntent.HEALTH -> health(st, seed)
            CoachIntent.MOTIVATION -> motivation(st, seed)
            CoachIntent.STRESS -> stress(seed)
            CoachIntent.SLEEP -> simple(CoachIntent.SLEEP, SLEEP.pick(seed))
            CoachIntent.BOREDOM -> RulesReply(BOREDOM.pick(seed), listOf(CoachAction.SOS), CoachIntent.BOREDOM)
            CoachIntent.ALCOHOL -> trigger(CoachIntent.ALCOHOL, "alcohol", ALCOHOL.pick(seed))
            CoachIntent.COFFEE -> trigger(CoachIntent.COFFEE, "coffee", COFFEE.pick(seed))
            CoachIntent.WEIGHT -> simple(CoachIntent.WEIGHT, WEIGHT.pick(seed))
            CoachIntent.WITHDRAWAL -> withdrawal(st, seed)
            CoachIntent.MEDICAL -> medical(userText)
            CoachIntent.CHECKIN -> checkin(userText)
            CoachIntent.PATTERNS -> patterns()
            CoachIntent.JOURNAL -> journal(userText)
            CoachIntent.GREETING -> greeting(st, seed)
            CoachIntent.THANKS -> simple(CoachIntent.THANKS, THANKS.pick(seed))
            CoachIntent.UNKNOWN -> unknown(st, seed)
        }
    }

    // ---- Intent handlers ----

    private suspend fun cravingNow(text: String, d: DetectedIntent, st: StatsInfo, seed: Int): RulesReply {
        val p = tools.cravingPatterns()
        val reason = tools.reason()
        val anchor = when {
            p.resisted > 0 -> "You've already beaten ${p.resisted} ${if (p.resisted == 1) "craving" else "cravings"} in the last two weeks, so you know you can do this."
            st.started -> "You've been smoke-free for ${st.streakText}. Don't let one wave undo that."
            else -> "Every craving you ride out makes the next one weaker."
        }
        val why = reason?.let { "Remember why you started: \"$it\"." } ?: anchor
        val opener = listOf(
            "Let's get through this one together. Cravings usually peak and fade within 3 to 5 minutes, so you only need to outlast the next few.",
            "That urge is real, and it will pass. Slow breathing, cold water or a quick walk can carry you through the peak.",
            "You've got this. A craving is a wave: it rises, peaks and falls on its own, even if you do nothing but wait.",
        ).pick(seed)
        val tip = when {
            d.has(CoachIntent.COFFEE) -> " Coffee is a strong cue, so try holding the cup in your other hand or stepping to a different spot."
            d.has(CoachIntent.ALCOHOL) -> " Drinking makes it harder, so stay near non-smokers and keep your hands busy with your glass."
            d.has(CoachIntent.STRESS) -> " Stress makes the pull stronger, so breathe out slowly, longer than you breathe in."
            d.has(CoachIntent.BOREDOM) -> " Give your hands and mind a job for five minutes: a game, a walk or a message to a friend."
            else -> ""
        }
        val second = if (seed % 2 == 0) anchor else why
        return RulesReply(
            "$opener$tip $second Tap below for a guided exercise.",
            listOf(CoachAction.SOS, CoachAction.JOURNAL),
            CoachIntent.CRAVING_NOW,
        )
    }

    private suspend fun cravingBeaten(text: String, st: StatsInfo, seed: Int): RulesReply {
        val shouldLog = IntentDetector.mentionsBeatingCraving(text)
        if (!shouldLog) {
            val line = if (st.started) "That's ${st.streakText} smoke-free now." else "Every smoke-free day counts."
            return RulesReply(
                listOf(
                    "That's brilliant, well done! $line Keep celebrating these wins, they really add up.",
                    "Yes! I'm proud of you. $line What helped the most today?",
                ).pick(seed),
                emptyList(), CoachIntent.CRAVING_BEATEN,
            )
        }
        val trigger = CoachToolbox.triggerMentioned(text) ?: "other"
        tools.logResistedCraving(IntentDetector.parseIntensity(text), trigger)
        val p = tools.cravingPatterns()
        val triggerText = if (trigger != "other") " (${Triggers.byId(trigger).label.lowercase()})" else ""
        val count = if (p.resisted > 1) " That's ${p.resisted} cravings beaten in the last two weeks." else ""
        return RulesReply(
            listOf(
                "Amazing, you rode that one out! I've logged it as a craving you resisted$triggerText.$count Each one teaches your brain it doesn't need a cigarette.",
                "Well done, that took real strength. I've saved it to your log$triggerText.$count Cravings get weaker and less frequent every time you do this.",
            ).pick(seed),
            listOf(CoachAction.JOURNAL), CoachIntent.CRAVING_BEATEN,
        )
    }

    private fun slipped(st: StatsInfo, seed: Int): RulesReply {
        val progress = when {
            st.started && st.cigarettesAvoided > 0 ->
                "You've still avoided ${st.cigarettesAvoided} cigarettes and saved ${st.money}, and that progress doesn't disappear."
            else -> "One cigarette doesn't erase the effort you've put in."
        }
        val text = listOf(
            "Thank you for telling me. A slip is a moment, not a reset. $progress What was happening just before? Noticing that helps you plan for next time.",
            "It's okay, slips are a normal part of quitting for lots of people. $progress Let's treat this as information: what triggered it, and what could you do differently next time?",
            "I'm glad you're still here and still trying, that matters most. $progress Logging the slip and writing a few lines about it can turn it into a lesson.",
        ).pick(seed)
        return RulesReply(text, listOf(CoachAction.LOG_SLIP, CoachAction.JOURNAL), CoachIntent.SLIPPED)
    }

    private suspend fun stats(st: StatsInfo, seed: Int): RulesReply {
        if (!st.hasQuitDate) return noQuitDate(CoachIntent.STATS)
        if (!st.started) return notStarted(st, CoachIntent.STATS)
        val m = tools.nextMilestone()
        val next = m.next?.let { " Next health milestone: ${it.title.lowercase()} in ${CoachToolbox.humanMinutes(m.minutesUntilNext)}." } ?: ""
        val total = if (st.slipsSinceQuit > 0 && st.stats.elapsedMillis - st.stats.currentStreakMillis > 60 * 60_000) {
            " Your quit journey started ${st.totalText} ago, and every day of it counts."
        } else ""
        val text = listOf(
            "You're doing really well. You've been smoke-free for ${st.streakText}, skipped ${st.cigarettesAvoided} cigarettes and kept ${st.money} in your pocket.$total$next",
            "Here's your progress: ${st.streakText} smoke-free, ${st.cigarettesAvoided} cigarettes not smoked and ${st.money} saved.$total$next Be proud of that.",
        ).pick(seed)
        return RulesReply(text, emptyList(), CoachIntent.STATS)
    }

    private suspend fun money(st: StatsInfo, seed: Int): RulesReply {
        val prefs = tools.prefs()
        val perCig = if (prefs.packSize > 0) prefs.packPrice / prefs.packSize else 0.0
        val perMonth = formatCurrency(perCig * prefs.cigsPerDay * 30, prefs.currencyCode)
        val perYear = formatCurrency(perCig * prefs.cigsPerDay * 365, prefs.currencyCode)
        val pace = if (perCig > 0) " At your old pace, staying quit keeps about $perMonth a month, or $perYear a year, with you." else ""
        if (!st.started) {
            return RulesReply(
                "Once your quit date starts, I'll count every bit you save.$pace That's worth planning a reward for.",
                emptyList(), CoachIntent.MONEY,
            )
        }
        val text = listOf(
            "You've saved ${st.money} so far by not buying cigarettes.$pace Maybe set some aside for something you'd really enjoy?",
            "${st.money} saved and counting!$pace Picking a reward to save toward can make the next craving easier to say no to.",
        ).pick(seed)
        return RulesReply(text, emptyList(), CoachIntent.MONEY)
    }

    private suspend fun health(st: StatsInfo, seed: Int): RulesReply {
        if (!st.hasQuitDate) return noQuitDate(CoachIntent.HEALTH)
        val m = tools.nextMilestone()
        val last = m.lastReached?.let { "You've already passed the ${it.title.lowercase()} mark: ${lowerFirst(it.description)}" }
        val next = m.next?.let { "Next, in about ${CoachToolbox.humanMinutes(m.minutesUntilNext)}: ${lowerFirst(it.description)}" }
        val intro = listOf("Your body is already healing.", "Good things are happening inside you.").pick(seed)
        val text = listOfNotNull(intro, last, next, "These are averages, not medical advice.").joinToString(" ")
        return RulesReply(text, listOf(CoachAction.MILESTONES), CoachIntent.HEALTH)
    }

    private suspend fun motivation(st: StatsInfo, seed: Int): RulesReply {
        val reason = tools.reason()
        val progress = if (st.started) "Look how far you've come: ${st.streakText} smoke-free and ${st.money} saved." else "Starting is the bravest part."
        val text = if (reason != null) {
            listOf(
                "You told me why you're doing this: \"$reason\". That reason is still true today. $progress Hard days are part of quitting, not a sign it isn't working.",
                "When it feels hard, come back to your why: \"$reason\". $progress You don't have to be perfect, just keep choosing not to smoke, one craving at a time.",
            ).pick(seed)
        } else {
            "$progress Hard days are part of quitting, not a sign it isn't working. It can really help to write down why you're quitting. You can add your reason in Settings and I'll remind you of it when you need it."
        }
        return RulesReply(text, emptyList(), CoachIntent.MOTIVATION)
    }

    private suspend fun stress(seed: Int): RulesReply {
        val p = tools.cravingPatterns()
        val extra = if (p.topTriggers.firstOrNull()?.id == "stress") {
            " Stress has been your most common trigger lately, so having a go-to stress reset ready can really help."
        } else ""
        val text = listOf(
            "Stress makes a cigarette feel like relief, but nicotine actually adds tension as it wears off. Try 4-7-8 breathing: in for 4, hold for 7, out for 8, a few rounds.$extra",
            "That sounds like a lot. Step away for two minutes if you can, unclench your shoulders and breathe out slowly. A short walk or a glass of cold water can take the edge off too.$extra",
        ).pick(seed)
        return RulesReply(text, listOf(CoachAction.SOS), CoachIntent.STRESS)
    }

    private suspend fun trigger(intent: CoachIntent, triggerId: String, base: String): RulesReply {
        val p = tools.cravingPatterns()
        val c = p.topTriggers.firstOrNull { it.id == triggerId }?.count ?: 0
        val extra = if (c > 0) " You logged $c ${if (c == 1) "craving" else "cravings"} linked to ${Triggers.byId(triggerId).label.lowercase()} in the last two weeks, so a plan here will pay off." else ""
        return RulesReply(base + extra, emptyList(), intent)
    }

    private fun withdrawal(st: StatsInfo, seed: Int): RulesReply {
        val day = if (st.started && st.stats.days in 0..4) " You're on day ${st.stats.days + 1}, which is often the hardest stretch." else ""
        val text = listOf(
            "What you're feeling sounds like withdrawal, and it's a sign your body is adjusting.$day Irritability, headaches, restlessness and trouble focusing usually peak in the first week and ease over 2 to 4 weeks. Water, light exercise and good sleep help. If anything feels severe or worrying, please check with a doctor.",
            "Withdrawal is tough, but it's temporary.$day Most symptoms fade over a few weeks as your brain gets used to life without nicotine. Be gentle with yourself, eat regularly and move a little each day. A doctor or pharmacist can help if it feels like too much.",
        ).pick(seed)
        return simple(CoachIntent.WITHDRAWAL, text)
    }

    private fun medical(text: String): RulesReply {
        val nrt = Regex("\\b(patch|patches|gum|lozenge|nrt|inhaler|spray)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val reply = "That's a great question for a doctor or pharmacist, since they can look at your health and any " +
            "medicines you take. I can't give medical or dosing advice, but your local quitline can also offer free, " +
            "practical support." + if (nrt) " You can keep track of your nicotine replacement in the NRT tracker." else ""
        val actions = buildList { add(CoachAction.RESOURCES); if (nrt) add(CoachAction.NRT) }
        return RulesReply(reply, actions, CoachIntent.MEDICAL)
    }

    private suspend fun checkin(text: String): RulesReply {
        val r = tools.scheduleCheckin(IntentDetector.parseMinutes(text))
        val reply = if (r.notificationsEnabled) {
            "Okay, I'll check in with you in ${CoachToolbox.humanMinutes(r.minutes)}. Until then, take it one moment at a time, you're doing great."
        } else {
            "I've set a check-in for ${CoachToolbox.humanMinutes(r.minutes)} from now, but notifications are turned off for this app, so it can't reach you. You can allow them in your phone's settings."
        }
        return RulesReply(reply, emptyList(), CoachIntent.CHECKIN)
    }

    private suspend fun patterns(): RulesReply {
        val p = tools.cravingPatterns()
        return RulesReply(describePatterns(p), listOf(CoachAction.SOS).takeIf { p.total == 0 } ?: emptyList(), CoachIntent.PATTERNS)
    }

    private suspend fun journal(text: String): RulesReply {
        if (CoachToolbox.ftsTerms(text.replace(JOURNAL_WORDS, " ")).isEmpty()) {
            return RulesReply(
                "I can search your journal for you. Tell me what to look for, for example \"what did I write about work?\"",
                emptyList(), CoachIntent.JOURNAL,
            )
        }
        val found = tools.searchJournal(text.replace(JOURNAL_WORDS, " "))
        if (found.isEmpty()) {
            return RulesReply(
                "I couldn't find anything about that in your journal yet. Writing a few lines after a tough moment makes patterns much easier to spot.",
                listOf(CoachAction.JOURNAL), CoachIntent.JOURNAL,
            )
        }
        val lines = found.joinToString("\n") { "• ${it.date}: \"${it.snippet}\"" }
        return RulesReply("Here's what I found in your journal:\n$lines", emptyList(), CoachIntent.JOURNAL)
    }

    private suspend fun greeting(st: StatsInfo, seed: Int): RulesReply {
        val name = tools.prefs().name.trim().split(" ").firstOrNull()?.takeIf { it.isNotBlank() }
        val hi = if (name != null) "Hi $name!" else "Hi there!"
        val progress = if (st.started) " You're ${st.streakText} smoke-free." else ""
        val text = listOf(
            "$hi$progress How are you feeling right now?",
            "$hi Good to see you.$progress Is there a craving, a question or a win you want to talk about?",
        ).pick(seed)
        return simple(CoachIntent.GREETING, text)
    }

    private fun unknown(st: StatsInfo, seed: Int): RulesReply {
        val progress = if (st.started) " And just so you know: you're ${st.streakText} smoke-free." else ""
        val text = listOf(
            "I'm not sure I understood, but I'm here. I can help you through a craving right now, show your progress, talk through a slip, or share tips for stress, sleep, coffee or drinking.$progress",
            "Tell me a bit more? I'm best at helping with cravings, slips, triggers like stress or coffee, and showing how far you've come.$progress",
        ).pick(seed)
        return simple(CoachIntent.UNKNOWN, text)
    }

    private fun noQuitDate(intent: CoachIntent) = RulesReply(
        "Once you set your quit date in Settings, I can show your streak, money saved and health milestones. Even planning a date is a real step.",
        emptyList(), intent,
    )

    private fun notStarted(st: StatsInfo, intent: CoachIntent) = RulesReply(
        "Your quit date is in ${humanDuration(st.millisUntilStart)}. Use this time to plan for your biggest triggers, and I'll start counting your progress from day one.",
        emptyList(), intent,
    )

    private fun simple(intent: CoachIntent, text: String) = RulesReply(text, emptyList(), intent)

    companion object {
        private val JOURNAL_WORDS = Regex("\\b(journal|what did i write|my notes|i wrote|wrote about|my entries)\\b", RegexOption.IGNORE_CASE)

        fun <T> List<T>.pick(seed: Int): T = this[Math.floorMod(seed, size)]

        private fun lowerFirst(s: String) = s.replaceFirstChar { it.lowercase() }

        fun describePatterns(p: CravingPatterns): String {
            if (p.total == 0) {
                return "You haven't logged any cravings in the last two weeks. When you use SOS during a craving, I'll learn your patterns and point out your riskiest times."
            }
            val triggers = p.topTriggers.map { it.label.lowercase() }
            val triggerText = when (triggers.size) {
                0 -> ""
                1 -> " Your top trigger was ${triggers[0]}."
                else -> " Your top triggers were ${triggers.dropLast(1).joinToString(", ")} and ${triggers.last()}."
            }
            val hour = p.riskiestHour?.let { " Around ${CoachToolbox.hourLabel(it)} is your riskiest time, so planning something for that hour can really help." } ?: ""
            return "In the last two weeks you logged ${p.total} ${if (p.total == 1) "craving" else "cravings"} and got through ${p.resisted} of them (${p.resistRatePercent}%).$triggerText$hour"
        }

        private val SLEEP = listOf(
            "Sleep can get bumpy for the first couple of weeks after quitting, and it usually settles. Try cutting caffeine after midday, keeping a steady bedtime and putting your phone down a little earlier. If it keeps going for weeks, a doctor can help.",
            "Poor sleep is a common part of withdrawal and usually improves within a few weeks. A wind-down routine, a cooler room and less caffeine late in the day can help. Tired days make cravings louder, so be extra kind to yourself.",
        )
        private val BOREDOM = listOf(
            "Boredom is sneaky, because smoking used to fill those empty minutes. Have a quick list ready: a short walk, a glass of water, a game, texting a friend, or something to keep your hands busy. The exercise below is a good 3 minute reset.",
            "Those empty moments used to be cigarette time, so your brain is looking for something to do. Give it a job: a puzzle, a few stretches, tidying one small thing or calling someone. Even five minutes of something new breaks the pattern.",
        )
        private val ALCOHOL = listOf(
            "Alcohol lowers your guard, so it's one of the toughest triggers. Decide your plan before you go out, hold your drink in your smoking hand, stay near non-smokers and have a line ready like \"I've quit, thanks\". Skipping drinking for the first few weeks is also a great option.",
            "Drinking and smoking often go together, so it's normal for this to be hard. Try alternating with water, leaving before you feel tipsy and telling a friend you're quitting so they can back you up.",
        )
        private val COFFEE = listOf(
            "Coffee and cigarettes get wired together because they happened at the same time, day after day. Your brain expects the pair, so the coffee itself becomes a cue. Try changing the ritual for a while: a different cup, a different spot, or swap to tea, and keep your hands busy.",
            "That link is learned, and it can be unlearned. Every coffee you finish without a cigarette weakens the connection. For now, change something about the routine: where you sit, what you hold, or what you do right after the last sip.",
        )
        private val WEIGHT = listOf(
            "Some weight gain is common after quitting, partly because food tastes better and nicotine no longer speeds up your metabolism. The health gain from quitting is far bigger than a few kilos. Keep crunchy snacks like carrots or nuts nearby, drink water and add a daily walk. A doctor or dietitian can help with a personal plan.",
            "It's a really common worry, and it's okay to focus on quitting first. Regular meals, water when a craving hits and moving a little each day go a long way. If you want a plan that fits you, a doctor or dietitian can help.",
        )
        private val THANKS = listOf(
            "You're welcome! I'm proud of the work you're putting in. Come back any time, especially when a craving hits.",
            "Any time. You're the one doing the hard part, I'm just cheering you on.",
        )
    }
}
