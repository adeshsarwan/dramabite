package com.dramabite.thebes.app.tutorial

import android.view.View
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

    private const val CTA_COLOR = 0xFFF05A1A.toInt() // DramaMunch orange
    private const val CARD_COLOR = 0xFFFFFFFF.toInt()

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
        }
        val loader = NativeOverBannerAdLoader(activity, activity, config)
            .setExpandedView(expandedView)
            .setCollapsedView(collapsedView)
        loader.requestAds()
        return loader
    }
}
