package com.mrpc.lumora

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit

private val IP_RE = Regex("\\d{1,3}(\\.\\d{1,3}){3}")

/** Western digits -> Persian digits (and "." between digits -> Persian decimal separator) when the app is Persian. */
fun localizeDigits(s: String, fa: Boolean): String {
    if (!fa || s.isEmpty()) return s
    // e-mail addresses, links and IP addresses must stay exactly as they are
    if (s.contains('@') || s.contains("://") || IP_RE.containsMatchIn(s)) return s
    val sb = StringBuilder(s.length)
    for (i in s.indices) {
        val ch = s[i]
        if (ch in '0'..'9') sb.append('۰' + (ch - '0'))
        else if (ch == '.' && i > 0 && i < s.lastIndex && s[i - 1] in '0'..'9' && s[i + 1] in '0'..'9') sb.append('٫')
        else sb.append(ch)
    }
    return sb.toString()
}

/** Persian / Arabic-Indic digits -> western digits (room codes typed on a Persian keyboard). */
fun normDigits(s: String): String {
    val sb = StringBuilder(s.length)
    for (ch in s) {
        when (ch) {
            in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
            in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

@Composable
fun isFa(): Boolean = LocalConfiguration.current.locales.get(0).language == "fa"

@Composable
fun isRtl(): Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl

/**
 * Same as Material's Text, but shows Persian digits when the app language is Persian.
 * (Declared in this package, so every plain `Text(...)` call in the app uses it.)
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current
) {
    androidx.compose.material3.Text(
        text = localizeDigits(text, isFa()), modifier = modifier, color = color, fontSize = fontSize, fontStyle = fontStyle,
        fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
        textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
        minLines = minLines, onTextLayout = onTextLayout, style = style
    )
}

/** Thin progress bar that fills from the right in Persian and from the left in English. */
@Composable
fun BarProgress(progress: Float, modifier: Modifier, color: Color, track: Color) {
    val rtl = isRtl()
    Canvas(modifier) {
        val h = size.height
        drawRoundRect(track, Offset.Zero, size, CornerRadius(h / 2f))
        val w = size.width * progress.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color, Offset(if (rtl) size.width - w else 0f, 0f), Size(w, h), CornerRadius(h / 2f))
    }
}
