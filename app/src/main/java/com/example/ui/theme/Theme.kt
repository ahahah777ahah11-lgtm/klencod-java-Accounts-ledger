package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.models.CardStyleOption
import com.example.models.IconStyleOption
import com.example.models.ListDensityOption
import com.example.models.SettingsEntity

enum class AccentPreset(
    val key: String,
    val labelAr: String,
    val labelEn: String,
    val darkStart: Color,
    val primaryMid: Color,
    val brightEnd: Color,
    val lightBg: Color = AppBackground,
    val lightCard: Color = PureWhite
) {
    BLUE_TURQUOISE("blue_turquoise", "الأزرق والتركواز (افتراضي)", "Blue & Turquoise (Default)", DarkBlue, PrimaryBlue, Turquoise),
    RED_WHITE("red_white", "الأحمر والأبيض", "Red & White", RedDeep, OverdueRed, RedBright),
    GREEN_WHITE("green_white", "الأخضر والأبيض", "Green & White", EmeraldDeep, PaymentGreen, EmeraldBright),
    BLACK_GOLD("black_gold", "الأسود والذهبي", "Black & Gold", BlackGoldDark, GoldAccent, GoldBright),
    ROYAL_NAVY("royal_navy", "الأزرق الملكي", "Royal Navy", RoyalNavy, PrimaryBlue, RoyalSky),
    CUSTOM("custom", "مخصص", "Custom", DarkBlue, PrimaryBlue, Turquoise);

    companion object {
        fun fromKey(key: String?): AccentPreset = entries.firstOrNull { it.key == key } ?: BLUE_TURQUOISE
    }
}

data class LedgerSemanticColors(
    val gradientStart: Color = DarkBlue,
    val gradientMid: Color = PrimaryBlue,
    val gradientEnd: Color = Turquoise,
    val success: Color = PaymentGreen,
    val successContainer: Color = PaymentGreenSoft,
    val danger: Color = OverdueRed,
    val dangerContainer: Color = OverdueRedSoft,
    val warning: Color = WarningOrange,
    val warningContainer: Color = WarningOrangeSoft,
    val balanceHighlight: Color = BalanceYellow,
    val balanceContainer: Color = BalanceYellowSoft,
    val cardBorder: Color = BorderDivider,
    val buttonColor: Color = PrimaryBlue,
    val menuColor: Color = PureWhite,
    val isDark: Boolean = false
) {
    val primaryGradient: Brush
        get() = Brush.linearGradient(listOf(gradientStart, gradientMid, gradientEnd))

    val headerGradient: Brush
        get() = Brush.horizontalGradient(listOf(gradientStart, gradientMid))
}

data class LedgerAppearance(
    val cardStyle: CardStyleOption = CardStyleOption.OUTLINED,
    val cornerRadiusDp: Int = 16,
    val listDensity: ListDensityOption = ListDensityOption.COMFORTABLE,
    val iconStyle: IconStyleOption = IconStyleOption.FILLED,
    val fontScale: Float = 1.0f
)

val LocalLedgerColors = staticCompositionLocalOf { LedgerSemanticColors() }
val LocalLedgerAppearance = staticCompositionLocalOf { LedgerAppearance() }

private fun scaledTypography(scale: Float): Typography {
    val clamped = scale.coerceIn(0.85f, 1.35f)
    if (clamped == 1.0f) return AppTypography
    fun TextStyle.scaleFont() = copy(
        fontSize = fontSize * clamped,
        lineHeight = lineHeight * clamped
    )
    return Typography(
        displayLarge = AppTypography.displayLarge.scaleFont(),
        displayMedium = AppTypography.displayMedium.scaleFont(),
        headlineLarge = AppTypography.headlineLarge.scaleFont(),
        headlineMedium = AppTypography.headlineMedium.scaleFont(),
        headlineSmall = AppTypography.headlineSmall.scaleFont(),
        titleLarge = AppTypography.titleLarge.scaleFont(),
        titleMedium = AppTypography.titleMedium.scaleFont(),
        titleSmall = AppTypography.titleSmall.scaleFont(),
        bodyLarge = AppTypography.bodyLarge.scaleFont(),
        bodyMedium = AppTypography.bodyMedium.scaleFont(),
        bodySmall = AppTypography.bodySmall.scaleFont(),
        labelLarge = AppTypography.labelLarge.scaleFont(),
        labelMedium = AppTypography.labelMedium.scaleFont(),
        labelSmall = AppTypography.labelSmall.scaleFont()
    )
}

@Composable
fun SmartLedgerTheme(
    settings: SettingsEntity,
    content: @Composable () -> Unit
) {
    val darkTheme = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val preset = AccentPreset.fromKey(settings.accentTheme)
    val isCustom = preset == AccentPreset.CUSTOM

    val primaryColor = if (isCustom) parseHexColor(settings.primaryColorHex, preset.primaryMid) else preset.primaryMid
    val secondaryColor = if (isCustom) parseHexColor(settings.secondaryColorHex, preset.brightEnd) else preset.brightEnd
    val gradStart = if (isCustom) primaryColor.copy(alpha = 0.9f) else preset.darkStart
    val debtColor = parseHexColor(settings.debtColorHex, OverdueRed)
    val payColor = parseHexColor(settings.paymentColorHex, PaymentGreen)
    val btnColor = if (isCustom) parseHexColor(settings.buttonColorHex, primaryColor) else primaryColor
    val menuBg = if (darkTheme) DarkSurface else if (isCustom) parseHexColor(settings.menuColorHex, PureWhite) else PureWhite
    val bgColor = if (darkTheme) DarkBackground else if (isCustom) parseHexColor(settings.backgroundColorHex, AppBackground) else preset.lightBg
    val cardColor = if (darkTheme) DarkSurface else if (isCustom) parseHexColor(settings.cardColorHex, PureWhite) else preset.lightCard

    val radius = settings.cornerRadiusDp.coerceIn(6, 24)
    val customShapes = Shapes(
        extraSmall = RoundedCornerShape((radius - 6).coerceAtLeast(4).dp),
        small = RoundedCornerShape((radius - 3).coerceAtLeast(6).dp),
        medium = RoundedCornerShape(radius.dp),
        large = RoundedCornerShape((radius + 2).dp),
        extraLarge = RoundedCornerShape((radius + 8).dp)
    )

    val cardStyle = runCatching { CardStyleOption.valueOf(settings.cardStyle) }.getOrDefault(CardStyleOption.OUTLINED)
    val density = runCatching { ListDensityOption.valueOf(settings.listDensity) }.getOrDefault(ListDensityOption.COMFORTABLE)
    val iconStyle = runCatching { IconStyleOption.valueOf(settings.iconStyle) }.getOrDefault(IconStyleOption.FILLED)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = secondaryColor,
            onPrimary = DarkBackground,
            primaryContainer = gradStart,
            onPrimaryContainer = PureWhite,
            secondary = primaryColor,
            onSecondary = PureWhite,
            secondaryContainer = DarkSurfaceVariant,
            onSecondaryContainer = DarkPrimaryText,
            tertiary = BalanceYellow,
            onTertiary = PrimaryText,
            background = bgColor,
            onBackground = DarkPrimaryText,
            surface = cardColor,
            onSurface = DarkPrimaryText,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = DarkSecondaryText,
            outline = DarkBorder,
            outlineVariant = DarkBorder,
            error = debtColor,
            onError = PureWhite
        )
    } else {
        lightColorScheme(
            primary = primaryColor,
            onPrimary = PureWhite,
            primaryContainer = primaryColor.copy(alpha = 0.14f),
            onPrimaryContainer = gradStart,
            secondary = secondaryColor,
            onSecondary = gradStart,
            secondaryContainer = secondaryColor.copy(alpha = 0.16f),
            onSecondaryContainer = gradStart,
            tertiary = BalanceYellow,
            onTertiary = PrimaryText,
            background = bgColor,
            onBackground = PrimaryText,
            surface = cardColor,
            onSurface = PrimaryText,
            surfaceVariant = bgColor,
            onSurfaceVariant = SecondaryText,
            outline = BorderDivider,
            outlineVariant = BorderDivider,
            error = debtColor,
            onError = PureWhite
        )
    }

    val semanticColors = if (darkTheme) {
        LedgerSemanticColors(
            gradientStart = gradStart,
            gradientMid = primaryColor,
            gradientEnd = secondaryColor,
            success = payColor,
            successContainer = payColor.copy(alpha = 0.18f),
            danger = debtColor,
            dangerContainer = debtColor.copy(alpha = 0.18f),
            warning = Color(0xFFF59E2D),
            warningContainer = Color(0xFF3A2811),
            balanceHighlight = BalanceYellow,
            balanceContainer = Color(0xFF352E14),
            cardBorder = DarkBorder,
            buttonColor = btnColor,
            menuColor = menuBg,
            isDark = true
        )
    } else {
        LedgerSemanticColors(
            gradientStart = gradStart,
            gradientMid = primaryColor,
            gradientEnd = secondaryColor,
            success = payColor,
            successContainer = payColor.copy(alpha = 0.12f),
            danger = debtColor,
            dangerContainer = debtColor.copy(alpha = 0.12f),
            warning = WarningOrange,
            warningContainer = WarningOrangeSoft,
            balanceHighlight = BalanceYellow,
            balanceContainer = BalanceYellowSoft,
            cardBorder = BorderDivider,
            buttonColor = btnColor,
            menuColor = menuBg,
            isDark = false
        )
    }

    val appearance = LedgerAppearance(
        cardStyle = cardStyle,
        cornerRadiusDp = radius,
        listDensity = density,
        iconStyle = iconStyle,
        fontScale = settings.fontScale
    )

    CompositionLocalProvider(
        LocalLedgerColors provides semanticColors,
        LocalLedgerAppearance provides appearance,
        LocalAppIcons provides appIconSetFor(iconStyle)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledTypography(settings.fontScale),
            shapes = customShapes,
            content = content
        )
    }
}

@Composable
fun SmartLedgerTheme(
    themeMode: String = "system",
    accentKey: String = AccentPreset.BLUE_TURQUOISE.key,
    content: @Composable () -> Unit
) {
    SmartLedgerTheme(
        settings = SettingsEntity(themeMode = themeMode, accentTheme = accentKey),
        content = content
    )
}
