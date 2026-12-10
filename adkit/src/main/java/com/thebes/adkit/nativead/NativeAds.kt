package com.thebes.adkit.nativead

import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import com.thebes.adkit.AdKit
import com.thebes.adkit.R
import com.thebes.adkit.core.AdFormat
import com.thebes.adkit.core.AdKitTheme
import com.thebes.adkit.core.NativeStyle

/** Native cache per placement (waterfall load) + one shared renderer for every style. */
internal class NativeAds {

    private class Slot {
        val ready = ArrayDeque<Pair<NativeAd, Long>>()
        var loading = false
        val waiters = mutableListOf<() -> Unit>()
    }

    private val tag = "AdKitNative"
    private val slots = HashMap<String, Slot>()
    private val ttlMs = 3_600_000L

    private fun slot(key: String) = slots.getOrPut(key) { Slot() }

    fun preload(context: Context, key: String) {
        AdKit.main.post { preloadInternal(context.applicationContext, key) }
    }

    fun hasReady(key: String): Boolean {
        val s = slots[key] ?: return false
        dropExpired(s)
        return s.ready.isNotEmpty()
    }

    private fun dropExpired(s: Slot) {
        val now = SystemClock.elapsedRealtime()
        while (s.ready.isNotEmpty() && now - s.ready.first().second > ttlMs) {
            s.ready.removeFirst().first.destroy()
        }
    }

    private fun preloadInternal(context: Context, key: String) {
        if (!AdKit.canShow(key)) return
        val s = slot(key)
        if (s.loading || hasReady(key)) return
        s.loading = true
        AdKit.event("adkit_request", "placement" to key, "format" to "native")
        loadAt(context, key, AdKit.ids(key), 0)
    }

    private fun loadAt(context: Context, key: String, ids: List<String>, index: Int) {
        val s = slot(key)
        if (index >= ids.size) {
            s.loading = false
            Log.d(tag, "$key: no fill")
            AdKit.event("adkit_no_fill", "placement" to key)
            flush(s)
            return
        }
        val id = ids[index]
        val options = NativeAdOptions.Builder()
            .setMediaAspectRatio(NativeAdOptions.NATIVE_MEDIA_ASPECT_RATIO_ANY)
            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
            .build()
        AdLoader.Builder(context, id)
            .forNativeAd { ad ->
                ad.setOnPaidEventListener { AdKit.reportPaid(key, AdFormat.NATIVE, id, it) }
                s.ready.addLast(ad to SystemClock.elapsedRealtime())
                s.loading = false
                Log.d(tag, "$key: loaded ${id.takeLast(10)}")
                AdKit.event("adkit_loaded", "placement" to key)
                flush(s)
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(e: LoadAdError) {
                    Log.d(tag, "$key: ${id.takeLast(10)} failed ${e.code} ${e.message}")
                    loadAt(context, key, ids, index + 1)
                }

                override fun onAdClicked() {
                    AdKit.event("adkit_click", "placement" to key)
                    AdKit.appOpen.suppressOnce()
                }

                override fun onAdImpression() {
                    AdKit.event("adkit_show", "placement" to key)
                }
            })
            .withNativeAdOptions(options)
            .build()
            .loadAd(AdKit.request(id))
    }

    private fun flush(s: Slot) {
        val list = s.waiters.toList()
        s.waiters.clear()
        list.forEach { it() }
    }

    private fun take(key: String): NativeAd? {
        val s = slots[key] ?: return null
        dropExpired(s)
        return s.ready.removeFirstOrNull()?.first
    }

    fun show(activity: Activity, key: String, container: ViewGroup, onResult: (Boolean) -> Unit) {
        AdKit.main.post {
            if (!AdKit.canShow(key)) {
                hide(container)
                onResult(false)
                return@post
            }
            val ad = take(key)
            if (ad != null) {
                render(activity, key, ad, container)
                onResult(true)
                return@post
            }
            preloadInternal(activity.applicationContext, key)
            slot(key).waiters += {
                val next = take(key)
                when {
                    activity.isFinishing || activity.isDestroyed -> next?.destroy()
                    next != null -> {
                        render(activity, key, next, container)
                        onResult(true)
                    }
                    else -> {
                        hide(container)
                        onResult(false)
                    }
                }
            }
        }
    }

    private fun hide(container: ViewGroup) {
        destroyIn(container)
        container.removeAllViews()
        container.visibility = View.GONE
    }

    private fun destroyIn(container: ViewGroup) {
        (container.getTag(R.id.adkit_tag_ad) as? NativeAd)?.destroy()
        container.setTag(R.id.adkit_tag_ad, null)
    }

    private fun render(activity: Activity, key: String, ad: NativeAd, container: ViewGroup) {
        val style = AdKit.placement(key)?.style ?: NativeStyle.MEDIUM
        val view = NativeRenderer.inflate(activity, style)
        NativeRenderer.bind(view, ad, AdKit.config.theme)
        destroyIn(container)
        // Same guard for host containers (XML / RecyclerView): an ad must never hold focus.
        container.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        container.removeAllViews()
        container.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            if (style == NativeStyle.FULL) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT))
        container.visibility = View.VISIBLE
        container.setTag(R.id.adkit_tag_ad, ad)
        (activity as? LifecycleOwner)?.lifecycle?.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                ad.destroy()
            }
        })
    }
}

/** Inflates and fills the AdKit native layouts. Public so host lists can render a [NativeAd] themselves. */
object NativeRenderer {

    @JvmStatic
    fun inflate(context: Context, style: NativeStyle): NativeAdView {
        val layout = when (style) {
            NativeStyle.SMALL -> R.layout.adkit_native_small
            NativeStyle.MEDIUM -> R.layout.adkit_native_medium
            NativeStyle.LARGE -> R.layout.adkit_native_large
            NativeStyle.FULL -> R.layout.adkit_native_full
        }
        return LayoutInflater.from(context).inflate(layout, null, false) as NativeAdView
    }

    @JvmStatic
    fun bind(view: NativeAdView, ad: NativeAd, theme: AdKitTheme) {
        val ctx = view.context
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics)

        view.background = GradientDrawable().apply {
            setColor(theme.nativeBackground)
            cornerRadius = dp(12f)
        }

        val headline = view.findViewById<TextView>(R.id.adkit_headline)
        val body = view.findViewById<TextView>(R.id.adkit_body)
        val icon = view.findViewById<ImageView>(R.id.adkit_icon)
        val cta = view.findViewById<TextView>(R.id.adkit_cta)
        val badge = view.findViewById<TextView>(R.id.adkit_badge)
        val media: MediaView? = view.findViewById(R.id.adkit_media)

        headline.text = ad.headline
        headline.setTextColor(theme.nativeText)
        view.headlineView = headline

        badge.setTextColor(theme.nativeOnBadge)
        badge.background = GradientDrawable().apply {
            setColor(theme.nativeBadge)
            cornerRadius = dp(4f)
        }

        if (ad.body.isNullOrBlank()) {
            body.visibility = View.GONE
        } else {
            body.text = ad.body
            body.setTextColor(theme.nativeTextSecondary)
            body.visibility = View.VISIBLE
            view.bodyView = body
        }

        val iconImage = ad.icon
        if (iconImage == null) {
            icon.visibility = View.GONE
        } else {
            icon.setImageDrawable(iconImage.drawable)
            icon.visibility = View.VISIBLE
            view.iconView = icon
        }

        if (ad.callToAction.isNullOrBlank()) {
            cta.visibility = View.INVISIBLE
        } else {
            cta.text = ad.callToAction
            cta.setTextColor(theme.nativeOnCta)
            cta.background = GradientDrawable().apply {
                setColor(theme.nativeCta)
                cornerRadius = dp(10f)
            }
            cta.backgroundTintList = null
            cta.visibility = View.VISIBLE
            view.callToActionView = cta
        }

        if (media != null) {
            val content = ad.mediaContent
            if (content != null) {
                media.mediaContent = content
                media.setImageScaleType(ImageView.ScaleType.CENTER_CROP)
                view.mediaView = media
            } else {
                media.visibility = View.GONE
            }
        }

        view.setNativeAd(ad)
    }
}
