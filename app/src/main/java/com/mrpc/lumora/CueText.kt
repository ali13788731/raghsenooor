package com.mrpc.lumora

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/** The name, countdown or silence timer in the middle of the show screen. */
@Composable
fun CueText(vm: LumoraVM, modifier: Modifier) {
    val tick by frameSeconds()
    // liveT is the shared show clock; reading tick makes this redraw every frame
    val text = if (tick >= 0f) Effects.cueText(vm.show, vm.liveT, vm.group.position, vm.group.members.size.coerceAtLeast(1)) else ""
    val size = if (text.length <= 2) 200 else (600 / text.length).coerceIn(36, 120)
    if (text.isNotBlank()) Text(text, modifier, color = Color.White, fontSize = size.sp, lineHeight = size.sp,
        fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
}
