package com.leavesmoke.app.buddy

import com.leavesmoke.app.domain.HealthMilestone
import com.leavesmoke.app.domain.HealthMilestones
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import kotlin.random.Random

/** Pure Buddies logic. Everything here is deterministic and covered by JVM unit tests. */
object BuddyLogic {
    const val DAY_MILLIS = 24L * 60 * 60 * 1000
    const val INVITE_TTL_MILLIS = 48L * 60 * 60 * 1000
    const val CODE_LENGTH = 6
    /** No 0/O, 1/I/L so codes read cleanly out loud and on small screens. */
    const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val MAX_BUDDIES = 10
    const val MAX_MESSAGE = 280
    const val MAX_REFLECTION = 1000
    const val MAX_NAME = 40
    const val MAX_REPORT = 500
    /** Only milestones and slips this recent are announced, so turning sharing on never posts old news. */
    const val ANNOUNCE_WINDOW_MILLIS = 7 * DAY_MILLIS

    val CHEER_EMOJIS = listOf("👏", "💪", "🔥", "❤️")
    val AVATAR_EMOJIS = listOf(
        "🌱", "🌿", "🌳", "🌻", "🌊", "⛰️", "☀️", "🌙", "⭐", "🦊",
        "🐢", "🦉", "🐝", "🦋", "🐬", "🐼", "🍀", "🔥", "💪", "🎧",
    )

    const val SOS_TEXT = "I'm having a craving, send me strength"

    // ------------------------------------------------------------------ Pairs

    /** Stable id for a buddy pair: both uids sorted (plain string order) and joined with "_". */
    fun pairId(a: String, b: String): String {
        require(a.isNotEmpty() && b.isNotEmpty()) { "uids must not be empty" }
        require(a != b) { "a user cannot be their own buddy" }
        return if (a < b) "${a}_$b" else "${b}_$a"
    }

    fun sortedMembers(a: String, b: String): List<String> = if (a < b) listOf(a, b) else listOf(b, a)

    // ------------------------------------------------------------------ Invite codes

    fun generateInviteCode(random: Random = Random.Default): String =
        buildString { repeat(CODE_LENGTH) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) } }

    /** Uppercases and strips spaces and dashes so "abc-123" and "ABC 123" both work. */
    fun normalizeCode(input: String): String =
        input.uppercase().filter { !it.isWhitespace() && it != '-' }

    fun isValidCode(code: String): Boolean =
        code.length == CODE_LENGTH && code.all { it in CODE_ALPHABET }

    /** "ABC123" -> "ABC 123" for the big code display. */
    fun displayCode(code: String): String =
        if (code.length == CODE_LENGTH) code.substring(0, 3) + " " + code.substring(3) else code

    fun inviteShareText(code: String): String =
        "Join me on Leave Smoke, code $code. Open Buddies in the app, tap Add a buddy and enter the code. It works for 48 hours."

    enum class JoinCheck { OK, NOT_FOUND, EXPIRED, OWN_CODE, ALREADY_BUDDIES, BLOCKED, YOU_ARE_FULL, THEY_ARE_FULL }

    /**
     * Validates an invite before joining. Run inside the join transaction with fresh data.
     * [alreadyBuddies] is whether the buddyship document for the pair already exists.
     */
    fun validateJoin(
        invite: Invite?,
        myUid: String,
        now: Long,
        alreadyBuddies: Boolean,
        myBlocked: Collection<String>,
        myBuddyCount: Int,
    ): JoinCheck = when {
        invite == null -> JoinCheck.NOT_FOUND
        invite.ownerUid == myUid -> JoinCheck.OWN_CODE
        invite.expiresAt <= now -> JoinCheck.EXPIRED
        invite.ownerUid in myBlocked -> JoinCheck.BLOCKED
        alreadyBuddies -> JoinCheck.ALREADY_BUDDIES
        myBuddyCount >= MAX_BUDDIES -> JoinCheck.YOU_ARE_FULL
        invite.ownerBuddyCount >= MAX_BUDDIES -> JoinCheck.THEY_ARE_FULL
        else -> JoinCheck.OK
    }

    fun joinMessage(check: JoinCheck, ownerName: String? = null): String = when (check) {
        JoinCheck.OK -> if (ownerName.isNullOrBlank()) "You're buddies now" else "You and $ownerName are buddies now"
        JoinCheck.NOT_FOUND -> "We couldn't find that code. Check the letters, or ask your friend for a new one."
        JoinCheck.EXPIRED -> "That code has expired. Codes work for 48 hours, so ask your friend for a fresh one."
        JoinCheck.OWN_CODE -> "That's your own code. Share it with a friend so they can join you."
        JoinCheck.ALREADY_BUDDIES -> "You're already buddies with ${ownerName ?: "this person"}."
        JoinCheck.BLOCKED -> "This code can't be used."
        JoinCheck.YOU_ARE_FULL -> "You already have $MAX_BUDDIES buddies, the most we allow. Remove one to add someone new."
        JoinCheck.THEY_ARE_FULL -> "${ownerName ?: "Your friend"} already has $MAX_BUDDIES buddies, so this code can't be used."
    }

    // ------------------------------------------------------------------ Weeks and reflection prompts

    val REFLECTION_PROMPTS = listOf(
        "What was the hardest moment this week, and what got you through it?",
        "What is one thing you have noticed feeling better since you quit?",
        "Which trigger surprised you this week, and what will you try next time?",
        "What would you tell yourself from the first day of quitting?",
        "What did you do this week instead of smoking that you enjoyed?",
        "Who or what helped you most this week?",
        "What are you proud of this week, big or small?",
        "When do cravings still show up, and how are you handling them?",
        "What are you looking forward to as your smoke-free time grows?",
        "If you could give your buddy one tip from this week, what would it be?",
    )

    /** ISO-8601 week id such as "2026-W50" for [millis] in [zone]. */
    fun weekId(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        weekId(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())

    fun weekId(date: LocalDate): String {
        val year = date.get(IsoFields.WEEK_BASED_YEAR)
        val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        return "%04d-W%02d".format(year, week)
    }

    private val WEEK_ID = Regex("""^(\d{4})-W(\d{2})$""")

    fun isValidWeekId(id: String): Boolean = WEEK_ID.matches(id) &&
        WEEK_ID.find(id)!!.groupValues[2].toInt() in 1..53

    /** Same prompt for everyone in the same week; rotates through the list week by week. */
    fun promptForWeek(weekId: String): String {
        val m = WEEK_ID.find(weekId) ?: return REFLECTION_PROMPTS[0]
        val year = m.groupValues[1].toInt()
        val week = m.groupValues[2].toInt()
        val index = Math.floorMod(year * 53 + week, REFLECTION_PROMPTS.size)
        return REFLECTION_PROMPTS[index]
    }

    /** The buddy's answer is revealed only after I've answered (UI-level only). */
    fun canSeeAnswer(reflection: Reflection?, myUid: String): Boolean =
        !reflection?.answers?.get(myUid).isNullOrBlank()

    // ------------------------------------------------------------------ Streaks and profile dates

    /** Whole smoke-free days since [streakStartAt], or null if not shared. Never negative. */
    fun streakDays(streakStartAt: Long?, now: Long): Long? {
        if (streakStartAt == null) return null
        if (now <= streakStartAt) return 0
        return (now - streakStartAt) / DAY_MILLIS
    }

    fun streakLabel(profile: BuddyProfile?, now: Long): String {
        if (profile == null) return "Getting set up"
        val start = profile.streakStartAt ?: return "Keeps their streak private"
        if (start > now) return "Quit day coming up"
        val days = streakDays(start, now) ?: 0
        return when (days) {
            0L -> "Smoke-free today"
            1L -> "1 day smoke-free"
            else -> "$days days smoke-free"
        }
    }

    data class ProfileDates(val quitDate: Long?, val streakStartAt: Long?)

    /**
     * Dates to publish: the quit date, and when the current streak began (the last slip on or after the
     * quit date, or the quit date itself). Both null when streak sharing is off or no quit date is set.
     */
    fun profileDates(quitDateMillis: Long, slipTimes: List<Long>, shareStreak: Boolean): ProfileDates {
        if (!shareStreak || quitDateMillis <= 0L) return ProfileDates(null, null)
        val lastSlip = slipTimes.filter { it >= quitDateMillis }.maxOrNull()
        return ProfileDates(quitDateMillis, lastSlip ?: quitDateMillis)
    }

    /** Latest health milestone reached since [quitDateMillis], if any. */
    fun latestMilestone(quitDateMillis: Long, now: Long): HealthMilestone? {
        if (quitDateMillis <= 0L || now < quitDateMillis) return null
        return HealthMilestones.reached((now - quitDateMillis) / 60_000).lastOrNull()
    }

    /**
     * The milestone to announce, if any: the latest reached one, when it differs from the last one
     * announced and was reached recently.
     */
    fun milestoneToPost(quitDateMillis: Long, now: Long, lastPostedId: String?): HealthMilestone? {
        val latest = latestMilestone(quitDateMillis, now) ?: return null
        if (latest.id == lastPostedId) return null
        val reachedAt = quitDateMillis + latest.offsetMinutes * 60_000
        return if (now - reachedAt <= ANNOUNCE_WINDOW_MILLIS) latest else null
    }

    fun milestoneText(m: HealthMilestone): String = "Reached ${m.title} smoke-free. ${m.description}"

    /** Recent slips not yet shared, newest time first, or null if nothing new. */
    fun newSlipToPost(slipTimes: List<Long>, quitDateMillis: Long, lastPostedSlipAt: Long, now: Long): Long? =
        slipTimes
            .filter { it >= quitDateMillis && it > lastPostedSlipAt && now - it <= ANNOUNCE_WINDOW_MILLIS }
            .maxOrNull()

    const val SLIP_TEXT = "Had a slip, and I'm back on track. Learning from it."

    // ------------------------------------------------------------------ Feed

    data class FeedItem(val event: BuddyEvent) {
        val key: String get() = "${event.pairId}/${event.id}"
    }

    /**
     * Combines each buddyship's events into one feed, newest first. Events still waiting for a server
     * timestamp count as "now" so a just-sent cheer appears at the top. Ties break on id for stability.
     */
    fun mergeFeed(perPair: Map<String, List<BuddyEvent>>, now: Long, limit: Int = 100): List<FeedItem> =
        perPair.values.asSequence()
            .flatten()
            .distinctBy { "${it.pairId}/${it.id}" }
            .sortedWith(compareByDescending<BuddyEvent> { it.createdAt ?: now }.thenByDescending { it.id })
            .take(limit)
            .map { FeedItem(it) }
            .toList()

    // ------------------------------------------------------------------ Text

    /** Trimmed, length-capped text, or null if empty. */
    fun cleanText(input: String, max: Int = MAX_MESSAGE): String? =
        input.trim().replace(Regex("\\s+\\n"), "\n").take(max).trim().ifEmpty { null }

    fun cleanName(input: String): String = input.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

    /** Short relative time for the feed: "just now", "5 min ago", "3 h ago", "2 d ago". */
    fun relativeTime(then: Long?, now: Long): String {
        if (then == null) return "just now"
        val diff = (now - then).coerceAtLeast(0)
        val min = diff / 60_000
        return when {
            min < 1 -> "just now"
            min < 60 -> "$min min ago"
            min < 24 * 60 -> "${min / 60} h ago"
            else -> "${min / (24 * 60)} d ago"
        }
    }
}
