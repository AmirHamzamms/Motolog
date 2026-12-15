package com.amir.chalachal

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF14694A),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD3F0E2),
            onPrimaryContainer = Color(0xFF00210F),
            secondary = Color(0xFF4C6358),
            background = Color(0xFFF4F8F5),
            surface = Color.White,
        ),
        content = content,
    )
}
