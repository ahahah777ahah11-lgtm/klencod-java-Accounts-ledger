package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Approved Palette
val DarkBlue = Color(0xFF103B59)
val PrimaryBlue = Color(0xFF087FA8)
val Turquoise = Color(0xFF00D5D9)
val PureWhite = Color(0xFFFFFFFF)
val AppBackground = Color(0xFFF2F5FA)
val PrimaryText = Color(0xFF252525)
val SecondaryText = Color(0xFF738096)
val PaymentGreen = Color(0xFF188754)
val OverdueRed = Color(0xFFC93636)
val BalanceYellow = Color(0xFFF2C94C)
val WarningOrange = Color(0xFFE58A16)
val BorderDivider = Color(0xFFE5E7EB)

// Soft Containers for Light Mode
val PrimaryBlueSoft = Color(0xFFE4F4FA)
val TurquoiseSoft = Color(0xFFE0FAFA)
val PaymentGreenSoft = Color(0xFFE6F4ED)
val OverdueRedSoft = Color(0xFFFBEAEA)
val BalanceYellowSoft = Color(0xFFFEF8E4)
val WarningOrangeSoft = Color(0xFFFCF0E1)

// Dark Mode Tokens
val DarkBackground = Color(0xFF0B1622)
val DarkSurface = Color(0xFF132233)
val DarkSurfaceVariant = Color(0xFF1A2E44)
val DarkPrimaryText = Color(0xFFF1F5F9)
val DarkSecondaryText = Color(0xFF94A3B8)
val DarkBorder = Color(0xFF263B52)

// Additional Accent Presets (Theme & Color Customization)
val RedDeep = Color(0xFF7F1D1D)
val RedBright = Color(0xFFF87171)
val EmeraldDeep = Color(0xFF0F5132)
val EmeraldBright = Color(0xFF10B981)
val BlackGoldDark = Color(0xFF111827)
val GoldAccent = Color(0xFFB45309)
val GoldBright = Color(0xFFF2C94C)
val RoyalNavy = Color(0xFF1E3A8A)
val RoyalSky = Color(0xFF0EA5E9)

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val cleaned = hex.trim().removePrefix("#")
    return try {
        when (cleaned.length) {
            6 -> {
                val rgb = cleaned.toLong(16)
                Color((0xFF000000L or rgb).toInt())
            }
            8 -> {
                val argb = cleaned.toLong(16)
                Color(argb.toInt())
            }
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

fun colorToHex(color: Color): String {
    val a = (color.alpha * 255).toInt().coerceIn(0, 255)
    val r = (color.red * 255).toInt().coerceIn(0, 255)
    val g = (color.green * 255).toInt().coerceIn(0, 255)
    val b = (color.blue * 255).toInt().coerceIn(0, 255)
    return if (a == 255) {
        String.format("#%02X%02X%02X", r, g, b)
    } else {
        String.format("#%02X%02X%02X%02X", a, r, g, b)
    }
}
