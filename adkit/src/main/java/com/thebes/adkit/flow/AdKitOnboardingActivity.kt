package com.thebes.adkit.flow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thebes.adkit.AdKit
import com.thebes.adkit.R
import com.thebes.adkit.core.AdKeys
import com.thebes.adkit.core.OnboardingPage
import com.thebes.adkit.ui.AdKitMaterialTheme
import com.thebes.adkit.ui.NativeAdSlot
import com.thebes.adkit.ui.c
import kotlinx.coroutines.launch

/**
 * Onboarding pager. Content pages may carry a native under the text; a full-native page is
 * dropped if its ad does not load. "Get started" → onboarding interstitial → home.
 */
open class AdKitOnboardingActivity : ComponentActivity(), AdKitFlowScreen {

    private val pages = mutableStateListOf<OnboardingPage>()
    private val finishing = mutableStateOf(false)

    /** Runs right before home opens (mark host prefs here). */
    protected open fun onOnboardingFinished() {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pages.clear()
        // A full-screen native page is added only once its ad has loaded, so it is never empty.
        pages.addAll(AdKit.config.pages.filter { it !is OnboardingPage.FullNative || fullReady(it) })
        AdKit.config.pages.filterIsInstance<OnboardingPage.FullNative>().forEach { AdKit.preloadNative(this, it.nativeKey) }
        AdKit.preloadInter(this, AdKeys.INTER_ONBOARD)
        setContent {
            AdKitMaterialTheme(AdKit.config.theme) { Screen() }
        }
    }

    private fun fullReady(p: OnboardingPage.FullNative) =
        AdKit.canShow(p.nativeKey) && AdKit.natives.hasReady(p.nativeKey)

    /** Insert a full-native page that loaded late, if the user has not passed its spot yet. */
    private fun insertLateFullPages(currentPage: Int) {
        val all = AdKit.config.pages
        all.forEachIndexed { cfgIndex, page ->
            if (page is OnboardingPage.FullNative && page !in pages && fullReady(page)) {
                val before = all.subList(0, cfgIndex).count { it in pages }
                if (before > currentPage) pages.add(before, page)
            }
        }
    }

    private fun finishFlow() {
        if (finishing.value) return
        finishing.value = true
        AdKit.showInterWaiting(this, AdKeys.INTER_ONBOARD) {
            AdKit.flow.markOnboardingDone()
            onOnboardingFinished()
            AdKit.flow.open(this, AdKit.flow.nextAfterSplash())
        }
    }

    @Composable
    private fun Screen() {
        val theme = AdKit.config.theme
        val count = pages.size
        val pagerState = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()

        // Preload the natives of the next two pages.
        LaunchedEffect(pagerState.currentPage, count) {
            insertLateFullPages(pagerState.currentPage)
            for (i in pagerState.currentPage + 1..pagerState.currentPage + 2) {
                when (val p = pages.getOrNull(i)) {
                    is OnboardingPage.Content -> p.nativeKey?.let { AdKit.preloadNative(this@AdKitOnboardingActivity, it) }
                    is OnboardingPage.FullNative -> AdKit.preloadNative(this@AdKitOnboardingActivity, p.nativeKey)
                    null -> {}
                }
            }
        }

        val onNext: () -> Unit = {
            if (pagerState.currentPage >= pages.size - 1) finishFlow()
            else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
        }

        Box(Modifier.fillMaxSize().background(theme.background.c())) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { index ->
                when (val page = pages.getOrNull(index)) {
                    null -> {}
                    is OnboardingPage.Content -> ContentPage(page, index, count, onNext)
                    is OnboardingPage.FullNative -> FullNativePage(page, index, count, onNext) {
                        val i = pages.indexOf(page)
                        if (i >= 0) pages.removeAt(i)
                    }
                }
            }
        }
    }

    @Composable
    private fun ContentPage(page: OnboardingPage.Content, index: Int, count: Int, onNext: () -> Unit) {
        val theme = AdKit.config.theme
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Image(
                    painterResource(page.image),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.45f to Color.Transparent,
                                1f to theme.background.c(),
                            )
                        )
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(page.title),
                        color = theme.text.c(),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(page.description),
                        color = theme.textSecondary.c(),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Footer(index, count, onNext)
                }
            }
            page.nativeKey?.let { NativeAdSlot(it, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        }
    }

    @Composable
    private fun FullNativePage(page: OnboardingPage.FullNative, index: Int, count: Int, onNext: () -> Unit, onNoAd: () -> Unit) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NativeAdSlot(page.nativeKey, Modifier.fillMaxSize()) { ok -> if (!ok) onNoAd() }
            }
            Spacer(Modifier.height(12.dp))
            Footer(index, count, onNext)
        }
    }

    @Composable
    private fun Footer(index: Int, count: Int, onNext: () -> Unit) {
        val theme = AdKit.config.theme
        val last = index >= count - 1
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(count) { i ->
                    Box(
                        Modifier
                            .size(width = if (i == index) 20.dp else 8.dp, height = 8.dp)
                            .background(
                                (if (i == index) theme.pageIndicatorActive else theme.pageIndicatorInactive).c(),
                                CircleShape,
                            )
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onNext,
                enabled = !finishing.value,
                colors = ButtonDefaults.buttonColors(containerColor = theme.primary.c(), contentColor = theme.onPrimary.c()),
            ) {
                Text(
                    stringResource(if (last) R.string.adkit_get_started else R.string.adkit_next),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
