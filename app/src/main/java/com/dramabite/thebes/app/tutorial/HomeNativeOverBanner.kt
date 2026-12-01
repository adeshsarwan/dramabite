package com.dramabite.thebes.app.tutorial

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import com.ads.R as AdsR
import com.ads.feature.banner.BannerAdConfig
import com.ads.feature.nativead.NativeAdConfig
import com.ads.feature.nativead.overbanner.NativeOverBannerAdConfig
import com.ads.feature.nativead.overbanner.NativeOverBannerAdLoader
import com.ads.feature.nativead.overbanner.NativeOverBannerExpandedView
import com.dramabite.thebes.app.ads.PremiumPlanManager
import com.dramabite.thebes.app.applicationPreference.ControlPreference

/**
 * The Arrows "Native over banner" unit (ads 1.2.0-alpha05, docs/native-over-banner.md) on the
 * four main tabs: 401_home_a_native_col is the native card over the bottom navigation (EXPANDED);
 * after the chevron, 401_home_a_banner_col is the banner below the navigation (COLLAPSED).
 * The native reloads 15 s after each impression and expands the card again.
 * The unit has no kite Remote Config key, so RC home_bottom_ad = "off" turns it off.
 */
object HomeNativeOverBanner {

    private const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    private const val TEXT_SECONDARY = 0xFFB3B3B3.toInt()

    /**
     * The SDK layout draws its text dark (made for a light card). On our dark card, recolor the text
     * after every populate: headline white, everything else light grey. Only colors change; the ad's
     * content is shown as delivered. The CTA keeps its own style.
     */
    private fun keepTextLight(root: View) {
        root.viewTreeObserver.addOnGlobalLayoutListener { recolor(root) }
    }

    private fun recolor(view: View) {
        if (view.id == AdsR.id.ad_call_to_action) return
        if (view is TextView) {
            if (view.id == AdsR.id.ad_headline) {
                if (view.currentTextColor != TEXT_PRIMARY) view.setTextColor(TEXT_PRIMARY)
            } else if (isDark(view.currentTextColor)) {
                view.setTextColor(TEXT_SECONDARY)
            }
            return
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) recolor(view.getChildAt(i))
    }

    private fun isDark(color: Int): Boolean =
        (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) < 140

    private const val CTA_COLOR = 0xFFF05A1A.toInt() // DramaMunch orange
    private const val CARD_COLOR = 0xFF161616.toInt() // dark card, matches the app background

    @JvmStatic
    fun start(
        activity: ComponentActivity,
        expandedView: NativeOverBannerExpandedView,
        collapsedView: FrameLayout,
    ): NativeOverBannerAdLoader? {
        val off = "off".equals(ControlPreference.getHomeBottomAd(), ignoreCase = true)
        if (off || PremiumPlanManager.isPremiumActive(activity)) {
            expandedView.visibility = View.GONE
            collapsedView.visibility = View.GONE
            return null
        }
        val bannerId = ControlPreference.get_BannerList_Ids_List()
            ?.firstOrNull { !it.isNullOrBlank() }?.trim()
            ?: DramaBiteAdUnits.AD_401_HOME_A_BANNER_COL
        val config = NativeOverBannerAdConfig(
            expanded = NativeAdConfig(
                DramaBiteAdUnits.AD_401_HOME_A_NATIVE_COL, true, true,
                AdsR.layout.ads_custom_native_admob_media_collapsible,
            ).style {
                backgroundColor = CARD_COLOR
                ctaBackgroundColor = CTA_COLOR
                ctaTextColor = 0xFFFFFFFF.toInt()
                ctaCornerRadiusDp = 24f
            },
            collapsed = BannerAdConfig(idAds = bannerId, canShowAds = true, canReloadAds = false),
        ).apply {
            expandedAutoReloadTime = 15_000
            collapseIconTint = 0xFFFFFFFF.toInt()
            collapseIconBackgroundColor = 0x33FFFFFF
        }
        val loader = NativeOverBannerAdLoader(activity, activity, config)
            .setExpandedView(expandedView)
            .setCollapsedView(collapsedView)
        loader.requestAds()
        keepTextLight(expandedView)
        return loader
    }
}
