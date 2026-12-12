package com.leavesmoke.app.buddy

import com.leavesmoke.app.buddy.BuddyLogic.JoinCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

class BuddyLogicTest {
    private val day = BuddyLogic.DAY_MILLIS
    private val minute = 60_000L

    // ------------------------------------------------------------------ pairId

    @Test
    fun pairIdIsOrderIndependentAndSorted() {
        assertEquals("abc_xyz", BuddyLogic.pairId("abc", "xyz"))
        assertEquals("abc_xyz", BuddyLogic.pairId("xyz", "abc"))
        assertEquals(listOf("abc", "xyz"), BuddyLogic.sortedMembers("xyz", "abc"))
    }

    @Test
    fun pairIdUsesPlainStringOrderLikeTheRules() {
        // Uppercase sorts before lowercase in code point order, the same as Firestore rules' `<`.
        assertEquals("Zed_abc", BuddyLogic.pairId("abc", "Zed"))
        assertEquals("a1_a10", BuddyLogic.pairId("a10", "a1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun pairIdRejectsSelf() {
        BuddyLogic.pairId("same", "same")
    }

    @Test
    fun buddyshipOtherUid() {
        val b = Buddyship("a_b", listOf("a", "b"), null)
        assertEquals("b", b.otherUid("a"))
        assertEquals("a", b.otherUid("b"))
    }

    // ------------------------------------------------------------------ Invite codes

    @Test
    fun generatedCodesUseTheUnambiguousAlphabet() {
        val random = Random(42)
        repeat(500) {
            val code = BuddyLogic.generateInviteCode(random)
            assertEquals(6, code.length)
            assertTrue(code, BuddyLogic.isValidCode(code))
            assertTrue(code.none { it in "01ILO" })
        }
    }

    @Test
    fun codeGenerationIsDeterministicForASeed() {
        assertEquals(BuddyLogic.generateInviteCode(Random(7)), BuddyLogic.generateInviteCode(Random(7)))
        assertNotEquals(BuddyLogic.generateInviteCode(Random(7)), BuddyLogic.generateInviteCode(Random(8)))
    }

    @Test
    fun alphabetHasNoAmbiguousCharacters() {
        assertEquals(31, BuddyLogic.CODE_ALPHABET.length)
        assertEquals(BuddyLogic.CODE_ALPHABET.length, BuddyLogic.CODE_ALPHABET.toSet().size)
        assertTrue(BuddyLogic.CODE_ALPHABET.none { it in "01ILO" })
    }

    @Test
    fun normalizeAndValidateCodes() {
        assertEquals("ABC234", BuddyLogic.normalizeCode(" abc-234 "))
        assertEquals("ABC234", BuddyLogic.normalizeCode("abc 234"))
        assertTrue(BuddyLogic.isValidCode("ABC234"))
        assertFalse(BuddyLogic.isValidCode("ABC23"))
        assertFalse(BuddyLogic.isValidCode("ABC2345"))
        assertFalse(BuddyLogic.isValidCode("ABC230")) // zero
        assertFalse(BuddyLogic.isValidCode("ABCO23")) // letter O
        assertFalse(BuddyLogic.isValidCode("abc234")) // must be normalized first
        assertEquals("ABC 234", BuddyLogic.displayCode("ABC234"))
    }

    @Test
    fun shareTextContainsCodeAndNoEmDash() {
        val text = BuddyLogic.inviteShareText("ABC234")
        assertTrue(text.startsWith("Join me on Leave Smoke, code ABC234"))
        assertFalse(text.contains('—'))
    }

    // ------------------------------------------------------------------ Join validation

    private fun invite(owner: String = "owner", expiresAt: Long = 10_000, ownerCount: Int = 0) =
        Invite("ABC234", owner, "Sam", ownerCount, expiresAt, 0)

    @Test
    fun joinValidation() {
        val now = 5_000L
        fun check(inv: Invite?, already: Boolean = false, blocked: List<String> = emptyList(), mine: Int = 0) =
            BuddyLogic.validateJoin(inv, "me", now, already, blocked, mine)

        assertEquals(JoinCheck.OK, check(invite()))
        assertEquals(JoinCheck.NOT_FOUND, check(null))
        assertEquals(JoinCheck.OWN_CODE, check(invite(owner = "me")))
        assertEquals(JoinCheck.EXPIRED, check(invite(expiresAt = now)))
        assertEquals(JoinCheck.EXPIRED, check(invite(expiresAt = now - 1)))
        assertEquals(JoinCheck.ALREADY_BUDDIES, check(invite(), already = true))
        assertEquals(JoinCheck.BLOCKED, check(invite(), blocked = listOf("owner")))
        assertEquals(JoinCheck.YOU_ARE_FULL, check(invite(), mine = 10))
        assertEquals(JoinCheck.OK, check(invite(), mine = 9))
        assertEquals(JoinCheck.THEY_ARE_FULL, check(invite(ownerCount = 10)))
    }

    @Test
    fun joinMessagesAreFriendlyAndHaveNoEmDash() {
        JoinCheck.entries.forEach { c ->
            val msg = BuddyLogic.joinMessage(c, "Sam")
            assertTrue(msg.isNotBlank())
            assertFalse(msg.contains('—'))
        }
        assertEquals("You and Sam are buddies now", BuddyLogic.joinMessage(JoinCheck.OK, "Sam"))
    }

    // ------------------------------------------------------------------ Week id and prompts

    @Test
    fun isoWeekIds() {
        assertEquals("2026-W50", BuddyLogic.weekId(LocalDate.of(2026, 12, 12)))
        assertEquals("2026-W01", BuddyLogic.weekId(LocalDate.of(2025, 12, 29))) // Monday of ISO week 1 of 2026
        assertEquals("2026-W53", BuddyLogic.weekId(LocalDate.of(2027, 1, 1))) // 2026 has 53 ISO weeks
        assertEquals("2027-W01", BuddyLogic.weekId(LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun weekIdFromMillisUsesZone() {
        // 2026-12-13T23:30Z is Sunday (W50) in UTC but Monday (W51) in UTC+2.
        val millis = java.time.Instant.parse("2026-12-13T23:30:00Z").toEpochMilli()
        assertEquals("2026-W50", BuddyLogic.weekId(millis, ZoneOffset.UTC))
        assertEquals("2026-W51", BuddyLogic.weekId(millis, ZoneOffset.ofHours(2)))
    }

    @Test
    fun weekIdValidation() {
        assertTrue(BuddyLogic.isValidWeekId("2026-W50"))
        assertFalse(BuddyLogic.isValidWeekId("2026-W54"))
        assertFalse(BuddyLogic.isValidWeekId("2026-W00"))
        assertFalse(BuddyLogic.isValidWeekId("2026W50"))
    }

    @Test
    fun promptIsDeterministicAndRotates() {
        assertEquals(10, BuddyLogic.REFLECTION_PROMPTS.size)
        assertEquals(BuddyLogic.promptForWeek("2026-W50"), BuddyLogic.promptForWeek("2026-W50"))
        assertNotEquals(BuddyLogic.promptForWeek("2026-W50"), BuddyLogic.promptForWeek("2026-W51"))
        // Ten consecutive weeks cover all ten prompts.
        val ten = (1..10).map { BuddyLogic.promptForWeek("2026-W%02d".format(it)) }.toSet()
        assertEquals(10, ten.size)
        assertTrue(BuddyLogic.promptForWeek("garbage") in BuddyLogic.REFLECTION_PROMPTS)
    }

    @Test
    fun answersRevealOnlyAfterAnswering() {
        val r = Reflection("a_b", "2026-W50", "p", mapOf("b" to "their answer"))
        assertFalse(BuddyLogic.canSeeAnswer(r, "a"))
        assertTrue(BuddyLogic.canSeeAnswer(r.copy(answers = r.answers + ("a" to "mine")), "a"))
        assertFalse(BuddyLogic.canSeeAnswer(r.copy(answers = r.answers + ("a" to "  ")), "a"))
        assertFalse(BuddyLogic.canSeeAnswer(null, "a"))
    }

    // ------------------------------------------------------------------ Streaks and profile dates

    @Test
    fun streakDaysFromTimestamps() {
        val start = 1_000_000L
        assertNull(BuddyLogic.streakDays(null, start))
        assertEquals(0L, BuddyLogic.streakDays(start, start - day)) // future start
        assertEquals(0L, BuddyLogic.streakDays(start, start + day - 1))
        assertEquals(1L, BuddyLogic.streakDays(start, start + day))
        assertEquals(12L, BuddyLogic.streakDays(start, start + 12 * day + 5 * minute))
    }

    @Test
    fun streakLabels() {
        val p = BuddyProfile("u", "Sam", "🌱", 0, 0, null, SharingSettings(), null)
        assertEquals("Smoke-free today", BuddyLogic.streakLabel(p, 1000))
        assertEquals("1 day smoke-free", BuddyLogic.streakLabel(p, day))
        assertEquals("3 days smoke-free", BuddyLogic.streakLabel(p, 3 * day))
        assertEquals("Keeps their streak private", BuddyLogic.streakLabel(p.copy(streakStartAt = null), day))
        assertEquals("Quit day coming up", BuddyLogic.streakLabel(p.copy(streakStartAt = 5 * day), day))
        assertEquals("Getting set up", BuddyLogic.streakLabel(null, day))
    }

    @Test
    fun profileDatesUseLastSlipAfterQuit() {
        val quit = 100 * day
        val slips = listOf(50 * day, 103 * day, 101 * day)
        val d = BuddyLogic.profileDates(quit, slips, shareStreak = true)
        assertEquals(quit, d.quitDate)
        assertEquals(103 * day, d.streakStartAt)

        val noSlips = BuddyLogic.profileDates(quit, listOf(50 * day), shareStreak = true)
        assertEquals(quit, noSlips.streakStartAt)
    }

    @Test
    fun profileDatesAreNullWhenNotShared() {
        assertEquals(BuddyLogic.ProfileDates(null, null), BuddyLogic.profileDates(100 * day, emptyList(), shareStreak = false))
        assertEquals(BuddyLogic.ProfileDates(null, null), BuddyLogic.profileDates(0, emptyList(), shareStreak = true))
    }

    // ------------------------------------------------------------------ Milestones and slips

    @Test
    fun milestoneToPostOnlyAnnouncesNewRecentMilestones() {
        val quit = 1_000 * day
        // 3 days and 1 hour in: latest reached is "h72" (3 days).
        val now = quit + 3 * day + 60 * minute
        assertEquals("h72", BuddyLogic.milestoneToPost(quit, now, null)?.id)
        assertEquals("h72", BuddyLogic.milestoneToPost(quit, now, "h48")?.id)
        assertNull(BuddyLogic.milestoneToPost(quit, now, "h72"))
        // Before the quit date or with no quit date there is nothing to post.
        assertNull(BuddyLogic.milestoneToPost(quit, quit - 1, null))
        assertNull(BuddyLogic.milestoneToPost(0, now, null))
        // 10 minutes in: no milestone yet (first is 20 minutes).
        assertNull(BuddyLogic.milestoneToPost(quit, quit + 10 * minute, null))
    }

    @Test
    fun oldMilestonesAreNotAnnounced() {
        val quit = 1_000 * day
        // 20 days in: latest is "w2" (14 days), reached 6 days ago: still announced.
        assertEquals("w2", BuddyLogic.milestoneToPost(quit, quit + 20 * day, null)?.id)
        // 25 days in: "w2" was reached 11 days ago, too old to announce.
        assertNull(BuddyLogic.milestoneToPost(quit, quit + 25 * day, null))
    }

    @Test
    fun milestoneTextFitsAnEvent() {
        com.leavesmoke.app.domain.HealthMilestones.all.forEach { m ->
            val text = BuddyLogic.milestoneText(m)
            assertTrue(text.length <= BuddyLogic.MAX_MESSAGE)
            assertFalse(text.contains('—'))
        }
    }

    @Test
    fun newSlipToPost() {
        val quit = 100 * day
        val now = 120 * day
        val slips = listOf(90 * day, 110 * day, 118 * day, 119 * day)
        assertEquals(119 * day, BuddyLogic.newSlipToPost(slips, quit, lastPostedSlipAt = 110 * day, now = now))
        assertNull(BuddyLogic.newSlipToPost(slips, quit, lastPostedSlipAt = 119 * day, now = now))
        // Slips older than the announce window are never posted.
        assertNull(BuddyLogic.newSlipToPost(listOf(110 * day), quit, lastPostedSlipAt = 0, now = now))
    }

    // ------------------------------------------------------------------ Feed

    private fun ev(id: String, pair: String, at: Long?, type: EventType = EventType.CHEER) =
        BuddyEvent(id, pair, type, "u", at)

    @Test
    fun mergeFeedSortsNewestFirstAcrossPairs() {
        val feed = BuddyLogic.mergeFeed(
            mapOf(
                "p1" to listOf(ev("a", "p1", 300), ev("b", "p1", 100)),
                "p2" to listOf(ev("c", "p2", 200), ev("d", "p2", 400)),
            ),
            now = 1_000,
        )
        assertEquals(listOf("d", "a", "c", "b"), feed.map { it.event.id })
    }

    @Test
    fun pendingServerTimestampsShowFirst() {
        val feed = BuddyLogic.mergeFeed(
            mapOf("p1" to listOf(ev("old", "p1", 100), ev("pending", "p1", null))),
            now = 1_000,
        )
        assertEquals("pending", feed.first().event.id)
    }

    @Test
    fun mergeFeedDedupesAndLimits() {
        val dup = ev("x", "p1", 100)
        val feed = BuddyLogic.mergeFeed(mapOf("p1" to listOf(dup, dup, ev("y", "p1", 50))), now = 1_000)
        assertEquals(2, feed.size)
        // Same id in a different pair is a different event.
        val two = BuddyLogic.mergeFeed(mapOf("p1" to listOf(ev("x", "p1", 1)), "p2" to listOf(ev("x", "p2", 2))), now = 10)
        assertEquals(2, two.size)
        val many = (1..150).map { ev("e$it", "p1", it.toLong()) }
        assertEquals(100, BuddyLogic.mergeFeed(mapOf("p1" to many), now = 1_000).size)
        assertEquals(5, BuddyLogic.mergeFeed(mapOf("p1" to many), now = 1_000, limit = 5).size)
    }

    @Test
    fun mergeFeedTieBreaksStably() {
        val feed = BuddyLogic.mergeFeed(mapOf("p1" to listOf(ev("a", "p1", 5), ev("b", "p1", 5))), now = 10)
        assertEquals(listOf("b", "a"), feed.map { it.event.id })
    }

    // ------------------------------------------------------------------ Text, sharing, misc

    @Test
    fun cleanTextTrimsAndCaps() {
        assertNull(BuddyLogic.cleanText("   "))
        assertEquals("hi", BuddyLogic.cleanText("  hi  "))
        assertEquals(280, BuddyLogic.cleanText("x".repeat(500))!!.length)
        assertEquals(1000, BuddyLogic.cleanText("x".repeat(1500), BuddyLogic.MAX_REFLECTION)!!.length)
        assertEquals("Sam Lee", BuddyLogic.cleanName("  Sam    Lee "))
        assertEquals(40, BuddyLogic.cleanName("n".repeat(60)).length)
    }

    @Test
    fun relativeTime() {
        assertEquals("just now", BuddyLogic.relativeTime(null, 0))
        assertEquals("just now", BuddyLogic.relativeTime(1_000, 30_000))
        assertEquals("5 min ago", BuddyLogic.relativeTime(0, 5 * minute))
        assertEquals("3 h ago", BuddyLogic.relativeTime(0, 3 * 60 * minute))
        assertEquals("2 d ago", BuddyLogic.relativeTime(0, 2 * day))
    }

    @Test
    fun sharingDefaultsAndRoundTrip() {
        val d = SharingSettings()
        assertTrue(d.streak)
        assertTrue(d.milestones)
        assertFalse(d.slips)
        assertTrue(d.sos)
        val custom = SharingSettings(streak = false, milestones = false, slips = true, sos = false)
        assertEquals(custom, SharingSettings.fromMap(custom.toMap()))
        assertEquals(d, SharingSettings.fromMap(null))
        assertEquals(d.copy(slips = true), SharingSettings.fromMap(mapOf("slips" to true, "junk" to 3)))
    }

    @Test
    fun eventTypesRoundTrip() {
        EventType.entries.forEach { assertEquals(it, EventType.fromWire(it.wire)) }
        assertNull(EventType.fromWire("unknown"))
        assertEquals(
            setOf("milestone", "sos", "cheer", "slip", "checkin", "message"),
            EventType.entries.map { it.wire }.toSet(),
        )
    }

    @Test
    fun cheersAndAvatars() {
        assertEquals(listOf("👏", "💪", "🔥", "❤️"), BuddyLogic.CHEER_EMOJIS)
        assertTrue(BuddyLogic.AVATAR_EMOJIS.all { it.length <= 16 })
        assertTrue(BuddyLogic.SOS_TEXT.length <= BuddyLogic.MAX_MESSAGE)
    }
}
