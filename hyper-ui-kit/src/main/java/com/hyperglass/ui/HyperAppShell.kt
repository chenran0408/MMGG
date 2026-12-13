package com.hyperglass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyperglass.ui.component.PagerNavigationSpringSpec
import com.hyperglass.ui.component.effect.BgEffectBackground
import com.hyperglass.ui.util.LocalAnimateBackground
import com.hyperglass.ui.theme.HyperAppTheme
import com.hyperglass.ui.theme.HyperThemeState
import com.hyperglass.ui.component.liquid.LiquidGlassNavigationBar
import com.hyperglass.ui.util.LocalOs4Ui
import com.hyperglass.ui.util.LocalPageBackdrop
import com.hyperglass.ui.util.isInDarkTheme
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.EdgeStrokes
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalHasRootPopupHost = staticCompositionLocalOf { false }

/** Set [drawBackground] to false for tabs that draw their own background with PageScaffold. */
data class HyperTab(
    val label: String,
    val icon: ImageVector,
    val drawBackground: Boolean = true,
    val content: @Composable HyperTabScope.() -> Unit,
)

class HyperTabScope internal constructor(
    val bottomPadding: Dp,
    val isBlurEnabled: Boolean,
    val isSelected: Boolean,
    val navigateTo: (Int) -> Unit,
)

internal fun validateHyperTabs(count: Int, initialPage: Int) {
    require(count in 2..4) { "HyperAppShell requires 2 to 4 tabs" }
    require(initialPage in 0 until count) { "initialPage must be a valid tab index" }
}

/** Hosts two to four tabs. Back returns to the first tab before leaving the screen. */
@Composable
fun HyperAppShell(
    tabs: List<HyperTab>,
    themeState: HyperThemeState,
    initialPage: Int = 0,
    modifier: Modifier = Modifier,
    onPageChanged: (Int) -> Unit = {},
) {
    validateHyperTabs(tabs.size, initialPage)
    HyperAppTheme(themeState) {
        HyperPager(tabs, themeState, initialPage, modifier, onPageChanged)
    }
}

@Composable
private fun HyperPager(
    tabs: List<HyperTab>,
    settings: HyperThemeState,
    initialPage: Int,
    modifier: Modifier,
    onPageChanged: (Int) -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { tabs.size })
    var selectedIndex by remember { mutableIntStateOf(pagerState.currentPage) }
    var isNavigating by remember { mutableStateOf(false) }
    var navJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope = rememberCoroutineScope()
    val items = tabs.map(HyperTab::label)
    val icons = tabs.map(HyperTab::icon)
    val isBlurEnabled = settings.isBlurEnabled
    val settledPage = pagerState.settledPage
    LaunchedEffect(settledPage) { onPageChanged(settledPage) }

    LaunchedEffect(pagerState.currentPage) {
        if (!isNavigating && selectedIndex != pagerState.currentPage) {
            selectedIndex = pagerState.currentPage
        }
    }

    val surfaceColor = MiuixTheme.colorScheme.surface
    // OS4 records this whether the blur switch is on or not: the glass bars have nothing to
    // sample otherwise, and the switch only governs the OS3 chrome. OS3 keeps the old gate,
    // where recording with blur off was a second render nobody read.
    val os4 = LocalOs4Ui.current
    val backdropActive = isBlurEnabled || os4
    val backdrop = rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }
    val navBarMode = if (!settings.isFloatingNavbar) 0 else if (!settings.isLiquidGlass) 1 else 2

    fun goToPage(index: Int) {
        require(index in tabs.indices) { "Tab index out of range: $index" }
        if (index == selectedIndex) return
        navJob?.cancel()
        selectedIndex = index
        isNavigating = true
        navJob = scope.launch {
            val myJob = coroutineContext.job
            try {
                pagerState.scroll(MutatePriority.UserInput) {
                    val layoutInfo = pagerState.layoutInfo
                    val pageSize = layoutInfo.pageSize + layoutInfo.pageSpacing
                    val currentDistanceInPages =
                        index - pagerState.currentPage - pagerState.currentPageOffsetFraction
                    val scrollPixels = currentDistanceInPages * pageSize
                    var previousValue = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = scrollPixels,
                        animationSpec = PagerNavigationSpringSpec,
                    ) { currentValue, _ ->
                        previousValue += scrollBy(currentValue - previousValue)
                    }
                }
                if (pagerState.currentPage != index) {
                    pagerState.scrollToPage(index)
                }
            } finally {
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != index) {
                        selectedIndex = pagerState.currentPage
                    }
                }
            }
        }
    }

    // Back goes to the first page before it leaves the app, the way KernelSU's does: enabled
    // only off the first page, so on the first one the system handles it as usual. Going through
    // goToPage rather than the pager directly means back and tapping the tab are the same
    // action, down to the refresh the pages do when they come to the front.
    BackHandler(enabled = selectedIndex != 0) { goToPage(0) }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            BottomNavigationBar(
                mode = if (os4) 1 else navBarMode,
                os4Glass = os4 && settings.glassNavigation,
                items = items,
                icons = icons,
                selectedIndex = selectedIndex.coerceIn(tabs.indices),
                backdrop = backdrop,
                blurActive = isBlurEnabled,
                onItemSelected = { index -> goToPage(index) },
            )
        }
    ) { globalPadding ->
        val navBarHeight = globalPadding.calculateBottomPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Gated on the setting, not just on the bar that samples it. Recording a layer
                // is a second render of everything inside it, and with blur off nothing was
                // reading this one - the bar had already switched to its opaque colour.
                .then(if (backdropActive) Modifier.layerBackdrop(backdrop) else Modifier)
                .background(surfaceColor)
        ) {
            // The fallback page for anything drawn inside the pager that records no backdrop
            // of its own (the pages under PageScaffold provide their own): its dialogs still
            // get something to sample, and the root popup host lives outside this recording,
            // so a dialog never samples itself.
            CompositionLocalProvider(
                LocalHasRootPopupHost provides true,
                LocalPageBackdrop provides backdrop.takeIf { backdropActive },
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    overscrollEffect = null,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val tab = tabs[page]
                    val active = tabBackgroundActive(LocalAnimateBackground.current, page, pagerState.currentPage)
                    Box(Modifier.fillMaxSize()) {
                        if (active && tab.drawBackground && settings.dynamicBackground) {
                            BgEffectBackground(true, Modifier.fillMaxSize(), alpha = { 0.52f }) { }
                        }
                        val tabScope = HyperTabScope(navBarHeight, isBlurEnabled, settledPage == page, ::goToPage)
                        CompositionLocalProvider(LocalAnimateBackground provides (active && !tab.drawBackground)) {
                            tab.content(tabScope)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNavigationBar(
    mode: Int,
    os4Glass: Boolean,
    items: List<String>,
    icons: List<ImageVector>,
    selectedIndex: Int,
    backdrop: LayerBackdrop?,
    blurActive: Boolean,
    onItemSelected: (Int) -> Unit,
) {
    // miuix's demo lets the floating capsule bars size themselves and leaves the standard bar to
    // its container. With four tabs the capsule bars gave each tab the width the demo shows; with
    // two it doubles it, so the capsules are given the width they had and centred instead of
    // stretched. The standard bar stays full width - it is a surface, not a capsule.
    val liquidWidth = (items.size * 74).dp + 96.dp

    // In OS4 the bar is glass, whatever the OS3 trio was set to. Those settings stay stored,
    // untouched, and come back with the OS3 interface.
    if (os4Glass) {
        BottomNavigationBarOs4(
            items = items,
            icons = icons,
            selectedIndex = selectedIndex,
            backdrop = backdrop,
            onItemSelected = onItemSelected,
        )
        return
    }

    when (mode) {
        2 -> {
            val navigationItems = remember(items, icons) {
                List(items.size) { i -> NavigationItem(items[i], icons[i]) }
            }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                LiquidGlassNavigationBar(
                    modifier = Modifier.width(liquidWidth),
                    items = navigationItems,
                    selectedIndex = selectedIndex,
                    onItemClick = onItemSelected,
                    backdrop = backdrop,
                    isBlurActive = blurActive,
                )
            }
        }

        1 -> {
            val floatingBarColor =
                if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer
            val floatingBarShape = RoundedCornerShape(FloatingToolbarDefaults.CornerRadius)
            val isDark = isInDarkTheme()
            val floatingStroke = remember(isDark) {
                if (isDark) EdgeStrokes.MiddleDark else EdgeStrokes.MiddleLight
            }
            FloatingNavigationBar(
                modifier = if (blurActive && backdrop != null) {
                    Modifier.textureBlur(
                        backdrop = backdrop,
                        shape = floatingBarShape,
                        blurRadius = 25f,
                        colors = BlurDefaults.blurColors(
                            blendColors = listOf(
                                BlendColorEntry(color = MiuixTheme.colorScheme.surfaceContainer.copy(0.4f)),
                            ),
                        ),
                    ).edgeStroke(floatingBarShape, floatingStroke)
                } else {
                    Modifier
                },
                color = floatingBarColor,
            ) {
                items.forEachIndexed { index, label ->
                    FloatingNavigationBarItem(
                        selected = selectedIndex == index,
                        onClick = { onItemSelected(index) },
                        icon = icons[index],
                        label = label,
                        enabled = true,
                    )
                }
            }
        }

        else -> {
            // The standard bar is a full-width surface under the page, not a floating capsule:
            // narrowing it left the blur and the colour only under the two tabs and the page
            // showing through on either side. It keeps its width and stretches its two tabs.
            val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .then(
                        if (blurActive && backdrop != null) {
                            Modifier.textureBlur(
                                backdrop = backdrop,
                                shape = RectangleShape,
                                blurRadius = 25f,
                                colors = BlurDefaults.blurColors(
                                    blendColors = listOf(
                                        BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(0.5f)),
                                    ),
                                ),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .background(barColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
            ) {
                NavigationBar(color = barColor) {
                    items.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedIndex == index,
                            onClick = { onItemSelected(index) },
                            icon = icons[index],
                            label = label,
                            enabled = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The OS4 bar: a floating glass capsule sampling the page behind it.
 *
 * The insets and the floating margin are the bar's own (defaultWindowInsetsPadding), so the
 * height the Scaffold hands the pages includes them and the lists stop above it. Doing that
 * here and not around it keeps one source for the gap under the content.
 */
@Composable
private fun BottomNavigationBarOs4(
    items: List<String>,
    icons: List<ImageVector>,
    selectedIndex: Int,
    backdrop: LayerBackdrop?,
    onItemSelected: (Int) -> Unit,
) {
    val glassItems = remember(items, icons) {
        List(items.size) { i ->
            GlassNavigationItem(
                icon = icons[i],
                label = items[i],
            )
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        GlassNavigationBar(
            items = glassItems,
            selectedIndex = selectedIndex,
            onSelect = onItemSelected,
            backdrop = backdrop,
            // The demo's four-tab bar: 8dp of content padding each side plus 84dp a tab.
            modifier = Modifier.width((items.size * 84).dp + 16.dp),
            style = GlassDefaults.style(isInDarkTheme()),
        )
    }
}

internal fun tabBackgroundActive(visible: Boolean, page: Int, currentPage: Int) =
    visible && page == currentPage
