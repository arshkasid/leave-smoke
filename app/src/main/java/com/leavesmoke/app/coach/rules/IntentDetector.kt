package com.leavesmoke.app.coach.rules

/** What the user is asking about. Declaration order is the tie-break priority. */
enum class CoachIntent {
    CRAVING_BEATEN,
    SLIPPED,
    CRAVING_NOW,
    MEDICAL,
    CHECKIN,
    WITHDRAWAL,
    WEIGHT,
    COFFEE,
    ALCOHOL,
    STRESS,
    SLEEP,
    BOREDOM,
    PATTERNS,
    JOURNAL,
    MONEY,
    HEALTH,
    STATS,
    MOTIVATION,
    THANKS,
    GREETING,
    UNKNOWN,
}

data class DetectedIntent(val primary: CoachIntent, val scores: Map<CoachIntent, Int>) {
    fun has(intent: CoachIntent): Boolean = (scores[intent] ?: 0) > 0
}

/** Keyword/regex scoring intent classifier. Deterministic and unit tested. */
object IntentDetector {
    private class Rule(val intent: CoachIntent, val weight: Int, pattern: String) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private const val SMOKE = "(smoke|smokes|cig|cigs|cigarette|cigarettes|ciggy|ciggie|fag|fags|vape|puff)"

    private val rules = listOf(
        // Craving right now
        Rule(CoachIntent.CRAVING_NOW, 2, "\\bcrav(e|es|ing|ings)\\b"),
        Rule(CoachIntent.CRAVING_NOW, 2, "\\burges?\\b"),
        Rule(CoachIntent.CRAVING_NOW, 3, "\\b(i'?m|i am|im) (craving|dying for|gasping for|desperate for)\\b"),
        Rule(CoachIntent.CRAVING_NOW, 4, "\\b(want|need|dying for|gasping for|desperate for|really want)\\b.{0,20}\\b$SMOKE\\b"),
        Rule(CoachIntent.CRAVING_NOW, 5, "\\babout to (smoke|light|buy|give in)\\b"),
        Rule(CoachIntent.CRAVING_NOW, 3, "\\b(right now|so bad|really bad|so strong|can'?t stop thinking)\\b"),
        Rule(CoachIntent.CRAVING_NOW, 2, "\\bhelp( me)?\\b"),
        // Got through a craving
        Rule(CoachIntent.CRAVING_BEATEN, 6, "\\b(got|made it|pushed|powered) through\\b"),
        Rule(CoachIntent.CRAVING_BEATEN, 6, "\\b(resisted|beat|beaten|survived|fought off|rode out)\\b.{0,25}\\b(it|one|craving|urge)\\b"),
        Rule(CoachIntent.CRAVING_BEATEN, 6, "\\bi resisted\\b"),
        Rule(CoachIntent.CRAVING_BEATEN, 6, "\\b(didn'?t|did not)\\s+(smoke|give in|cave|light up)\\b"),
        Rule(CoachIntent.CRAVING_BEATEN, 5, "\\b(craving|urge) (passed|went away|is gone|faded)\\b"),
        // Slip
        Rule(CoachIntent.SLIPPED, 6, "\\bslip(ped)?\\b"),
        Rule(CoachIntent.SLIPPED, 6, "\\brelaps(e|ed)\\b"),
        Rule(CoachIntent.SLIPPED, 6, "\\bi (just )?(smoked|had (a|one|two|three|some|a few) $SMOKE)\\b"),
        Rule(CoachIntent.SLIPPED, 4, "\\b(gave|caved|given) in\\b"),
        Rule(CoachIntent.SLIPPED, 4, "\\b(messed up|screwed up|blew it|bought a pack|lit (one|a cigarette))\\b"),
        // Medical
        Rule(CoachIntent.MEDICAL, 4, "\\b(mg|dose|dosage|medication|medicine|pills?|prescri\\w*|varenicline|champix|chantix|bupropion|zyban|pregnan\\w*|breastfeed\\w*)\\b"),
        Rule(CoachIntent.MEDICAL, 3, "\\b(patch|patches|nicotine gum|lozenges?|nrt|inhaler|nasal spray)\\b"),
        Rule(CoachIntent.MEDICAL, 2, "\\b(doctor|safe to|side effects?|symptom)\\b"),
        // Check-in
        Rule(CoachIntent.CHECKIN, 5, "\\b(check (in )?on me|remind me|check in with me|ping me|message me later)\\b"),
        Rule(CoachIntent.CHECKIN, 2, "\\bin (\\d+|an?|half an) (min|mins|minutes|hour|hours)\\b"),
        // Withdrawal
        Rule(CoachIntent.WITHDRAWAL, 3, "\\b(withdrawal|irritab\\w*|headaches?|dizz\\w*|restless\\w*|can'?t (focus|concentrate)|concentrat\\w*|mood swings?|cranky|jittery|foggy|brain fog|on edge|coughing|cough)\\b"),
        // Weight
        Rule(CoachIntent.WEIGHT, 4, "\\b(weight|gain(ed|ing)? (weight|kg|kilos?|pounds|lbs)|getting fat|eating (so )?much more|snacking|appetite|always hungry)\\b"),
        // Triggers
        Rule(CoachIntent.COFFEE, 3, "\\b(coffee|tea|caffeine|espresso|latte|cappuccino|chai)\\b"),
        Rule(CoachIntent.ALCOHOL, 3, "\\b(alcohol|drinks?|drinking|beer|wine|bar|pub|party|drunk|vodka|whisk(e)?y|rum)\\b"),
        Rule(CoachIntent.STRESS, 3, "\\b(stress\\w*|anxious|anxiety|overwhelm\\w*|tense|nervous|pressure|angry|frustrat\\w*|deadline|argument|furious|upset|(bad|rough|hard|long) day)\\b"),
        Rule(CoachIntent.SLEEP, 3, "\\b(sleep\\w*|insomnia|awake at night|can'?t sleep|exhausted|tired|nightmares?|vivid dreams?)\\b"),
        Rule(CoachIntent.BOREDOM, 3, "\\b(bored|boredom|nothing to do|killing time|so dull)\\b"),
        // Data questions
        Rule(CoachIntent.PATTERNS, 4, "\\b(triggers?|patterns?|when do i (crave|get cravings|want)|what time|riskiest|worst time)\\b"),
        Rule(CoachIntent.JOURNAL, 4, "\\b(journal|what did i write|my notes|i wrote|wrote about|my entries)\\b"),
        Rule(CoachIntent.MONEY, 3, "\\b(money|saved|saving|savings|cost|spend|spent|price|afford|cash|budget|rupees|dollars|pounds saved)\\b"),
        Rule(CoachIntent.HEALTH, 3, "\\b(health|healthy|lungs?|heart|healing|heal|recover\\w*|oxygen|taste|smell|blood pressure|milestones?|my body)\\b"),
        Rule(CoachIntent.STATS, 4, "\\b(how am i doing|how'?s it going|my progress|progress|stats|statistics|how long|how many days|streak|so far|how many slips)\\b"),
        // Motivation
        Rule(CoachIntent.MOTIVATION, 3, "\\b(why (am i|did i|should i|bother|quit)|motivat\\w*|my reason|give up|giving up|worth it|keep going|can'?t do (this|it)|tired of trying|struggling|losing hope|feel like quitting|hard to stay)\\b"),
        // Social niceties
        Rule(CoachIntent.THANKS, 3, "\\b(thank you|thanks|thx|ty|appreciate it|that helped|helpful)\\b"),
        Rule(CoachIntent.GREETING, 3, "^\\s*(hi|hey|hello|hiya|yo|howdy|namaste|good (morning|afternoon|evening))\\b"),
    )

    fun detect(text: String): DetectedIntent {
        val t = text.trim()
        if (t.isEmpty()) return DetectedIntent(CoachIntent.UNKNOWN, emptyMap())
        val scores = mutableMapOf<CoachIntent, Int>()
        for (r in rules) if (r.regex.containsMatchIn(t)) scores[r.intent] = (scores[r.intent] ?: 0) + r.weight
        // "didn't give in" is a win, not a slip.
        if ((scores[CoachIntent.CRAVING_BEATEN] ?: 0) > 0) scores.remove(CoachIntent.SLIPPED)
        // A greeting followed by a real question should answer the question.
        if (scores.size > 1) {
            scores.remove(CoachIntent.GREETING)
        }
        if (scores.size > 1 && (scores[CoachIntent.THANKS] ?: 0) <= 3) scores.remove(CoachIntent.THANKS)
        val primary = scores.entries
            .sortedWith(compareByDescending<Map.Entry<CoachIntent, Int>> { it.value }.thenBy { it.key.ordinal })
            .firstOrNull()?.key ?: CoachIntent.UNKNOWN
        return DetectedIntent(primary, scores)
    }

    /** True when the user says they got through a craving (gate for logging one). */
    fun mentionsBeatingCraving(text: String): Boolean =
        detect(text).has(CoachIntent.CRAVING_BEATEN) && CRAVING_WORD.containsMatchIn(text)

    private val CRAVING_WORD = Regex("\\b(crav\\w*|urges?|resist\\w*)", RegexOption.IGNORE_CASE)

    /** Minutes for a check-in request like "in 20 minutes", "in an hour", default 30. */
    fun parseMinutes(text: String): Int? {
        val t = text.lowercase()
        Regex("(\\d+)\\s*(h|hr|hrs|hour|hours)\\b").find(t)?.let { return it.groupValues[1].toIntOrNull()?.times(60) }
        Regex("(\\d+)\\s*(m|min|mins|minute|minutes)\\b").find(t)?.let { return it.groupValues[1].toIntOrNull() }
        if ("half an hour" in t || "half hour" in t) return 30
        if (Regex("\\b(an|one) hour\\b").containsMatchIn(t)) return 60
        if (Regex("\\b(a couple of|two) hours\\b").containsMatchIn(t)) return 120
        return null
    }

    /** Rough intensity (1..5) from words or "7/10" style ratings, or null. */
    fun parseIntensity(text: String): Int? {
        val t = text.lowercase()
        Regex("(\\d{1,2})\\s*(/|out of)\\s*10").find(t)?.let { m ->
            val v = m.groupValues[1].toIntOrNull() ?: return@let
            return ((v.coerceIn(0, 10) + 1) / 2).coerceIn(1, 5)
        }
        Regex("(\\d)\\s*(/|out of)\\s*5").find(t)?.let { m -> return m.groupValues[1].toInt().coerceIn(1, 5) }
        return when {
            Regex("\\b(worst|terrible|unbearable|massive|huge|insane|so so)\\b").containsMatchIn(t) -> 5
            Regex("\\b(strong|bad|intense|tough|hard|big)\\b").containsMatchIn(t) -> 4
            Regex("\\b(small|mild|little|light|weak|easy)\\b").containsMatchIn(t) -> 2
            else -> null
        }
    }
}
