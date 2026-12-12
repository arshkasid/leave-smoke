package com.leavesmoke.app.feature.nrt

import com.leavesmoke.app.data.db.NrtDose
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** NRT product types with commonly sold strengths. General public information only. */
enum class NrtType(val label: String, val strengthsMg: List<Float>, val unit: String, val guidance: String) {
    PATCH(
        label = "Patch",
        strengthsMg = listOf(7f, 14f, 21f),
        unit = "patch",
        guidance = "Patches are usually worn once a day. Courses commonly step down from a higher to a lower strength " +
            "over about 8 to 12 weeks (for example 21 mg, then 14 mg, then 7 mg).",
    ),
    GUM(
        label = "Gum",
        strengthsMg = listOf(2f, 4f),
        unit = "piece",
        guidance = "Gum is used when cravings come, usually with a chew and park technique. Courses commonly last " +
            "about 12 weeks, gradually using fewer pieces each day.",
    ),
    LOZENGE(
        label = "Lozenge",
        strengthsMg = listOf(1.5f, 2f, 4f),
        unit = "lozenge",
        guidance = "Lozenges dissolve slowly in the mouth. Courses commonly last about 12 weeks, gradually using " +
            "fewer lozenges each day.",
    ),
    INHALER(
        label = "Inhaler",
        strengthsMg = listOf(10f, 15f),
        unit = "cartridge",
        guidance = "Inhalers are used when cravings come and can help with the hand-to-mouth habit. Use is commonly " +
            "reduced gradually over about 12 weeks.",
    ),
    SPRAY(
        label = "Mouth spray",
        strengthsMg = listOf(1f),
        unit = "spray",
        guidance = "Mouth spray acts quickly when cravings come. Use is commonly reduced gradually over about 12 weeks.",
    ),
    ;

    companion object {
        fun from(name: String): NrtType = entries.firstOrNull { it.name == name } ?: PATCH
    }
}

data class DailyDoses(val date: LocalDate, val count: Int)

object NrtStats {
    const val CAUTION =
        "Follow the plan from your pharmacist or doctor and the instructions on the product label. This tracker only " +
            "keeps a record and does not give dosing advice. If you are pregnant, breastfeeding, have a heart condition " +
            "or take other medicines, check with a health professional before using NRT."

    fun formatMg(mg: Float): String = if (mg % 1f == 0f) "${mg.toInt()} mg" else "${"%.1f".format(mg)} mg"

    /** Dose counts per day for the last [days] days (oldest first, today last), including zero days. */
    fun dailyCounts(doses: List<NrtDose>, days: Int, now: Long, zone: ZoneId): List<DailyDoses> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val counts = doses.groupingBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }.eachCount()
        return (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            DailyDoses(d, counts[d] ?: 0)
        }
    }

    fun today(doses: List<NrtDose>, now: Long, zone: ZoneId): List<NrtDose> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return doses.filter { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() == today && it.timestamp <= now }
            .sortedByDescending { it.timestamp }
    }

    fun totalMg(doses: List<NrtDose>): Float = doses.sumOf { it.strengthMg.toDouble() }.toFloat()
}
