package com.thebes.adkit.core

import android.app.Activity
import android.graphics.Color
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** Built by `AdKit.init(app) { … }`. */
class AdKitConfig internal constructor() {

    /** Where the first-open flow ends (and returning users land after splash). */
    var homeActivity: Class<out Activity>? = null

    /** Host subclasses of the flow screens (optional — defaults are the AdKit base screens). */
    var splashActivity: Class<out Activity>? = null
    var languageActivity: Class<out Activity>? = null
    var onboardingActivity: Class<out Activity>? = null

    /**
     * Ad units are Google Ad Manager units ("/network/unit"): test mode then uses Ad Manager
     * sample units, and the manifest declares AD_MANAGER_APP instead of an AdMob App ID.
     */
    var adManager: Boolean = false

    /** Ask for UMP consent (GDPR/US states) on splash before any ad request. */
    var consent: Boolean = true

    /** Device IDs that always get test ads (logcat prints the ID on first request). */
    val testDeviceIds = mutableListOf<String>()

    /** App open on resume is never shown over these screens (player, paywall, login…). */
    val appOpenExcluded = mutableSetOf<Class<out Activity>>()

    /** Minimum gap between any two full-screen ads (inter / app open / rewarded), seconds. */
    var fullScreenCooldownSec: Int = 20

    /** Placements used when Remote Config has none (ids may be empty: test mode fills them). */
    internal val defaultPlacements = linkedMapOf<String, Placement>()

    internal val theme = AdKitTheme()
    internal val languages = mutableListOf<LanguageOption>()
    internal val pages = mutableListOf<OnboardingPage>()
    internal var splashIcon: Int = 0
    internal var splashTitle: Int = 0

    fun placement(
        key: String,
        format: AdFormat,
        vararg ids: String,
        style: NativeStyle = NativeStyle.MEDIUM,
        enabled: Boolean = true,
        intervalSec: Int = 0,
        timeoutMs: Long = 8_000,
        everyN: Int = 1,
        screen: String? = null,
    ) {
        defaultPlacements[key] = Placement(key, format, ids.toList(), enabled, style, intervalSec, timeoutMs, everyN, screen)
    }

    /** Screen names used by "adkit.screens" and "app_open.excluded_screens". */
    internal val screenActivities = linkedMapOf<Class<out Activity>, String>()

    fun screen(name: String, vararg activities: Class<out Activity>) {
        activities.forEach { screenActivities[it] = name }
    }

    /** App open defaults (overridden by Remote Config "adkit.app_open"). */
    val appOpen = AppOpenSettings()

    fun theme(block: AdKitTheme.() -> Unit) = theme.block()

    fun splash(@DrawableRes icon: Int, @StringRes title: Int) {
        splashIcon = icon
        splashTitle = title
    }

    fun languages(block: LanguagesBuilder.() -> Unit) = LanguagesBuilder(languages).block()

    fun onboarding(block: OnboardingBuilder.() -> Unit) = OnboardingBuilder(pages).block()
}

/**
 * App open rules. Remote Config "adkit.app_open":
 * { enabled, on_resume, on_cold_start, on_notification, min_background_sec, interval_sec,
 *   max_per_session, excluded_screens: [..], fallback: "none" | "inter" | "welcome_native" }
 * Never shows a cover screen without an ad: on no fill the user just returns to the app.
 */
class AppOpenSettings {
    var enabled: Boolean = true
    var onResume: Boolean = true
    var onColdStart: Boolean = false
    var onNotification: Boolean = true
    var minBackgroundSec: Int = 30
    var intervalSec: Int = 60
    var maxPerSession: Int = 3
    val excludedScreens = mutableSetOf<String>()
    var fallback: String = "none"

    internal fun apply(o: org.json.JSONObject) {
        enabled = o.optBoolean("enabled", enabled)
        onResume = o.optBoolean("on_resume", onResume)
        onColdStart = o.optBoolean("on_cold_start", onColdStart)
        onNotification = o.optBoolean("on_notification", onNotification)
        minBackgroundSec = o.optInt("min_background_sec", minBackgroundSec)
        intervalSec = o.optInt("interval_sec", intervalSec)
        maxPerSession = o.optInt("max_per_session", maxPerSession)
        o.optJSONArray("excluded_screens")?.let { arr ->
            excludedScreens.clear()
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { excludedScreens += it }
        }
        fallback = o.optString("fallback", fallback)
    }
}

/** Colours as ARGB ints. `hex("#8E5CF7")` helper is available inside the block. */
class AdKitTheme {
    var primary: Int = Color.parseColor("#8E5CF7")
    var onPrimary: Int = Color.WHITE
    var background: Int = Color.parseColor("#10083A")
    var text: Int = Color.WHITE
    var textSecondary: Int = Color.parseColor("#C9C2D6")
    var rowBackground: Int = Color.parseColor("#241C3D")
    var rowSelectedBackground: Int = Color.parseColor("#3A2A66")
    var nativeBackground: Int = Color.parseColor("#1A1240")
    var nativeText: Int = Color.WHITE
    var nativeTextSecondary: Int = Color.parseColor("#C9C2D6")
    var nativeCta: Int = Color.parseColor("#8E5CF7")
    var nativeOnCta: Int = Color.WHITE
    var nativeBadge: Int = Color.parseColor("#F5B400")
    var nativeOnBadge: Int = Color.BLACK
    var pageIndicatorActive: Int = Color.parseColor("#8E5CF7")
    var pageIndicatorInactive: Int = Color.parseColor("#55FFFFFF")

    fun hex(value: String): Int = Color.parseColor(value)
}

data class LanguageOption(
    val code: String,
    @StringRes val label: Int,
    @DrawableRes val flag: Int,
    @StringRes val nativeLabel: Int = 0,
)

class LanguagesBuilder internal constructor(private val out: MutableList<LanguageOption>) {
    fun language(code: String, @StringRes label: Int, @DrawableRes flag: Int, @StringRes nativeLabel: Int = 0) {
        out += LanguageOption(code, label, flag, nativeLabel)
    }
}

sealed class OnboardingPage {
    /** Art page. [nativeKey] = placement shown under the text (null = no ad on this page). */
    data class Content(
        @DrawableRes val image: Int,
        @StringRes val title: Int,
        @StringRes val description: Int,
        val nativeKey: String? = null,
    ) : OnboardingPage()

    /** Full-screen native page. Dropped from the pager if the ad does not load. */
    data class FullNative(val nativeKey: String) : OnboardingPage()
}

class OnboardingBuilder internal constructor(private val out: MutableList<OnboardingPage>) {
    fun page(@DrawableRes image: Int, @StringRes title: Int, @StringRes description: Int, nativeKey: String? = null) {
        out += OnboardingPage.Content(image, title, description, nativeKey)
    }

    fun fullNative(nativeKey: String = AdKeys.ONB_FULL_NATIVE) {
        out += OnboardingPage.FullNative(nativeKey)
    }
}

/** Standard placement keys (same names as the Remote Config doc). */
object AdKeys {
    const val SPLASH_NATIVE = "splash_native"
    const val SPLASH_NATIVE_OLD = "splash_native_old"
    const val SPLASH_INTER = "splash_inter"
    const val SPLASH_INTER_OLD = "splash_inter_old"
    const val LFO1_NATIVE = "lfo1_native"
    const val LFO2_NATIVE = "lfo2_native"
    const val ONB1_NATIVE = "onb1_native"
    const val ONB_FULL_NATIVE = "onb_full_native"
    const val ONB4_NATIVE = "onb4_native"
    const val INTER_ONBOARD = "inter_onboard"
    const val APP_OPEN_RESUME = "app_open_resume"
    const val HOME_NATIVE = "home_native"
    const val HOME_NATIVE_SMALL = "home_native_small"
    const val INTER_GENERAL = "inter_general"
    const val INTER_REELS = "inter_reels"
    const val REWARDED_UNLOCK = "rewarded_unlock"
    const val BANNER = "banner"
    const val WELCOME_NATIVE = "welcome_native"
}
