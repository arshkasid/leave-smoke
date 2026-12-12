package com.leavesmoke.app.feature.onboarding

import androidx.lifecycle.ViewModel
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.prefs.QuitMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/** Answers collected during onboarding. Numeric fields stay as text until saved so typing feels natural. */
data class OnboardingDraft(
    val name: String = "",
    val quitNow: Boolean = true,
    val quitDateMillis: Long = System.currentTimeMillis(),
    val cigsPerDay: String = "10",
    val packPrice: String = "",
    val packSize: String = "20",
    val currencyCode: String = "INR",
    val yearsSmoked: String = "",
    val reason: String = "",
    val method: QuitMethod = QuitMethod.COLD_TURKEY,
    val countryCode: String = defaultCountry(),
) {
    val cigsValue: Int? get() = cigsPerDay.trim().toIntOrNull()?.takeIf { it in 1..200 }
    val priceValue: Double? get() = packPrice.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 1_000_000 }
    val packSizeValue: Int? get() = packSize.trim().toIntOrNull()?.takeIf { it in 1..100 }
    val yearsValue: Int? get() = yearsSmoked.trim().toIntOrNull()?.takeIf { it in 0..90 }
    val habitsValid: Boolean get() = cigsValue != null && priceValue != null && packSizeValue != null && yearsValue != null
    val reasonValid: Boolean get() = reason.isNotBlank()
}

private fun defaultCountry(): String {
    val c = Locale.getDefault().country.uppercase(Locale.ROOT)
    return if (c in OnboardingOptions.countries.map { it.first }) c else "IN"
}

object OnboardingOptions {
    /** Code to display label. "OTHER" means no country-specific quitline. */
    val countries = listOf(
        "IN" to "India",
        "US" to "United States",
        "GB" to "United Kingdom",
        "CA" to "Canada",
        "AU" to "Australia",
        "OTHER" to "Somewhere else",
    )

    val currencies = listOf(
        "INR", "USD", "EUR", "GBP", "CAD", "AUD", "NZD", "SGD", "AED", "SAR", "JPY", "CNY",
        "PKR", "BDT", "LKR", "NPR", "ZAR", "NGN", "KES", "BRL", "MXN", "CHF", "SEK", "IDR", "MYR", "PHP",
    )

    /** Suggested reason chips: label to the sentence written into the reason field. */
    val reasons = listOf(
        "Health" to "To breathe easier and feel healthier",
        "Family" to "For my family and the people I love",
        "Money" to "To save money for things that matter to me",
        "Fitness" to "To get fitter and have more energy",
        "Freedom" to "To be free and in control, not ruled by cravings",
    )
}

class OnboardingViewModel(private val container: AppContainer) : ViewModel() {
    private val _draft = MutableStateFlow(OnboardingDraft())
    val draft: StateFlow<OnboardingDraft> = _draft.asStateFlow()

    fun edit(transform: (OnboardingDraft) -> OnboardingDraft) = _draft.update(transform)

    /** Writes everything to prefs and marks onboarding complete. */
    suspend fun save() {
        val d = _draft.value
        val now = System.currentTimeMillis()
        val cigs = d.cigsValue ?: 10
        container.prefsStore.update { p ->
            p.copy(
                onboarded = true,
                name = d.name.trim(),
                quitDateMillis = if (d.quitNow) now else d.quitDateMillis,
                cigsPerDay = cigs,
                packPrice = d.priceValue ?: p.packPrice,
                packSize = d.packSizeValue ?: p.packSize,
                currencyCode = d.currencyCode,
                yearsSmoked = d.yearsValue ?: p.yearsSmoked,
                reason = d.reason.trim(),
                method = d.method.name,
                countryCode = d.countryCode,
                taperStartPerDay = if (d.method == QuitMethod.TAPER) cigs else p.taperStartPerDay,
                taperWeeks = if (d.method == QuitMethod.TAPER) 4 else p.taperWeeks,
                taperStartMillis = if (d.method == QuitMethod.TAPER) now else p.taperStartMillis,
                notifiedMilestones = emptySet(),
            )
        }
    }
}
