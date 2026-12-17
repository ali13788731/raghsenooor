package com.mrpc.lumora

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Phones side by side: tap a number to reserve it. Taken numbers are locked for everyone else. */
@Composable
fun SeatPicker(vm: LumoraVM) {
    val g = vm.group
    val time by frameSeconds()
    val count = g.members.size.coerceAtLeast(1)
    SectionTitle(stringResource(R.string.seat_title))
    InfoText(stringResource(R.string.seat_help))
    // always left to right: it mirrors how the audience sees the row
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (n in 1..count) {
                val owner = g.seats.indexOf(n)
                val reserved = owner >= 0 && g.picked.getOrElse(owner) { false }
                val mine = owner == g.myIndex
                val locked = reserved && !mine
                // live preview of how this position will light up in the chosen mode
                val beat = BeatState(since = time % 0.5f, bpm = 120f, energy = 0.33f)
                val f = Effects.compute(vm.show, vm.show.effect, time, beat, n - 1, count, emptyList())
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(66.dp)) {
                    Box(
                        Modifier.size(62.dp, 112.dp)
                            .background(Color.Black, RoundedCornerShape(14.dp))
                            .background(Color(f.color).copy(alpha = f.level.coerceIn(0f, 1f)), RoundedCornerShape(14.dp))
                            .border(if (mine) 3.dp else 1.dp, if (mine) MaterialTheme.colorScheme.primary else Color.Gray, RoundedCornerShape(14.dp))
                            .clickable(enabled = !locked) { g.pickSeat(if (mine && reserved) 0 else n) },
                        contentAlignment = Alignment.Center
                    ) { Text(vm.ld(n.toString()), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                    Text(
                        when {
                            mine && reserved -> stringResource(R.string.seat_mine)
                            mine -> stringResource(R.string.seat_auto)
                            locked -> g.members.getOrElse(owner) { "" }
                            else -> stringResource(R.string.seat_free)
                        }, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
