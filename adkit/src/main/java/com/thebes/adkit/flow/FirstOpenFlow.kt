package com.thebes.adkit.flow

import android.app.Activity
import android.content.Intent
import android.util.Log
import com.thebes.adkit.AdKit

/** Marker for AdKit's own flow screens (app open never shows over them). */
interface AdKitFlowScreen

/**
 * First open: Splash → Language → Onboarding → Home. Returning users: Splash → Home.
 * Progress is saved, so a user who quits halfway resumes at the step they left.
 */
class FirstOpenFlow internal constructor() {

    private val tag = "AdKitFlow"

    fun isFirstOpenDone(): Boolean = AdKit.prefs.onboardingDone

    fun isLanguageDone(): Boolean = AdKit.prefs.languageDone

    internal fun splashClass(): Class<out Activity> = AdKit.config.splashActivity ?: AdKitSplashActivity::class.java
    internal fun languageClass(): Class<out Activity> = AdKit.config.languageActivity ?: AdKitLanguageActivity::class.java
    internal fun onboardingClass(): Class<out Activity> = AdKit.config.onboardingActivity ?: AdKitOnboardingActivity::class.java

    /** Screen that should follow the splash for this user. */
    fun nextAfterSplash(): Class<out Activity> = when {
        !AdKit.prefs.languageDone -> languageClass()
        !AdKit.prefs.onboardingDone -> onboardingClass()
        else -> homeClass()
    }

    private fun homeClass(): Class<out Activity> =
        AdKit.config.homeActivity ?: error("AdKit: set homeActivity in AdKit.init { }")

    fun markLanguageDone(code: String) {
        AdKit.prefs.languageCode = code
        AdKit.prefs.languageDone = true
        AdKit.event("adkit_language_done", "language" to code)
    }

    fun markOnboardingDone() {
        AdKit.prefs.onboardingDone = true
        AdKit.event("adkit_onboarding_done")
    }

    /** Open [target] and close [from]. */
    fun open(from: Activity, target: Class<out Activity>) {
        Log.d(tag, "${from.javaClass.simpleName} → ${target.simpleName}")
        from.startActivity(Intent(from, target))
        from.finish()
    }

    /** Skip whatever is left of the first-open flow and go to home (e.g. after login). */
    fun goHome(from: Activity) {
        AdKit.prefs.languageDone = true
        AdKit.prefs.onboardingDone = true
        from.startActivity(Intent(from, homeClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        from.finish()
    }

    /** QA helper: replay the first-open flow on next launch. */
    fun reset() {
        AdKit.prefs.languageDone = false
        AdKit.prefs.onboardingDone = false
    }
}
