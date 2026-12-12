package com.leavesmoke.app.feature.resources

/** A phone number with a display form and the digits to dial. */
data class PhoneLine(val label: String, val display: String, val dial: String, val note: String? = null)

data class Website(val label: String, val url: String)

/** Support contacts for one country. All bundled in the app so they work offline. */
data class CountrySupport(
    val code: String,
    val name: String,
    val emergency: PhoneLine,
    val crisis: PhoneLine?,
    val quitline: PhoneLine?,
    val websites: List<Website>,
)

/** Static, offline directory of quitlines, emergency numbers and crisis lines. Pure Kotlin. */
object SupportDirectory {

    val whoQuit = Website("WHO: help to quit tobacco", "https://www.who.int/health-topics/tobacco")
    val findAHelpline = Website("Find a crisis helpline in your country", "https://findahelpline.com")

    /** Fallback emergency number: 112 works from most mobile phones worldwide. */
    val genericEmergency = PhoneLine(
        "Emergency services", "112", "112",
        "Call your local emergency number. 112 works from most mobile phones in many countries.",
    )

    val countries: List<CountrySupport> = listOf(
        CountrySupport(
            code = "IN", name = "India",
            emergency = PhoneLine("Emergency services", "112", "112"),
            crisis = PhoneLine("Tele-MANAS mental health helpline", "14416", "14416", "Free, 24/7, many languages"),
            quitline = PhoneLine("National Tobacco Quitline", "1800-11-2356", "1800112356", "Free"),
            websites = listOf(Website("National Tobacco Control Programme", "https://ntcp.mohfw.gov.in")),
        ),
        CountrySupport(
            code = "US", name = "United States",
            emergency = PhoneLine("Emergency services", "911", "911"),
            crisis = PhoneLine("988 Suicide & Crisis Lifeline", "988", "988", "Call or text, 24/7"),
            quitline = PhoneLine("Quitline", "1-800-QUIT-NOW", "18007848669", "1-800-784-8669, free"),
            websites = listOf(Website("Smokefree.gov", "https://smokefree.gov")),
        ),
        CountrySupport(
            code = "GB", name = "United Kingdom",
            emergency = PhoneLine("Emergency services", "999", "999"),
            crisis = PhoneLine("Samaritans", "116 123", "116123", "Free, 24/7"),
            quitline = PhoneLine("NHS Smokefree National Helpline", "0300 123 1044", "03001231044"),
            websites = listOf(Website("NHS Better Health: quit smoking", "https://www.nhs.uk/better-health/quit-smoking/")),
        ),
        CountrySupport(
            code = "CA", name = "Canada",
            emergency = PhoneLine("Emergency services", "911", "911"),
            crisis = PhoneLine("9-8-8 Suicide Crisis Helpline", "988", "988", "Call or text, 24/7"),
            quitline = PhoneLine("Pan-Canadian quitline", "1-866-366-3667", "18663663667", "Free"),
            websites = listOf(Website("Go Smoke Free (Health Canada)", "https://gosmokefree.gc.ca")),
        ),
        CountrySupport(
            code = "AU", name = "Australia",
            emergency = PhoneLine("Emergency services", "000", "000"),
            crisis = PhoneLine("Lifeline", "13 11 14", "131114", "24/7"),
            quitline = PhoneLine("Quitline", "13 7848", "137848", "13 QUIT"),
            websites = listOf(Website("Quit.org.au", "https://www.quit.org.au")),
        ),
        CountrySupport(
            code = "NZ", name = "New Zealand",
            emergency = PhoneLine("Emergency services", "111", "111"),
            crisis = PhoneLine("Need to talk? 1737", "1737", "1737", "Call or text, free, 24/7"),
            quitline = PhoneLine("Quitline", "0800 778 778", "0800778778", "Free"),
            websites = listOf(Website("Quit.org.nz", "https://quit.org.nz")),
        ),
        CountrySupport(
            code = "IE", name = "Ireland",
            emergency = PhoneLine("Emergency services", "112 or 999", "112"),
            crisis = PhoneLine("Samaritans", "116 123", "116123", "Free, 24/7"),
            quitline = PhoneLine("HSE QUIT service", "1800 201 203", "1800201203", "Free"),
            websites = listOf(Website("HSE Quit", "https://www.quit.ie")),
        ),
        CountrySupport(
            code = "DE", name = "Germany",
            emergency = PhoneLine("Emergency services", "112", "112"),
            crisis = PhoneLine("TelefonSeelsorge", "0800 111 0 111", "08001110111", "Free, 24/7"),
            quitline = PhoneLine("Rauchfrei-Telefon", "0800 8 31 31 31", "08008313131", "Free"),
            websites = listOf(Website("rauchfrei-info.de", "https://www.rauchfrei-info.de")),
        ),
        CountrySupport(
            code = "FR", name = "France",
            emergency = PhoneLine("Emergency services", "112", "112", "Or 15 for medical help"),
            crisis = PhoneLine("Suicide prevention line", "3114", "3114", "Free, 24/7"),
            quitline = PhoneLine("Tabac Info Service", "39 89", "3989"),
            websites = listOf(Website("Tabac Info Service", "https://www.tabac-info-service.fr")),
        ),
        CountrySupport(
            code = "SG", name = "Singapore",
            emergency = PhoneLine("Ambulance and fire", "995", "995"),
            crisis = PhoneLine("Samaritans of Singapore (SOS)", "1767", "1767", "24/7"),
            quitline = PhoneLine("QuitLine", "1800 438 2000", "18004382000", "Free"),
            websites = listOf(Website("HealthHub: quit smoking", "https://www.healthhub.sg")),
        ),
    )

    fun forCountry(code: String?): CountrySupport? =
        countries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) || (code.equals("UK", true) && it.code == "GB") }

    /** Emergency number for a country, falling back to 112. */
    fun emergencyFor(code: String?): PhoneLine = forCountry(code)?.emergency ?: genericEmergency

    /** Crisis line for a country, or null if we do not list one (use [findAHelpline]). */
    fun crisisFor(code: String?): PhoneLine? = forCountry(code)?.crisis

    /** Country choices for the settings picker: listed countries plus "Other". */
    val countryChoices: List<Pair<String, String>> = countries.map { it.code to it.name } + ("OTHER" to "Other country")

    fun countryName(code: String?): String =
        forCountry(code)?.name ?: if (code.isNullOrBlank() || code == "OTHER") "Other country" else code

    /** Quick tips shown on the resources screen. */
    val quickTips: List<String> = listOf(
        "Cravings usually peak and fade within a few minutes. Delay, breathe slowly and let it pass.",
        "Drink a glass of water or have a healthy snack when an urge shows up.",
        "Change routines linked to smoking, like your first coffee or after-meal break.",
        "Keep your hands and mouth busy: chewing gum, a stress ball, a toothpick.",
        "Tell friends and family you are quitting and ask them not to smoke around you.",
        "Go for a short walk. Even five minutes of movement can ease a craving.",
        "Remove lighters, ashtrays and cigarettes from your home, car and bag.",
        "Plan ahead for high-risk times like drinking alcohol, stress at work or parties.",
        "If you slip, it is a moment to learn from, not a reason to give up. Get back to your plan.",
        "Combining support (a quitline or doctor) with medication or NRT gives the best chance of success.",
    )
}
