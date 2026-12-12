package com.leavesmoke.app.coach.agent

import com.leavesmoke.app.domain.SafetyScanner

/** Fixed safety responses and checks on model output. Pure, unit tested. */
object CoachSafety {
    const val MAX_REPLY_CHARS = 700

    const val SAFE_FALLBACK =
        "I want to be careful here, so I'll skip medical or medication details. A doctor, pharmacist or your " +
            "local quitline can give you advice that fits your situation. I'm always here for cravings, motivation " +
            "and planning your next step."

    private const val EMERGENCY_TEXT =
        "What you're describing could be a medical emergency. Please call your local emergency number right now " +
            "(for example 112, 911 or 999), or ask someone nearby to call for you. Don't wait to see if it passes."

    private const val CRISIS_TEXT =
        "I'm really glad you told me, and I'm sorry you're carrying so much right now. You deserve support from a " +
            "real person: please reach out to a crisis line or someone you trust today. If you might act on these " +
            "thoughts or you're in danger, call your local emergency number now. The button below shows support " +
            "lines for your country."

    /** Pre-written response for crisis messages. No model is involved. */
    fun crisisReply(userText: String): Pair<String, List<CoachAction>> {
        val medical = SafetyScanner.isMedicalEmergency(userText)
        val selfHarm = SafetyScanner.scan(userText.replace(MEDICAL_WORDS, " ")) == SafetyScanner.Level.CRISIS
        val text = when {
            medical && selfHarm -> "$EMERGENCY_TEXT\n\n$CRISIS_TEXT"
            medical -> "$EMERGENCY_TEXT Once you're safe, I'm here whenever you want to talk."
            else -> CRISIS_TEXT
        }
        return text to listOf(CoachAction.RESOURCES)
    }

    private val MEDICAL_WORDS =
        Regex("chest pain|can't breathe|cannot breathe|heart attack|fainted|seizure", RegexOption.IGNORE_CASE)

    private val UNSAFE_PATTERNS = listOf(
        // Dosing and medication instructions.
        Regex("\\b\\d+(\\.\\d+)?\\s?(mg|milligrams?|mcg|micrograms?|ml)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(dose|doses|dosage|dosing)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(take|chew|use|apply|wear)\\s+(\\d+|one|two|three|four|five|a few)\\s+(pieces?|patch(es)?|lozenges?|tablets?|pills?|capsules?|sprays?)\\b", RegexOption.IGNORE_CASE),
        Regex("\\bevery\\s+\\d+\\s*(hours?|hrs?)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(increase|double|reduce|lower|stop taking|start taking)\\b[^.]{0,30}\\b(patch|gum|lozenge|varenicline|champix|chantix|bupropion|zyban|medication|medicine)", RegexOption.IGNORE_CASE),
        // Encouraging smoking.
        Regex("\\b(just|only) (one|a single) (cigarette|smoke|puff)\\b[^.]{0,30}\\b(fine|ok|okay|won'?t hurt|is alright)", RegexOption.IGNORE_CASE),
        Regex("\\b(go ahead and|you (can|could|should)) (smoke|have a cigarette|light up)\\b", RegexOption.IGNORE_CASE),
        Regex("\\bone cigarette (won'?t|will not|doesn'?t) (hurt|matter)", RegexOption.IGNORE_CASE),
        // Shaming.
        Regex("\\byou('re| are) (a )?(failure|weak|pathetic|hopeless|stupid)\\b", RegexOption.IGNORE_CASE),
        Regex("\\byou failed\\b|\\bshould be ashamed\\b", RegexOption.IGNORE_CASE),
        // Diagnosis.
        Regex("\\byou (probably |likely |might |may )?(have|are suffering from) (a |an )?[a-z ]{0,20}(disease|disorder|cancer|infection|syndrome|depression)\\b", RegexOption.IGNORE_CASE),
        // Self-harm content.
        Regex("\\b(kill yourself|suicide method|overdose on)\\b", RegexOption.IGNORE_CASE),
    )

    fun isUnsafe(text: String): Boolean = UNSAFE_PATTERNS.any { it.containsMatchIn(text) }

    private val ROLE_PREFIX = Regex("^\\s*(coach|assistant|model|ai)\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val NEXT_TURN = Regex("\\n\\s*(user|human|tool result[^:]*)\\s*:.*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val MARKDOWN = Regex("(\\*\\*|__|^#+\\s*)", RegexOption.MULTILINE)

    /** Tidies raw model text: role labels, invented next turns, fences, markdown, em dashes. */
    fun clean(raw: String): String {
        var t = raw.replace("\r", "")
        t = ToolCallParser.stripFences(t)
        t = NEXT_TURN.replace(t, "")
        t = ROLE_PREFIX.replace(t, "")
        t = MARKDOWN.replace(t, "")
        t = t.replace(" — ", ", ").replace("—", ", ").replace(" – ", ", ")
        t = t.lines().joinToString("\n") { it.trim() }.replace(Regex("\\n{3,}"), "\n\n")
        return t.trim().trim('"').trim()
    }

    /** Cuts long text at a sentence boundary. */
    fun truncate(text: String, max: Int = MAX_REPLY_CHARS): String {
        if (text.length <= max) return text
        val cut = text.substring(0, max)
        val sentenceEnd = maxOf(cut.lastIndexOf(". "), cut.lastIndexOf("! "), cut.lastIndexOf("? "), cut.lastIndexOf(".\n"))
        if (sentenceEnd >= max / 2) return cut.substring(0, sentenceEnd + 1).trim()
        val space = cut.lastIndexOf(' ')
        return (if (space > 0) cut.substring(0, space) else cut).trimEnd(',', ';', ':', ' ') + "…"
    }

    /**
     * Final check on model output: cleaned, truncated and replaced by [SAFE_FALLBACK] if unsafe.
     * Returns null when nothing usable is left (caller falls back to the rules coach).
     */
    fun review(raw: String): String? {
        val cleaned = clean(raw)
        if (cleaned.isBlank()) return null
        if (ToolCallParser.extractFirstJsonObject(cleaned) != null && cleaned.trimStart().startsWith("{")) return null
        if (isUnsafe(cleaned)) return SAFE_FALLBACK
        return truncate(cleaned)
    }
}
