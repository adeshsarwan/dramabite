package com.dramabite.thebes.app.tutorial

import android.app.Application
import android.os.Bundle
import com.dramabite.thebes.app.R
import com.dramabite.thebes.app.activity.full_reels.ReelsShowActivity
import com.dramabite.thebes.app.activity.login.LoginMainActivity
import com.dramabite.thebes.app.activity.login.OtpReceiveScreen
import com.dramabite.thebes.app.activity.main.activity.HomeScreenActivity
import com.dramabite.thebes.app.activity.main.activity.SplashScreenActivity
import com.dramabite.thebes.app.activity.premium.ConsumptionRewardScreen
import com.dramabite.thebes.app.activity.search.SearchSeriesActivity
import com.dramabite.thebes.app.activity.setting.GiftsActivity
import com.dramabite.thebes.app.activity.setting.MyWalletActivity
import com.dramabite.thebes.app.activity.setting.SettingAppActivity
import com.thebes.adkit.flow.AdKitWelcomeBackActivity
import com.dramabite.thebes.app.activity.premium.PremiumActivity
import com.dramabite.thebes.app.activity.premium.PremiumMemberActivity
import com.dramabite.thebes.app.activity.premium.TopUpActivity
import com.dramabite.thebes.app.ads.PremiumPlanManager
import com.google.firebase.analytics.FirebaseAnalytics
import com.thebes.adkit.AdKit
import com.thebes.adkit.core.AdFormat
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.core.NativeStyle

/**
 * In-house ads (AdKit) — replaces The Arrows AdSdk + TutorialSdk for this app.
 * Ad unit IDs are NOT in code: they come from Remote Config "adkit.placements"
 * (bundled default: assets/remote_config.json). Test mode fills Google sample units.
 */
object AdKitBootstrap {

    @JvmStatic
    fun init(app: Application) {
        AdKit.init(app) {
            homeActivity = HomeScreenActivity::class.java
            splashActivity = AppSplashActivity::class.java
            languageActivity = AppLanguageActivity::class.java
            onboardingActivity = AppOnboardingActivity::class.java

            appOpenExcluded += ReelsShowActivity::class.java
            appOpenExcluded += PremiumActivity::class.java
            appOpenExcluded += PremiumMemberActivity::class.java
            appOpenExcluded += TopUpActivity::class.java
            appOpenExcluded += LoginMainActivity::class.java
            appOpenExcluded += OtpReceiveScreen::class.java

            fullScreenCooldownSec = 20
            adManager = true // Shreyansh's units are Google Ad Manager (/23353868385/...)

            // Default placements (ids empty → filled by RC, or by test mode).
            placement(AdKeys.SPLASH_NATIVE, AdFormat.NATIVE, style = NativeStyle.MEDIUM, screen = "splash")
            placement(AdKeys.SPLASH_NATIVE_OLD, AdFormat.NATIVE, style = NativeStyle.MEDIUM, screen = "splash")
            placement(AdKeys.SPLASH_INTER, AdFormat.INTERSTITIAL, timeoutMs = 5_000, screen = "splash")
            placement(AdKeys.SPLASH_INTER_OLD, AdFormat.INTERSTITIAL, timeoutMs = 4_000, screen = "splash")
            placement(AdKeys.LFO1_NATIVE, AdFormat.NATIVE, style = NativeStyle.MEDIUM, screen = "language")
            placement(AdKeys.LFO2_NATIVE, AdFormat.NATIVE, style = NativeStyle.MEDIUM, screen = "language")
            placement(AdKeys.ONB1_NATIVE, AdFormat.NATIVE, style = NativeStyle.SMALL, screen = "onboarding")
            placement(AdKeys.ONB_FULL_NATIVE, AdFormat.NATIVE, style = NativeStyle.FULL, screen = "onboarding")
            placement(AdKeys.ONB4_NATIVE, AdFormat.NATIVE, style = NativeStyle.SMALL, screen = "onboarding")
            placement(AdKeys.INTER_ONBOARD, AdFormat.INTERSTITIAL, timeoutMs = 5_000, screen = "onboarding")
            placement(AdKeys.APP_OPEN_RESUME, AdFormat.APP_OPEN, intervalSec = 60)

            placement(AdKeys.HOME_NATIVE, AdFormat.NATIVE, style = NativeStyle.MEDIUM, screen = "home")
            placement(AdKeys.HOME_NATIVE_SMALL, AdFormat.NATIVE, style = NativeStyle.SMALL, screen = "home")
            placement(AdKeys.INTER_GENERAL, AdFormat.INTERSTITIAL, screen = "home")
            placement(AdKeys.INTER_REELS, AdFormat.INTERSTITIAL, screen = "player")
            placement(AdKeys.REWARDED_UNLOCK, AdFormat.REWARDED, timeoutMs = 10_000, screen = "player")
            placement(AdKeys.BANNER, AdFormat.BANNER, screen = "home")
            placement(AdKeys.WELCOME_NATIVE, AdFormat.NATIVE, style = NativeStyle.LARGE, screen = "welcome_back")

            // Screen names for Remote Config "adkit.screens" and "adkit.app_open.excluded_screens".
            screen("splash", AppSplashActivity::class.java, SplashScreenActivity::class.java)
            screen("language", AppLanguageActivity::class.java)
            screen("onboarding", AppOnboardingActivity::class.java)
            screen("home", HomeScreenActivity::class.java)
            screen("player", ReelsShowActivity::class.java)
            screen("search", SearchSeriesActivity::class.java)
            screen("premium", PremiumActivity::class.java, PremiumMemberActivity::class.java, TopUpActivity::class.java, ConsumptionRewardScreen::class.java)
            screen("settings", SettingAppActivity::class.java, MyWalletActivity::class.java, GiftsActivity::class.java)
            screen("login", LoginMainActivity::class.java, OtpReceiveScreen::class.java)
            screen("welcome_back", AdKitWelcomeBackActivity::class.java)

            appOpen.excludedScreens += listOf("player", "premium", "login")

            theme {
                val brand = hex("#8E5CF7")
                primary = brand
                background = hex("#10083A")
                rowBackground = hex("#241C3D")
                rowSelectedBackground = hex("#33265A")
                nativeBackground = hex("#1A1240")
                nativeCta = brand
                pageIndicatorActive = brand
            }

            splash(R.drawable.icon_round, R.string.app_name)

            languages {
                language("en", R.string.english, R.drawable.flag_us)
                language("hi", R.string.hindi, R.drawable.flag_in, R.string.lang_hindi_native)
                language("es", R.string.spanish, R.drawable.flag_es, R.string.lang_spanish_native)
                language("pt", R.string.portuguese, R.drawable.flag_br, R.string.lang_portuguese_native)
                language("fr", R.string.french, R.drawable.flag_fr, R.string.lang_french_native)
                language("de", R.string.german, R.drawable.flag_de, R.string.lang_german_native)
                language("ru", R.string.russian, R.drawable.flag_ru, R.string.lang_russian_native)
                language("ko", R.string.korean, R.drawable.flag_kr, R.string.lang_korean_native)
                language("ja", R.string.japanese, R.drawable.flag_jp, R.string.lang_japanese_native)
                language("it", R.string.italian, R.drawable.flag_it, R.string.lang_italian_native)
                language("zh", R.string.chinese, R.drawable.flag_cn, R.string.lang_chinese_native)
            }

            // Same art as DramaSip. Pages 1 and 4 share the screen with a small native.
            onboarding {
                page(R.drawable.tutorial_onboarding_page_1, R.string.tutorial_onb_title_1, R.string.tutorial_onb_desc_1, AdKeys.ONB1_NATIVE)
                page(R.drawable.tutorial_onboarding_page_2, R.string.tutorial_onb_title_2, R.string.tutorial_onb_desc_2)
                page(R.drawable.tutorial_onboarding_page_3, R.string.tutorial_onb_title_3, R.string.tutorial_onb_desc_3)
                fullNative(AdKeys.ONB_FULL_NATIVE)
                page(R.drawable.tutorial_onboarding_page_4, R.string.tutorial_onb_title_4, R.string.tutorial_onb_desc_4, AdKeys.ONB4_NATIVE)
            }
        }

        val analytics = FirebaseAnalytics.getInstance(app)
        AdKit.isPremium = { PremiumPlanManager.isPremiumActive(app) }
        AdKit.onPaid = { paid ->
            analytics.logEvent(FirebaseAnalytics.Event.AD_IMPRESSION, Bundle().apply {
                putString(FirebaseAnalytics.Param.AD_PLATFORM, "admob")
                putString(FirebaseAnalytics.Param.AD_FORMAT, paid.format)
                putString(FirebaseAnalytics.Param.AD_UNIT_NAME, paid.placement)
                putString(FirebaseAnalytics.Param.CURRENCY, paid.currency)
                putDouble(FirebaseAnalytics.Param.VALUE, paid.value)
            })
        }
        AdKit.onEvent = { name, params ->
            analytics.logEvent(name, Bundle().apply {
                params.forEach { (k, v) ->
                    when (v) {
                        is Int -> putLong(k, v.toLong())
                        is Long -> putLong(k, v)
                        is Double -> putDouble(k, v)
                        is Boolean -> putLong(k, if (v) 1L else 0L)
                        null -> {}
                        else -> putString(k, v.toString())
                    }
                }
            })
        }
    }
}
