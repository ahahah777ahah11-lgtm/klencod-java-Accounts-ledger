package com.example.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.automirrored.twotone.ReceiptLong
import androidx.compose.material.icons.automirrored.twotone.Send
import androidx.compose.material.icons.automirrored.twotone.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.twotone.AccountBalance
import androidx.compose.material.icons.twotone.AccountBalanceWallet
import androidx.compose.material.icons.twotone.Assessment
import androidx.compose.material.icons.twotone.Backup
import androidx.compose.material.icons.twotone.Dashboard
import androidx.compose.material.icons.twotone.Group
import androidx.compose.material.icons.twotone.Home
import androidx.compose.material.icons.twotone.MoreHoriz
import androidx.compose.material.icons.twotone.Notifications
import androidx.compose.material.icons.twotone.Payments
import androidx.compose.material.icons.twotone.PersonAdd
import androidx.compose.material.icons.twotone.PostAdd
import androidx.compose.material.icons.twotone.Receipt
import androidx.compose.material.icons.twotone.Schedule
import androidx.compose.material.icons.twotone.Search
import androidx.compose.material.icons.twotone.Security
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material.icons.twotone.Sms
import androidx.compose.material.icons.twotone.SwapHoriz
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.models.IconStyleOption

data class AppIconSet(
    val home: ImageVector,
    val dashboard: ImageVector,
    val customers: ImageVector,
    val accounts: ImageVector,
    val debts: ImageVector,
    val payments: ImageVector,
    val messaging: ImageVector,
    val send: ImageVector,
    val reports: ImageVector,
    val transfers: ImageVector,
    val settings: ImageVector,
    val notifications: ImageVector,
    val operations: ImageVector,
    val more: ImageVector,
    val addCustomer: ImageVector,
    val invoices: ImageVector,
    val vouchers: ImageVector,
    val overdue: ImageVector,
    val backup: ImageVector,
    val trending: ImageVector,
    val search: ImageVector,
    val security: ImageVector
)

fun appIconSetFor(style: IconStyleOption): AppIconSet = when (style) {
    IconStyleOption.FILLED -> AppIconSet(
        home = Icons.Filled.Home,
        dashboard = Icons.Filled.Dashboard,
        customers = Icons.Filled.Group,
        accounts = Icons.Filled.AccountBalance,
        debts = Icons.Filled.PostAdd,
        payments = Icons.Filled.Payments,
        messaging = Icons.Filled.Sms,
        send = Icons.AutoMirrored.Filled.Send,
        reports = Icons.Filled.Assessment,
        transfers = Icons.Filled.SwapHoriz,
        settings = Icons.Filled.Settings,
        notifications = Icons.Filled.Notifications,
        operations = Icons.Filled.AccountBalanceWallet,
        more = Icons.Filled.MoreHoriz,
        addCustomer = Icons.Filled.PersonAdd,
        invoices = Icons.Filled.Receipt,
        vouchers = Icons.AutoMirrored.Filled.ReceiptLong,
        overdue = Icons.Filled.Schedule,
        backup = Icons.Filled.Backup,
        trending = Icons.AutoMirrored.Filled.TrendingUp,
        search = Icons.Filled.Search,
        security = Icons.Filled.Security
    )
    IconStyleOption.OUTLINED -> AppIconSet(
        home = Icons.Outlined.Home,
        dashboard = Icons.Outlined.Dashboard,
        customers = Icons.Outlined.Group,
        accounts = Icons.Outlined.AccountBalance,
        debts = Icons.Outlined.PostAdd,
        payments = Icons.Outlined.Payments,
        messaging = Icons.Outlined.Sms,
        send = Icons.AutoMirrored.Outlined.Send,
        reports = Icons.Outlined.Assessment,
        transfers = Icons.Outlined.SwapHoriz,
        settings = Icons.Outlined.Settings,
        notifications = Icons.Outlined.Notifications,
        operations = Icons.Outlined.AccountBalanceWallet,
        more = Icons.Outlined.MoreHoriz,
        addCustomer = Icons.Outlined.PersonAdd,
        invoices = Icons.Outlined.Receipt,
        vouchers = Icons.AutoMirrored.Outlined.ReceiptLong,
        overdue = Icons.Outlined.Schedule,
        backup = Icons.Outlined.Backup,
        trending = Icons.AutoMirrored.Outlined.TrendingUp,
        search = Icons.Outlined.Search,
        security = Icons.Outlined.Security
    )
    IconStyleOption.ROUNDED -> AppIconSet(
        home = Icons.Rounded.Home,
        dashboard = Icons.Rounded.Dashboard,
        customers = Icons.Rounded.Group,
        accounts = Icons.Rounded.AccountBalance,
        debts = Icons.Rounded.PostAdd,
        payments = Icons.Rounded.Payments,
        messaging = Icons.Rounded.Sms,
        send = Icons.AutoMirrored.Rounded.Send,
        reports = Icons.Rounded.Assessment,
        transfers = Icons.Rounded.SwapHoriz,
        settings = Icons.Rounded.Settings,
        notifications = Icons.Rounded.Notifications,
        operations = Icons.Rounded.AccountBalanceWallet,
        more = Icons.Rounded.MoreHoriz,
        addCustomer = Icons.Rounded.PersonAdd,
        invoices = Icons.Rounded.Receipt,
        vouchers = Icons.AutoMirrored.Rounded.ReceiptLong,
        overdue = Icons.Rounded.Schedule,
        backup = Icons.Rounded.Backup,
        trending = Icons.AutoMirrored.Rounded.TrendingUp,
        search = Icons.Rounded.Search,
        security = Icons.Rounded.Security
    )
    IconStyleOption.TWO_TONE -> AppIconSet(
        home = Icons.TwoTone.Home,
        dashboard = Icons.TwoTone.Dashboard,
        customers = Icons.TwoTone.Group,
        accounts = Icons.TwoTone.AccountBalance,
        debts = Icons.TwoTone.PostAdd,
        payments = Icons.TwoTone.Payments,
        messaging = Icons.TwoTone.Sms,
        send = Icons.AutoMirrored.TwoTone.Send,
        reports = Icons.TwoTone.Assessment,
        transfers = Icons.TwoTone.SwapHoriz,
        settings = Icons.TwoTone.Settings,
        notifications = Icons.TwoTone.Notifications,
        operations = Icons.TwoTone.AccountBalanceWallet,
        more = Icons.TwoTone.MoreHoriz,
        addCustomer = Icons.TwoTone.PersonAdd,
        invoices = Icons.TwoTone.Receipt,
        vouchers = Icons.AutoMirrored.TwoTone.ReceiptLong,
        overdue = Icons.TwoTone.Schedule,
        backup = Icons.TwoTone.Backup,
        trending = Icons.AutoMirrored.TwoTone.TrendingUp,
        search = Icons.TwoTone.Search,
        security = Icons.TwoTone.Security
    )
}

val LocalAppIcons = staticCompositionLocalOf { appIconSetFor(IconStyleOption.FILLED) }
