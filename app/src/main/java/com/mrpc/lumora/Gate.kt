package com.mrpc.lumora

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

@Composable
private fun Blocker(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}
            .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content
    )
}

/** Covers the whole app while any required permission is missing. */
@Composable
fun PermissionGate(vm: LumoraVM, active: Boolean) {
    if (!active) return
    val ctx = LocalContext.current
    fun missingNow() = neededPermissions().filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
    var missing by remember { mutableStateOf(missingNow()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { missing = missingNow() }
    LaunchedEffect(Unit) { while (true) { missing = missingNow(); delay(700) } }
    if (missing.isEmpty()) return
    LaunchedEffect(Unit) { vm.stop(); vm.stopPreview() }
    BackHandler {}
    Blocker {
        Text(str(R.string.perm_needed), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        missing.map {
            when {
                it.endsWith("RECORD_AUDIO") -> R.string.perm_mic to R.string.perm_mic_d
                it.endsWith("CAMERA") -> R.string.perm_cam to R.string.perm_cam_d
                it.endsWith("POST_NOTIFICATIONS") -> R.string.perm_notif to R.string.perm_notif_d
                it.contains("BLUETOOTH") || it.endsWith("LOCATION") -> R.string.perm_bt to R.string.perm_bt_d
                else -> R.string.perm_audio to R.string.perm_audio_d
            }
        }.distinct().forEach { (t, d) ->
            Column(Modifier.fillMaxWidth()) { Text(str(t), fontWeight = FontWeight.Bold); Text(str(d), fontSize = 13.sp) }
        }
        PrimaryButton(str(R.string.perm_again), { launcher.launch(missing.toTypedArray()) }, Modifier.fillMaxWidth())
        TonalButton(str(R.string.open_settings), { openAppSettings(ctx) }, Modifier.fillMaxWidth())
    }
}

/** A guest sees the room only after the shared song is downloaded and analysed. */
@Composable
fun JoinGate(vm: LumoraVM) {
    val g = vm.group
    if (g.role != GroupRole.CLIENT || g.fileState == 0 || vm.running) return
    val m = vm.music
    if (g.fileState == 2 && m.analysis != null) return
    val failed = g.fileState == 3 || m.failed
    BackHandler { g.leave() }
    Blocker {
        Spacer(Modifier.height(80.dp))
        if (!failed) CircularProgressIndicator()
        val p = if (g.fileState == 1) g.fileProgress else m.progress
        Text(str(if (failed) R.string.analyze_fail else R.string.join_preparing), fontWeight = FontWeight.Bold)
        if (!failed) Text("${(p * 100).toInt()}%")
        TonalButton(str(R.string.leave), { g.leave() }, Modifier.fillMaxWidth())
    }
}

/** Free users sign in to Bazaar once, so the trial belongs to the account and not to the installation. */
@Composable
fun TrialGate(vm: LumoraVM, active: Boolean, back: () -> Unit) {
    val p = vm.pro
    if (!active || p.premium || p.bound) return
    val act = LocalContext.current as androidx.activity.ComponentActivity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { p.refresh(act) }
    LaunchedEffect(Unit) { p.refresh(act) }
    val leave = { vm.group.leave(); back() }
    BackHandler { leave() }
    Blocker {
        Spacer(Modifier.height(80.dp))
        Text(tx("ورود با حساب بازار", "Sign in with Bazaar"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(tx("برای ساختن یا ورود به اتاق رایگان یک بار با کافه‌بازار وارد شوید. اینترنت لازم است.", "Sign in once to use the free trial. Internet is required."))
        PrimaryButton(tx("ورود", "Sign in"), { p.signInIntent()?.let { runCatching { launcher.launch(it) } } ?: p.refresh(act) }, Modifier.fillMaxWidth())
        TonalButton(tx("تلاش دوباره", "Retry"), { p.refresh(act) }, Modifier.fillMaxWidth())
        TonalButton(tx("بازیابی خرید", "Restore purchase"), { p.restore() }, Modifier.fillMaxWidth())
        TonalButton(tx("بازگشت", "Back"), { leave() }, Modifier.fillMaxWidth())
        if (p.message.isNotEmpty()) Text(p.message, fontSize = 13.sp)
    }
}
