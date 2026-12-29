package com.example.ui.i18n

enum class AppLanguage { BOTH, HI, EN }

data class BiLabel(
    val en: String,
    val hi: String
) {
    fun text(lang: AppLanguage): String = when (lang) {
        AppLanguage.BOTH -> "$en · $hi"
        AppLanguage.HI -> hi
        AppLanguage.EN -> en
    }

    fun primary(lang: AppLanguage): String = when (lang) {
        AppLanguage.HI -> hi
        else -> en
    }

    fun secondary(lang: AppLanguage): String? = when (lang) {
        AppLanguage.BOTH -> hi
        else -> null
    }
}

object Labels {
    val AppTagline = BiLabel("Consent-based Family Safety", "सहमति-आधारित परिवार सुरक्षा")
    val TabMap = BiLabel("Map", "मैप")
    val TabFamily = BiLabel("Family", "परिवार")
    val TabPrivacy = BiLabel("Privacy", "सुरक्षा")

    val SignInGoogle = BiLabel("Continue with Google", "Google से लॉगिन करें")
    val SignInNote = BiLabel(
        "Google Sign-In handles signup & login securely",
        "साइनअप और लॉगिन Google खाते से सुरक्षित है"
    )
    val SignOut = BiLabel("Sign Out", "लॉग आउट")

    val Live = BiLabel("LIVE", "लाइव")
    val Paused = BiLabel("PAUSED", "रुका")
    val ConsentOff = BiLabel("OFF", "बंद")
    val PauseBtn = BiLabel("Pause", "रोकें")
    val ResumeBtn = BiLabel("Share Live", "लाइव करें")
    val RefreshBtn = BiLabel("Update", "अपडेट")

    val Ring = BiLabel("Ring", "रिंग")
    val Ringing = BiLabel("Ringing...", "रिंग हो रही है...")
    val StopRing = BiLabel("Stop Ring", "रिंग बंद करें")
    val ImSafe = BiLabel("I'm Safe", "मैं ठीक हूँ")
    val CancelRing = BiLabel("Cancel", "रद्द करें")
    val RingBlocked = BiLabel("Ring Off", "रिंग बंद")
    val RingTest = BiLabel("Test Ring Alert", "रिंग टेस्ट करें")

    val Battery = BiLabel("Battery", "बैटरी")
    val Charging = BiLabel("Charging", "चार्जिंग")
    val Location = BiLabel("Location", "लोकेशन")
    val OpenMaps = BiLabel("Open Maps", "मैप खोलें")

    val CreateCircle = BiLabel("Create Family", "परिवार बनाएं")
    val JoinCircle = BiLabel("Join Code", "कोड से जुड़ें")
    val InviteCode = BiLabel("Invite Code", "आमंत्रण कोड")
    val CopyCode = BiLabel("Copy", "कॉपी")
    val ShareCode = BiLabel("Share", "शेयर")
    val LeaveCircle = BiLabel("Leave Circle", "सर्किल छोड़ें")

    val LocationConsent = BiLabel("Location Sharing", "लोकेशन शेयरिंग")
    val LocationConsentSub = BiLabel(
        "Share your live GPS only when not paused",
        "केवल चालू रहने पर लाइव लोकेशन साझा होगी"
    )
    val PauseSharing = BiLabel("Pause Sharing", "शेयरिंग रोकें")
    val PauseSharingSub = BiLabel(
        "Clears your coordinates immediately",
        "तुरंत आपकी लोकेशन हटा देता है"
    )
    val AllowRing = BiLabel("Allow Ring Alert", "रिंग अनुमति")
    val AllowRingSub = BiLabel(
        "Let family members ring your phone",
        "परिवार सदस्य आपका फोन रिंग कर सकेंगे"
    )

    val CheckInNote = BiLabel("Quick Check-in", "स्थिति नोट")
    val PresetHome = BiLabel("Home", "घर पर")
    val PresetWork = BiLabel("Work", "काम पर")
    val PresetCommute = BiLabel("On the way", "रास्ते में")
    val PresetSafe = BiLabel("Safe", "सुरक्षित हूँ")

    val LanguageTitle = BiLabel("Language", "भाषा")
    val DisplayName = BiLabel("Your Name", "आपका नाम")
    val Save = BiLabel("Save", "सेव")
    val Confirm = BiLabel("Confirm", "पुष्टि करें")
}
