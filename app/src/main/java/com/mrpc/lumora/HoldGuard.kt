package com.mrpc.lumora

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.abs

@Suppress("DEPRECATION")
private fun buzz(c: Context) {
    val v = c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    // alarm usage, so it still vibrates right after the screen is switched off
    v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1),
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
}

/** Watches that this phone's light can be seen: pocket or covered, face down, held low, screen off. */
@Composable
fun HoldGuard(active: Boolean) {
    if (!active) return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var covered by remember { mutableStateOf(false) }
    var tilt by remember { mutableIntStateOf(0) } // 0 fine, 1 held low, 2 face down
    var warning by remember { mutableIntStateOf(0) }
    var snoozeUntil by remember { mutableLongStateOf(0L) }

    DisposableEffect(owner) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val g = FloatArray(3) { if (it == 1) 9.8f else 0f }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (e.sensor.type == Sensor.TYPE_PROXIMITY) {
                    covered = e.values[0] < minOf(e.sensor.maximumRange, 5f)
                } else {
                    for (i in 0..2) g[i] += 0.15f * (e.values[i] - g[i])
                    tilt = if (g[2] < -7f) 2 else if (g[1] < 3.5f && abs(g[0]) < 7f) 1 else 0
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        for (type in intArrayOf(Sensor.TYPE_PROXIMITY, Sensor.TYPE_ACCELEROMETER))
            sm.getDefaultSensor(type)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        val life = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_STOP) buzz(context) }
        owner.lifecycle.addObserver(life)
        onDispose { sm.unregisterListener(listener); owner.lifecycle.removeObserver(life) }
    }

    val problem = if (covered) 3 else tilt
    LaunchedEffect(problem, snoozeUntil) {
        warning = 0
        if (problem == 0) return@LaunchedEffect
        delay(maxOf(2500L, snoozeUntil - System.currentTimeMillis())) // ignore short movements while dancing
        warning = problem
        repeat(3) { buzz(context); delay(5000) } // three reminders, then stay quiet
    }

    if (warning != 0) Box(Modifier.fillMaxSize().zIndex(10f), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp).background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(24.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(when (warning) { 3 -> R.string.guard_covered; 2 -> R.string.guard_down; else -> R.string.guard_low }),
                color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            TextButton({ snoozeUntil = System.currentTimeMillis() + 60_000 }) { Text(stringResource(R.string.guard_snooze)) }
        }
    }
}
