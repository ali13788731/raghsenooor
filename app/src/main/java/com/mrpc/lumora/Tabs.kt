package com.mrpc.lumora

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

val LocalInTab = staticCompositionLocalOf { false }

/** Bottom menu that stays put; pages slide with a tap or a swipe. */
@Composable
fun MainTabs(vm: LumoraVM, go: (String) -> Unit) {
    val pager = rememberPagerState { 5 }
    val scope = rememberCoroutineScope()
    fun show(i: Int) { scope.launch { pager.animateScrollToPage(i) } }
    val home = { show(0) }
    BackHandler(pager.currentPage != 0) { home() }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            CompositionLocalProvider(LocalInTab provides true) {
                when (page) {
                    0 -> ModeScreen(vm, go)
                    1 -> PresetsScreen(vm, { if (it == "studio") show(2) else go(it) }, home)
                    2 -> if (vm.pro.premium) StudioScreen(vm, home) else StudioLocked(vm, home)
                    3 -> PremiumScreen(vm, home)
                    else -> SettingsScreen(vm, go, home)
                }
            }
        }
        FloatingNav(listOf(
            Icons.Rounded.Home to str(R.string.nav_home), Icons.Rounded.Star to tx("پریست", "Presets"),
            Icons.Rounded.AutoFixHigh to str(R.string.nav_studio), Icons.Rounded.WorkspacePremium to tx("پریمیوم", "Premium"),
            Icons.Rounded.Settings to str(R.string.nav_settings)
        ), pager.currentPage) { show(it) }
    }
}
