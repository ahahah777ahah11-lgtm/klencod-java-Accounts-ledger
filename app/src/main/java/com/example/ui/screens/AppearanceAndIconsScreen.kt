package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.CardStyleOption
import com.example.models.IconStyleOption
import com.example.models.ListDensityOption
import com.example.ui.MainViewModel
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.LocalAppIcons
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.parseHexColor
import com.example.utils.LocalAppStrings

@Composable
fun AppearanceCustomizerScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val icons = LocalAppIcons.current
    val current by vm.settings.collectAsStateWithLifecycle()

    var themeMode by remember(current) { mutableStateOf(current.themeMode) }
    var accentTheme by remember(current) { mutableStateOf(current.accentTheme) }
    var primaryHex by remember(current) { mutableStateOf(current.primaryColorHex) }
    var secondaryHex by remember(current) { mutableStateOf(current.secondaryColorHex) }
    var bgHex by remember(current) { mutableStateOf(current.backgroundColorHex) }
    var cardHex by remember(current) { mutableStateOf(current.cardColorHex) }
    var buttonHex by remember(current) { mutableStateOf(current.buttonColorHex) }
    var menuHex by remember(current) { mutableStateOf(current.menuColorHex) }
    var debtHex by remember(current) { mutableStateOf(current.debtColorHex) }
    var paymentHex by remember(current) { mutableStateOf(current.paymentColorHex) }
    var fontScale by remember(current) { mutableFloatStateOf(current.fontScale) }
    var cardStyle by remember(current) { mutableStateOf(current.cardStyle) }
    var cornerRadius by remember(current) { mutableFloatStateOf(current.cornerRadiusDp.toFloat()) }
    var listDensity by remember(current) { mutableStateOf(current.listDensity) }
    var iconStyle by remember(current) { mutableStateOf(current.iconStyle) }

    fun applyAll() {
        vm.updateSettings(
            current.copy(
                themeMode = themeMode,
                accentTheme = accentTheme,
                primaryColorHex = primaryHex.trim(),
                secondaryColorHex = secondaryHex.trim(),
                backgroundColorHex = bgHex.trim(),
                cardColorHex = cardHex.trim(),
                buttonColorHex = buttonHex.trim(),
                menuColorHex = menuHex.trim(),
                debtColorHex = debtHex.trim(),
                paymentColorHex = paymentHex.trim(),
                fontScale = fontScale,
                cardStyle = cardStyle,
                cornerRadiusDp = cornerRadius.toInt().coerceIn(6, 24),
                listDensity = listDensity,
                iconStyle = iconStyle
            )
        )
        vm.postMessage(if (strings.isArabic) "تم تطبيق وحفظ المظهر والأيقونات" else "Theme, colors & icons saved")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.appearanceCustomizer, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }

        // Live UI Preview Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "معاينة حية للتصميم" else "Live UI Preview", fontWeight = FontWeight.Bold)
                        StatusPill(iconStyle, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(
                            icons.customers, icons.accounts, icons.debts, icons.payments,
                            icons.messaging, icons.reports, icons.transfers, icons.notifications, icons.settings
                        ).forEach { vec ->
                            Icon(vec, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatusPill(strings.recordDebt, semantic.danger, semantic.dangerContainer)
                        StatusPill(strings.recordPayment, semantic.success, semantic.successContainer)
                    }
                    PrimaryActionButton(
                        text = if (strings.isArabic) "زر إجراء رئيسي" else "Sample Primary Button",
                        icon = icons.send,
                        onClick = {},
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Theme Mode & Presets
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "الوضع والقوالب الجاهزة" else "Theme Mode & Presets", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to (if (strings.isArabic) "تلقائي" else "System"), "light" to (if (strings.isArabic) "فاتح" else "Light"), "dark" to (if (strings.isArabic) "داكن" else "Dark")).forEach { (k, l) ->
                            FilterChip(selected = themeMode == k, onClick = {
                                themeMode = k
                                vm.updateSettings(current.copy(themeMode = k))
                            }, label = { Text(l) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = accentTheme == preset.key,
                                onClick = {
                                    accentTheme = preset.key
                                    vm.updateSettings(current.copy(accentTheme = preset.key))
                                },
                                label = { Text(if (strings.isArabic) preset.labelAr else preset.labelEn) },
                                modifier = Modifier.testTag("theme_preset_${preset.key}")
                            )
                        }
                    }
                }
            }
        }

        // Icon Style Customization
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "نمط الأيقونات (Customers, Accounts, Debts, SMS...)" else "Icon Pack Style Customization", fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconStyleOption.entries.forEach { style ->
                            FilterChip(
                                selected = iconStyle == style.name,
                                onClick = {
                                    iconStyle = style.name
                                    vm.updateSettings(current.copy(iconStyle = style.name))
                                },
                                label = { Text(style.name) },
                                modifier = Modifier.testTag("icon_style_${style.name}")
                            )
                        }
                    }
                }
            }
        }

        // Custom Colors Hex Editor (activates Custom preset)
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "الألوان المخصصة (تُطبق عند اختيار القالب المخصص)" else "Custom Hex Colors (Custom Preset)", fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("#087FA8", "#103B59", "#C93636", "#188754", "#B45309", "#6D28D9").forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex, Color.Blue))
                                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable {
                                        accentTheme = AccentPreset.CUSTOM.key
                                        primaryHex = hex
                                        buttonHex = hex
                                    }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(primaryHex, { primaryHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Primary") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(secondaryHex, { secondaryHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Secondary") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(bgHex, { bgHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Background") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(cardHex, { cardHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Card") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(buttonHex, { buttonHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Buttons") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(menuHex, { menuHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Menus") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(debtHex, { debtHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Debt Red") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(paymentHex, { paymentHex = it; accentTheme = AccentPreset.CUSTOM.key }, label = { Text("Payment Green") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Font Scale, Card Style, Corner Radius, List Density
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "الخطوط والبطاقات والكثافة" else "Typography, Cards & Density", fontWeight = FontWeight.Bold)
                    Text("${if (strings.isArabic) "حجم الخط" else "Font Scale"}: ${String.format(Locale.US, "%.2f", fontScale)}x")
                    Slider(value = fontScale, onValueChange = { fontScale = it }, valueRange = 0.85f..1.30f)

                    Text("${if (strings.isArabic) "انحناء الحواف" else "Corner Radius"}: ${cornerRadius.toInt()} dp")
                    Slider(value = cornerRadius, onValueChange = { cornerRadius = it }, valueRange = 6f..24f)

                    Text(if (strings.isArabic) "نمط البطاقات" else "Card Style", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardStyleOption.entries.forEach { st ->
                            FilterChip(selected = cardStyle == st.name, onClick = { cardStyle = st.name }, label = { Text(st.name) })
                        }
                    }

                    Text(if (strings.isArabic) "كثافة القوائم" else "List Density", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ListDensityOption.entries.forEach { dn ->
                            FilterChip(selected = listDensity == dn.name, onClick = { listDensity = dn.name }, label = { Text(dn.name) })
                        }
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryActionButton(
                    text = strings.save,
                    onClick = { applyAll() },
                    modifier = Modifier.weight(1f).testTag("save_appearance_button")
                )
                SecondaryActionButton(
                    text = if (strings.isArabic) "استعادة الافتراضي" else "Restore Defaults",
                    onClick = { vm.restoreAppearanceDefaults() },
                    modifier = Modifier.weight(1f).testTag("restore_appearance_defaults_button")
                )
            }
        }
    }
}
