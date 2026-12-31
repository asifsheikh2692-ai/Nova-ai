package com.customai.assistant

data class SupportedLanguage(
    val code: String,
    val label: String,
    val instruction: String
)

object LanguageCatalog {
    val all: List<SupportedLanguage> = listOf(
        SupportedLanguage("en-IN", "English (India)", "Reply in clear, natural English."),
        SupportedLanguage("en-US", "English (US)", "Reply in clear, natural American English."),
        SupportedLanguage("hi-IN", "Hindi (हिन्दी)", "Reply in natural Hindi."),
        SupportedLanguage("hi-Latn", "Hinglish", "Reply in casual, natural Hinglish using Roman letters."),
        SupportedLanguage("ur-IN", "Urdu (اردو)", "Reply in natural Urdu."),
        SupportedLanguage("pa-IN", "Punjabi (ਪੰਜਾਬੀ)", "Reply in natural Punjabi."),
        SupportedLanguage("bn-IN", "Bengali (বাংলা)", "Reply in natural Bengali."),
        SupportedLanguage("mr-IN", "Marathi (मराठी)", "Reply in natural Marathi."),
        SupportedLanguage("gu-IN", "Gujarati (ગુજરાતી)", "Reply in natural Gujarati."),
        SupportedLanguage("ta-IN", "Tamil (தமிழ்)", "Reply in natural Tamil."),
        SupportedLanguage("te-IN", "Telugu (తెలుగు)", "Reply in natural Telugu."),
        SupportedLanguage("kn-IN", "Kannada (ಕನ್ನಡ)", "Reply in natural Kannada."),
        SupportedLanguage("ml-IN", "Malayalam (മലയാളം)", "Reply in natural Malayalam."),
        SupportedLanguage("ne-NP", "Nepali (नेपाली)", "Reply in natural Nepali."),
        SupportedLanguage("es-ES", "Spanish (Español)", "Reply in natural Spanish."),
        SupportedLanguage("fr-FR", "French (Français)", "Reply in natural French."),
        SupportedLanguage("de-DE", "German (Deutsch)", "Reply in natural German."),
        SupportedLanguage("pt-BR", "Portuguese (Português)", "Reply in natural Portuguese."),
        SupportedLanguage("it-IT", "Italian (Italiano)", "Reply in natural Italian."),
        SupportedLanguage("ru-RU", "Russian (Русский)", "Reply in natural Russian."),
        SupportedLanguage("ar-SA", "Arabic (العربية)", "Reply in natural Arabic."),
        SupportedLanguage("tr-TR", "Turkish (Türkçe)", "Reply in natural Turkish."),
        SupportedLanguage("fa-IR", "Persian (فارسی)", "Reply in natural Persian."),
        SupportedLanguage("ja-JP", "Japanese (日本語)", "Reply in natural Japanese."),
        SupportedLanguage("ko-KR", "Korean (한국어)", "Reply in natural Korean."),
        SupportedLanguage("zh-CN", "Chinese (中文)", "Reply in natural Simplified Chinese."),
        SupportedLanguage("id-ID", "Indonesian (Bahasa)", "Reply in natural Indonesian."),
        SupportedLanguage("vi-VN", "Vietnamese (Tiếng Việt)", "Reply in natural Vietnamese."),
        SupportedLanguage("th-TH", "Thai (ไทย)", "Reply in natural Thai."),
        SupportedLanguage("fil-PH", "Filipino / Tagalog", "Reply in natural Filipino."),
        SupportedLanguage("nl-NL", "Dutch (Nederlands)", "Reply in natural Dutch."),
        SupportedLanguage("pl-PL", "Polish (Polski)", "Reply in natural Polish."),
        SupportedLanguage("uk-UA", "Ukrainian (Українська)", "Reply in natural Ukrainian."),
        SupportedLanguage("sw-KE", "Swahili (Kiswahili)", "Reply in natural Swahili.")
    )

    fun byCode(code: String): SupportedLanguage =
        all.firstOrNull { it.code == code } ?: all.first()

    fun speechLocale(code: String): String = when (code) {
        "hi-Latn" -> "en-IN"
        else -> code
    }
}
