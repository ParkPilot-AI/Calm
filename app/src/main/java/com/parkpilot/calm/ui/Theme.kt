package com.parkpilot.calm.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Warm, low-blue and never near white: this is read at night by someone trying to fall asleep.
 * Backgrounds are true black so an OLED panel switches those pixels off.
 */
object Night {
    val Black = Color(0xFF000000)
    val Text = Color(0xFFCDB899)
    val TextSoft = Color(0xFF978876)
    val Panel = Color(0xFF14110F)
    val PanelFocused = Color(0xFF4A3724)
    val Accent = Color(0xFFD9A66C)

    val Display = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Light, color = Text)
    val Title = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Light, color = Text)
    val Body = TextStyle(fontSize = 18.sp, color = TextSoft)
    val Button = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium)
    val Small = TextStyle(fontSize = 13.sp, color = TextSoft)
}

@Composable
fun CalmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Night.Accent,
            background = Night.Black,
            surface = Night.Panel,
            onSurface = Night.Text,
            onBackground = Night.Text,
        ),
        content = content,
    )
}
