package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.CurrencyEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.ProductEntity
import com.example.ui.MainViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun ProductsScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val products by vm.products.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var editingId by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var costText by remember { mutableStateOf("") }
    var sellText by remember { mutableStateOf("") }
    var stockText by remember { mutableStateOf("0") }
    var minStockText by remember { mutableStateOf("5") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.products, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(if (strings.isArabic) "اسم المنتج *" else "Product Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(sku, { sku = it }, label = { Text("SKU") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(category, { category = it }, label = { Text(strings.category) }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(costText, { costText = it }, label = { Text(if (strings.isArabic) "التكلفة" else "Cost") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(sellText, { sellText = it }, label = { Text(if (strings.isArabic) "سعر البيع" else "Sell Price") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(stockText, { stockText = it }, label = { Text(if (strings.isArabic) "الرصيد الافتتاحي" else "Initial Stock") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(minStockText, { minStockText = it }, label = { Text(if (strings.isArabic) "حد التنبيه" else "Low Alert") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    PrimaryActionButton(
                        text = strings.save,
                        icon = Icons.Default.Add,
                        onClick = {
                            if (name.isBlank()) {
                                vm.postMessage(if (strings.isArabic) "أدخل اسم المنتج" else "Enter product name")
                            } else {
                                vm.saveProduct(
                                    ProductEntity(
                                        id = editingId ?: 0L,
                                        sku = sku.trim(),
                                        name = name.trim(),
                                        category = category.trim(),
                                        costPrice = Formatters.parseAmount(costText) ?: 0.0,
                                        sellPrice = Formatters.parseAmount(sellText) ?: 0.0,
                                        stockQuantity = Formatters.parseAmount(stockText) ?: 0.0,
                                        minStockAlert = Formatters.parseAmount(minStockText) ?: 5.0
                                    )
                                )
                                editingId = null; name = ""; sku = ""; costText = ""; sellText = ""; stockText = "0"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        if (products.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(products, key = { it.id }) { p ->
                LedgerCard(onClick = {
                    editingId = p.id; name = p.name; sku = p.sku; category = p.category
                    costText = p.costPrice.toString(); sellText = p.sellPrice.toString()
                    stockText = p.stockQuantity.toString(); minStockText = p.minStockAlert.toString()
                }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Text("SKU: ${p.sku.ifBlank { "—" }} • ${p.category}", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatAmount(p.sellPrice, currency), fontWeight = FontWeight.Bold)
                            Text("${if (strings.isArabic) "الكمية" else "Stock"}: ${p.stockQuantity}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InventoryScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val products by vm.products.collectAsStateWithLifecycle()
    val movements by vm.inventoryMovements.collectAsStateWithLifecycle()

    var selectedProductId by remember(products) { mutableStateOf(products.firstOrNull()?.id) }
    var moveType by remember { mutableStateOf("IN") }
    var qtyText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.inventory, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        if (products.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, if (strings.isArabic) "أضف منتجات أولاً من شاشة المنتجات" else "Add products first in Product Management") }
        } else {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (strings.isArabic) "تحديث كمية المخزون" else "Adjust Stock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            products.forEach { p ->
                                FilterChip(
                                    selected = selectedProductId == p.id,
                                    onClick = { selectedProductId = p.id },
                                    label = { Text("${p.name} (${p.stockQuantity})") }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = moveType == "IN", onClick = { moveType = "IN" }, label = { Text(if (strings.isArabic) "توريد (+)" else "Stock In") })
                            FilterChip(selected = moveType == "OUT", onClick = { moveType = "OUT" }, label = { Text(if (strings.isArabic) "صرف (-)" else "Stock Out") })
                            FilterChip(selected = moveType == "ADJUSTMENT", onClick = { moveType = "ADJUSTMENT" }, label = { Text(if (strings.isArabic) "جرد (=)" else "Set Qty") })
                        }
                        OutlinedTextField(qtyText, { qtyText = it }, label = { Text(if (strings.isArabic) "الكمية" else "Quantity") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(reason, { reason = it }, label = { Text(strings.description) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        PrimaryActionButton(
                            text = strings.confirm,
                            onClick = {
                                val pid = selectedProductId
                                val q = Formatters.parseAmount(qtyText)
                                if (pid != null && q != null && q > 0) {
                                    vm.adjustInventory(pid, moveType, q, 0.0, reason)
                                    qtyText = ""; reason = ""
                                } else {
                                    vm.postMessage(if (strings.isArabic) "أدخل كمية صحيحة" else "Enter valid quantity")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item { Text(if (strings.isArabic) "أرصدة المخزون" else "Stock Levels", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(products, key = { it.id }) { p ->
                val isLow = p.stockQuantity <= p.minStockAlert
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Text("${if (strings.isArabic) "الحد الأدنى" else "Min"}: ${p.minStockAlert}", style = MaterialTheme.typography.bodySmall)
                        }
                        StatusPill(
                            text = "${p.stockQuantity} ${p.unit}",
                            textColor = if (isLow) semantic.danger else semantic.success,
                            backgroundColor = if (isLow) semantic.dangerContainer else semantic.successContainer
                        )
                    }
                }
            }
            if (movements.isNotEmpty()) {
                item { Text(if (strings.isArabic) "حركات المخزون" else "Inventory Movements", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(movements.take(20), key = { it.id }) { m ->
                    val pName = products.firstOrNull { it.id == m.productId }?.name ?: "#${m.productId}"
                    LedgerCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("$pName (${m.type})", fontWeight = FontWeight.Bold)
                                Text("${m.reason} • ${Formatters.formatDate(m.dateMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${m.quantity}", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CurrenciesScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val currencies by vm.currencies.collectAsStateWithLifecycle()

    var code by remember { mutableStateOf("") }
    var nameAr by remember { mutableStateOf("") }
    var nameEn by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    var rateText by remember { mutableStateOf("1.0") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.currencies, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(code, { code = it }, label = { Text("Code (e.g. USD)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(symbol, { symbol = it }, label = { Text("Symbol ($)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(nameAr, { nameAr = it }, label = { Text("الاسم بالعربية") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(nameEn, { nameEn = it }, label = { Text("English Name") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(rateText, { rateText = it }, label = { Text(if (strings.isArabic) "سعر الصرف" else "Exchange Rate") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    PrimaryActionButton(
                        text = strings.save,
                        icon = Icons.Default.Add,
                        onClick = {
                            if (code.isBlank() || symbol.isBlank()) {
                                vm.postMessage(if (strings.isArabic) "أدخل رمز العملة" else "Enter code and symbol")
                            } else {
                                vm.saveCurrency(
                                    CurrencyEntity(
                                        code = code.uppercase().trim(),
                                        nameAr = nameAr.ifBlank { code.uppercase() },
                                        nameEn = nameEn.ifBlank { code.uppercase() },
                                        symbol = symbol.trim(),
                                        exchangeRateToBase = Formatters.parseAmount(rateText) ?: 1.0
                                    )
                                )
                                code = ""; nameAr = ""; nameEn = ""; symbol = ""; rateText = "1.0"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        items(currencies, key = { it.id }) { cur ->
            LedgerCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("${cur.code} (${cur.symbol}) • ${if (strings.isArabic) cur.nameAr else cur.nameEn}", fontWeight = FontWeight.Bold)
                        Text("${if (strings.isArabic) "سعر الصرف" else "Rate"}: ${cur.exchangeRateToBase}", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (cur.isBase) {
                            StatusPill(if (strings.isArabic) "أساسية" else "Base", semantic.success, semantic.successContainer)
                        } else {
                            IconButton(onClick = { vm.saveCurrency(cur.copy(isBase = true)) }) {
                                Icon(Icons.Default.Star, contentDescription = "Set Base", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpensesIncomeScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val itemsList by vm.expensesIncome.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var editingItemId by remember { mutableStateOf<Long?>(null) }
    var type by remember { mutableStateOf("EXPENSE") }
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Operating") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val totalIncome = itemsList.filter { it.type == "INCOME" }.sumOf { it.amount }
    val totalExpense = itemsList.filter { it.type == "EXPENSE" }.sumOf { it.amount }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.expensesIncome, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = if (strings.isArabic) "إجمالي الإيرادات" else "Total Income",
                    value = Formatters.formatAmount(totalIncome, currency),
                    icon = Icons.Default.Add,
                    accentColor = semantic.success,
                    containerColor = semantic.successContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = if (strings.isArabic) "إجمالي المصروفات" else "Total Expenses",
                    value = Formatters.formatAmount(totalExpense, currency),
                    icon = Icons.Default.Delete,
                    accentColor = semantic.danger,
                    containerColor = semantic.dangerContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }, label = { Text(if (strings.isArabic) "مصروف" else "Expense") })
                        FilterChip(selected = type == "INCOME", onClick = { type = "INCOME" }, label = { Text(if (strings.isArabic) "إيراد" else "Income") })
                    }
                    OutlinedTextField(title, { title = it }, label = { Text(if (strings.isArabic) "العنوان *" else "Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(category, { category = it }, label = { Text(strings.category) }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(amountText, { amountText = it }, label = { Text("${strings.amount} *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(notes, { notes = it }, label = { Text(strings.notes) }, modifier = Modifier.fillMaxWidth())
                    PrimaryActionButton(
                        text = if (editingItemId != null) (if (strings.isArabic) "تحديث" else "Update") else strings.save,
                        onClick = {
                            val amt = Formatters.parseAmount(amountText)
                            if (title.isBlank() || amt == null || amt <= 0) {
                                vm.postMessage(if (strings.isArabic) "أدخل العنوان والمبلغ" else "Enter valid title and amount")
                            } else {
                                vm.saveExpenseIncome(
                                    ExpenseIncomeEntity(
                                        id = editingItemId ?: 0L,
                                        type = type,
                                        category = category.trim(),
                                        accountId = accounts.firstOrNull()?.account?.id,
                                        amount = amt,
                                        title = title.trim(),
                                        notes = notes.trim()
                                    )
                                )
                                editingItemId = null; title = ""; amountText = ""; notes = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        items(itemsList, key = { it.id }) { item ->
            val isInc = item.type == "INCOME"
            LedgerCard(onClick = {
                editingItemId = item.id
                type = item.type
                title = item.title
                category = item.category
                amountText = item.amount.toString()
                notes = item.notes
            }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.Bold)
                        Text("${item.category} • ${Formatters.formatDate(item.dateMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Formatters.formatAmount(item.amount, currency),
                            color = if (isInc) semantic.success else semantic.danger,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { vm.deleteExpenseIncome(item) }) {
                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                        }
                    }
                }
            }
        }
    }
}
