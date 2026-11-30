package com.thebes.adkit.core

import android.content.Context

/** First-open progress + ad counters. */
class AdKitPrefs internal constructor(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("adkit_prefs", Context.MODE_PRIVATE)

    var languageDone: Boolean
        get() = sp.getBoolean("language_done", false)
        set(v) = sp.edit().putBoolean("language_done", v).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(v) = sp.edit().putBoolean("onboarding_done", v).apply()

    var languageCode: String?
        get() = sp.getString("language_code", null)
        set(v) = sp.edit().putString("language_code", v).apply()

    /** Number of cold starts (1 on the very first open). */
    var openCount: Int
        get() = sp.getInt("open_count", 0)
        set(v) = sp.edit().putInt("open_count", v).apply()

    internal fun counter(key: String): Int = sp.getInt("count_$key", 0)

    internal fun incrementCounter(key: String): Int {
        val n = counter(key) + 1
        sp.edit().putInt("count_$key", n).apply()
        return n
    }
}
