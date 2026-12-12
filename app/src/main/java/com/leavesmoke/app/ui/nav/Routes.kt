package com.leavesmoke.app.ui.nav

/** All navigation routes. Use the helper functions to build routes with arguments. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SOS = "sos"
    const val SLIP = "slip?cravingId={cravingId}"
    const val MILESTONES = "milestones"
    const val ACHIEVEMENTS = "achievements"
    const val INSIGHTS = "insights"
    const val TAPER = "taper"
    const val NRT = "nrt"
    const val JOURNAL = "journal"
    const val JOURNAL_EDIT = "journal/edit?entryId={entryId}&cravingId={cravingId}&slipId={slipId}&prompt={prompt}"
    const val COACH = "coach"
    const val SETTINGS = "settings"
    const val RESOURCES = "resources"
    const val BUDDIES = "buddies"
    const val BUDDIES_JOIN = "buddies/join?code={code}"

    fun buddiesJoin(code: String) = "buddies/join?code=$code"

    fun slip(cravingId: Long? = null) = "slip?cravingId=${cravingId ?: -1}"

    fun journalEdit(entryId: Long? = null, cravingId: Long? = null, slipId: Long? = null, prompt: String? = null) =
        "journal/edit?entryId=${entryId ?: -1}&cravingId=${cravingId ?: -1}&slipId=${slipId ?: -1}&prompt=${prompt ?: ""}"
}
