package com.leavesmoke.app.domain

/**
 * Health recovery timeline after the last cigarette. Wording is deliberately conservative and each
 * item cites a public health source. These are population averages, not medical advice.
 */
data class HealthMilestone(
    val id: String,
    val offsetMinutes: Long,
    val title: String,
    val description: String,
    val source: String,
)

object HealthMilestones {
    private const val H = 60L
    private const val D = 24 * H

    val all = listOf(
        HealthMilestone("m20", 20, "20 minutes", "Your heart rate and blood pressure begin to drop.", "WHO"),
        HealthMilestone("h8", 8 * H, "8 hours", "Oxygen levels in your blood start returning to normal.", "NHS"),
        HealthMilestone("h12", 12 * H, "12 hours", "Carbon monoxide in your blood drops to normal levels.", "WHO"),
        HealthMilestone("h48", 2 * D, "2 days", "Nicotine is out of your body. Taste and smell start to improve.", "NHS"),
        HealthMilestone("h72", 3 * D, "3 days", "Breathing feels easier as bronchial tubes relax. Energy rises.", "NHS"),
        HealthMilestone("w2", 14 * D, "2 weeks", "Circulation and lung function begin to improve (2 to 12 weeks).", "WHO"),
        HealthMilestone("m1", 30 * D, "1 month", "Coughing and shortness of breath start to decrease (1 to 9 months).", "WHO"),
        HealthMilestone("m3", 90 * D, "3 months", "Lung function can improve by up to 10%.", "NHS"),
        HealthMilestone("m9", 270 * D, "9 months", "Cilia in the lungs recover, lowering infection risk.", "CDC"),
        HealthMilestone("y1", 365 * D, "1 year", "Your risk of coronary heart disease is about half that of a smoker.", "WHO"),
        HealthMilestone("y5", 5 * 365 * D, "5 years", "Stroke risk falls toward that of a non-smoker (5 to 15 years).", "WHO"),
        HealthMilestone("y10", 10 * 365 * D, "10 years", "Lung cancer risk falls to about half that of a smoker.", "WHO"),
        HealthMilestone("y15", 15 * 365 * D, "15 years", "Heart disease risk is close to that of a non-smoker.", "WHO"),
    )

    /** Progress 0f..1f toward [m] given minutes since the quit date. */
    fun progress(m: HealthMilestone, elapsedMinutes: Long): Float =
        (elapsedMinutes.toFloat() / m.offsetMinutes).coerceIn(0f, 1f)

    fun next(elapsedMinutes: Long): HealthMilestone? = all.firstOrNull { it.offsetMinutes > elapsedMinutes }
    fun reached(elapsedMinutes: Long): List<HealthMilestone> = all.filter { it.offsetMinutes <= elapsedMinutes }

    const val DISCLAIMER = "Timelines are averages from WHO, NHS and CDC guidance. Everyone is different. This is not medical advice."
}
