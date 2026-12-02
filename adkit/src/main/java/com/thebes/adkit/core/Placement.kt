package com.thebes.adkit.core

import org.json.JSONObject

enum class AdFormat { NATIVE, INTERSTITIAL, REWARDED, APP_OPEN, BANNER;

    companion object {
        fun parse(value: String?): AdFormat? = when (value?.lowercase()) {
            "native" -> NATIVE
            "inter", "interstitial" -> INTERSTITIAL
            "reward", "rewarded" -> REWARDED
            "app_open", "appopen", "open" -> APP_OPEN
            "banner" -> BANNER
            else -> null
        }
    }
}

/** Visual size of a native ad. FULL is the full-screen onboarding page. */
enum class NativeStyle { SMALL, MEDIUM, LARGE, FULL;

    companion object {
        fun parse(value: String?, fallback: NativeStyle): NativeStyle = when (value?.lowercase()) {
            "small" -> SMALL
            "medium" -> MEDIUM
            "large", "big" -> LARGE
            "full", "fullscreen" -> FULL
            else -> fallback
        }
    }
}

/**
 * One ad slot in the app. Comes from Remote Config:
 *
 * ```
 * "splash_inter": { "format": "inter", "ids": ["ca-app-pub-…/…", "…"], "enabled": true,
 *                   "interval_sec": 0, "timeout_ms": 8000 }
 * ```
 * `ids` is a waterfall: tried in order until one fills.
 */
data class Placement(
    val key: String,
    val format: AdFormat,
    val ids: List<String>,
    val enabled: Boolean = true,
    val style: NativeStyle = NativeStyle.MEDIUM,
    /** Minimum seconds between two shows of this placement (full-screen formats). */
    val intervalSec: Int = 0,
    /** How long a blocking show (e.g. splash inter) may wait for the ad to load. */
    val timeoutMs: Long = 8_000,
    /** Show only on every N-th call to show (1 = every time). */
    val everyN: Int = 1,
    /** Screen this ad lives on; switched off with "adkit.screens.<screen>": false. */
    val screen: String? = null,
) {
    companion object {
        fun fromJson(key: String, o: JSONObject, defaults: Placement?): Placement? {
            val format = AdFormat.parse(o.optString("format", "")) ?: defaults?.format ?: return null
            val arr = o.optJSONArray("ids")
            val ids = buildList {
                if (arr != null) for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotEmpty()) add(id)
                }
                val single = o.optString("id", "").trim()
                if (single.isNotEmpty()) add(single)
            }
            return Placement(
                key = key,
                format = format,
                ids = ids,
                enabled = o.optBoolean("enabled", true),
                style = NativeStyle.parse(o.optString("style", ""), defaultStyle(key)),
                intervalSec = o.optInt("interval_sec", 0),
                timeoutMs = o.optLong("timeout_ms", 8_000),
                everyN = o.optInt("every_n", 1).coerceAtLeast(1),
                screen = o.optString("screen", "").ifBlank { defaults?.screen },
            )
        }

        private fun defaultStyle(key: String): NativeStyle = when {
            key.contains("full") -> NativeStyle.FULL
            key.contains("small") || key.contains("col") -> NativeStyle.SMALL
            else -> NativeStyle.MEDIUM
        }
    }
}

/** Google's published sample units, used when test mode is on. */
object TestAdUnits {
    const val APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val NATIVE = "ca-app-pub-3940256099942544/2247696110"
    const val NATIVE_VIDEO = "ca-app-pub-3940256099942544/1044960115"
    const val INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    const val REWARDED = "ca-app-pub-3940256099942544/5224354917"
    const val APP_OPEN = "ca-app-pub-3940256099942544/9257395921"
    const val BANNER = "ca-app-pub-3940256099942544/9214589741"

    /** Google Ad Manager sample units (used when the app runs on Ad Manager, not AdMob). */
    object AdManager {
        const val NATIVE = "/21775744923/example/native"
        const val INTERSTITIAL = "/21775744923/example/interstitial"
        const val REWARDED = "/21775744923/example/rewarded"
        const val APP_OPEN = "/21775744923/example/app-open"
        const val BANNER = "/21775744923/example/fixed-size-banner"
    }

    fun forFormat(format: AdFormat, adManager: Boolean): String = if (adManager) when (format) {
        AdFormat.NATIVE -> AdManager.NATIVE
        AdFormat.INTERSTITIAL -> AdManager.INTERSTITIAL
        AdFormat.REWARDED -> AdManager.REWARDED
        AdFormat.APP_OPEN -> AdManager.APP_OPEN
        AdFormat.BANNER -> AdManager.BANNER
    } else forFormat(format)

    fun forFormat(format: AdFormat): String = when (format) {
        AdFormat.NATIVE -> NATIVE
        AdFormat.INTERSTITIAL -> INTERSTITIAL
        AdFormat.REWARDED -> REWARDED
        AdFormat.APP_OPEN -> APP_OPEN
        AdFormat.BANNER -> BANNER
    }
}
