package com.mrpc.lumora

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

fun openAppSettings(ctx: Context) {
    try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
}

/**
 * Permission needed for ONE feature. Call the returned function with what should happen once it is granted:
 * it asks the system; if the user refuses (or took the permission away in the phone settings) a dialog explains
 * why the app needs it and sends the user to the settings. The feature does not run without the permission,
 * and it continues by itself as soon as the user comes back with the permission granted.
 */
@Composable
fun rememberPermAsk(perm: String, whyRes: Int, minSdk: Int = 0): ((() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var dlg by remember { mutableStateOf(false) }
    val isOk = { Build.VERSION.SDK_INT < minSdk || ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { val p = pending; pending = null; p?.invoke() } else dlg = true
    }
    val owner = ctx.findActivity() as? LifecycleOwner
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && dlg && isOk()) { dlg = false; val p = pending; pending = null; p?.invoke() }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    if (dlg) AlertDialog(
        onDismissRequest = {},
        title = { Text(str(R.string.perm_needed)) },
        text = { Text(str(whyRes)) },
        confirmButton = { TextButton({ openAppSettings(ctx) }) { Text(str(R.string.open_settings)) } },
        dismissButton = { TextButton({ dlg = false; pending = null }) { Text(str(R.string.cancel)) } }
    )
    return { action -> if (isOk()) action() else { pending = action; launcher.launch(perm) } }
}

fun openWifiPanel(ctx: Context) {
    try {
        val i = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        try { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) {}
    }
}
fun openHotspotSettings(ctx: Context) {
    try { ctx.startActivity(Intent("android.settings.TETHER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (e: Exception) { try { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) {} }
}

/**
 * Rooms live on the local Wi-Fi / hotspot (no internet needed, no Bluetooth). Android does not let an app switch Wi-Fi on by itself,
 * so while no local network is there this card tells the user and opens the Wi-Fi panel; it disappears as soon as a network is found.
 */
@Composable
fun NetWarning(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var ok by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { ok = withContext(Dispatchers.IO) { localIps().isNotEmpty() }; delay(1500) } }
    if (ok) return
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.errorContainer).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WifiOff, null, tint = cs.onErrorContainer)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(str(R.string.net_off_t), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = cs.onErrorContainer)
                Text(str(R.string.net_off_d), fontSize = 13.sp, color = cs.onErrorContainer.copy(alpha = 0.9f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(str(R.string.net_wifi), { openWifiPanel(ctx) }, Modifier.weight(1f))
            TonalButton(str(R.string.net_hotspot), { openHotspotSettings(ctx) }, Modifier.weight(1f))
        }
    }
}
