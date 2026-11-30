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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.CurrencyEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.ProductEntity
import com.example.ui.MainViewModel
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.ItemsExcelImportRoute
import com.example.ui.navigation.SuppliersRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun ProductsScreen(
    vm: MainViewModel,
    preselectedSupplierId: Long = -1L,
    onNavigate: (Any) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val products by vm.products.collectAsStateWithLifecycle()
    val suppliers by vm.suppliers.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var editingId by remember { mutableStateOf<Long?>(null) }
    var editingImportSourceKey by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var barcode by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var unit by remember { mutableStateOf("PCS") }
    var costText by remember { mutableStateOf("") }
    var sellText by remember { mutableStateOf("") }
    var stockText by remember { mutableStateOf("0") }
    var minStockText by remember { mutableStateOf("5") }
    var notes by remember { mutableStateOf("") }
    var selectedSupplierId by remember(preselectedSupplierId) {
        mutableStateOf(preselectedSupplierId.takeIf { it > 0L })
    }
    var searchQuery by remember { mutableStateOf("") }
    var filterSupplierId by remember(preselectedSupplierId) {
        mutableStateOf(preselectedSupplierId.takeIf { it > 0L })
    }

    fun resetProductForm() {
        editingId = null
        editingImportSourceKey = ""
        name = ""
        sku = ""
        barcode = ""
        category = "General"
        unit = "PCS"
        costText = ""
        sellText = ""
        stockText = "0"
        minStockText = "5"
        notes = ""
        selectedSupplierId = preselectedSupplierId.takeIf { it > 0L }
    }

    val filteredProducts = remember(products, searchQuery, filterSupplierId) {
        val q = searchQuery.trim().lowercase()
        products.filter { p ->
            val matchesSupplier = filterSupplierId == null || p.supplierId == filterSupplierId
            val matchesQuery = q.isBlank() ||
                p.name.lowercase().contains(q) ||
                p.sku.lowercase().contains(q) ||
                p.barcode.lowercase().contains(q) ||
                p.category.lowercase().contains(q) ||
                p.supplierName.lowercase().contains(q)
            matchesSupplier && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.enterItems, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = strings.suppliers,
                    icon = Icons.Default.Star,
                    onClick = { onNavigate(SuppliersRoute) },
                    modifier = Modifier.weight(1f).testTag("products_suppliers_btn")
                )
                SecondaryActionButton(
                    text = strings.itemsExcelImport,
                    icon = Icons.Default.Add,
                    onClick = { onNavigate(ItemsExcelImportRoute) },
                    modifier = Modifier.weight(1f).testTag("products_excel_import_btn")
                )
            }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (editingId != null) (if (strings.isArabic) "تعديل الصنف" else "Edit Item") else (if (strings.isArabic) "إدخال صنف جديد" else "Enter New Item"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (editingId != null) {
                            TextButton(onClick = { resetProductForm() }) {
                                Text(strings.cancel)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (strings.isArabic) "اسم الصنف *" else "Item Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sku,
                            onValueChange = { sku = it },
                            label = { Text("SKU") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_sku_input")
                        )
                        OutlinedTextField(
                            value = barcode,
                            onValueChange = { barcode = it },
                            label = { Text(if (strings.isArabic) "الباركود" else "Barcode") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_barcode_input")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text(strings.category) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_category_input")
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text(if (strings.isArabic) "الوحدة" else "Unit") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_unit_input")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = costText,
                            onValueChange = { costText = it },
                            label = { Text(if (strings.isArabic) "التكلفة" else "Cost Price") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_cost_input")
                        )
                        OutlinedTextField(
                            value = sellText,
                            onValueChange = { sellText = it },
                            label = { Text(if (strings.isArabic) "سعر البيع" else "Sell Price") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_sell_input")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = stockText,
                            onValueChange = { stockText = it },
                            label = { Text(if (strings.isArabic) "الكمية" else "Initial Stock") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("product_stock_input")
                        )
                        OutlinedTextField(
                            value = minStockText,
                            onValueChange = { minStockText = it },
                            label = { Text(if (strings.isArabic) "حد التنبيه" else "Low Alert") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (suppliers.isNotEmpty()) {
                        Text(if (strings.isArabic) "المورد:" else "Supplier:", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedSupplierId == null,
                                onClick = { selectedSupplierId = null },
                                label = { Text(if (strings.isArabic) "بدون مورد" else "No Supplier") }
                            )
                            suppliers.forEach { sup ->
                                FilterChip(
                                    selected = selectedSupplierId == sup.id,
                                    onClick = { selectedSupplierId = sup.id },
                                    label = { Text(sup.name) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PrimaryActionButton(
                        text = if (editingId != null) (if (strings.isArabic) "تحديث الصنف" else "Update Item") else strings.save,
                        icon = Icons.Default.Add,
                        onClick = {
                            if (name.isBlank()) {
                                vm.postMessage(if (strings.isArabic) "أدخل اسم الصنف" else "Enter item name")
                            } else {
                                val chosenSup = suppliers.firstOrNull { it.id == selectedSupplierId }
                                vm.saveProduct(
                                    ProductEntity(
                                        id = editingId ?: 0L,
                                        sku = sku.trim(),
                                        barcode = barcode.trim(),
                                        name = name.trim(),
                                        category = category.trim().ifBlank { "General" },
                                        unit = unit.trim().ifBlank { "PCS" },
                                        costPrice = Formatters.parseAmount(costText) ?: 0.0,
                                        sellPrice = Formatters.parseAmount(sellText) ?: 0.0,
                                        stockQuantity = Formatters.parseAmount(stockText) ?: 0.0,
                                        minStockAlert = Formatters.parseAmount(minStockText) ?: 5.0,
                                        supplierId = chosenSup?.id,
                                        supplierName = chosenSup?.name.orEmpty(),
                                        notes = notes.trim(),
                                        importSourceKey = editingImportSourceKey
                                    )
                                )
                                resetProductForm()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_product_button")
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text(if (strings.isArabic) "بحث في الأصناف أو الباركود..." else "Search items, SKU, barcode, supplier...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("products_search_input")
            )
        }
        if (suppliers.isNotEmpty()) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filterSupplierId == null,
                        onClick = { filterSupplierId = null },
                        label = { Text(if (strings.isArabic) "كل الموردين" else "All Suppliers") }
                    )
                    suppliers.forEach { sup ->
                        FilterChip(
                            selected = filterSupplierId == sup.id,
                            onClick = { filterSupplierId = sup.id },
                            label = { Text(sup.name) }
                        )
                    }
                }
            }
        }
        if (filteredProducts.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(filteredProducts, key = { it.id }) { p ->
                LedgerCard(onClick = {
                    editingId = p.id
                    editingImportSourceKey = p.importSourceKey
                    name = p.name; sku = p.sku; barcode = p.barcode
                    category = p.category; unit = p.unit
                    costText = p.costPrice.toString(); sellText = p.sellPrice.toString()
                    stockText = p.stockQuantity.toString(); minStockText = p.minStockAlert.toString()
                    selectedSupplierId = p.supplierId; notes = p.notes
                }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Text(
                                "SKU: ${p.sku.ifBlank { "—" }} • ${p.category}" +
                                    if (p.supplierName.isNotBlank()) " • ${p.supplierName}" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Formatters.formatAmount(p.sellPrice, currency), fontWeight = FontWeight.Bold)
                                Text("${if (strings.isArabic) "الكمية" else "Stock"}: ${p.stockQuantity} ${p.unit}", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { vm.deleteProduct(p) }) {
                                Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                            }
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

    var selectedProductId by remember { mutableStateOf<Long?>(null) }
    var moveType by remember { mutableStateOf("IN") }
    var qtyText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    LaunchedEffect(products) {
        if (selectedProductId == null || products.none { it.id == selectedProductId }) {
            selectedProductId = products.firstOrNull()?.id
        }
    }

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
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var editingItemId by remember { mutableStateOf<Long?>(null) }
    var editingCurrencyCode by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf("EXPENSE") }
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Operating") }
    var amountText by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.account.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    fun resetExpenseForm() {
        editingItemId = null
        editingCurrencyCode = null
        title = ""
        category = "Operating"
        amountText = ""
        notes = ""
        dateMillis = System.currentTimeMillis()
        selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
            ?: accounts.firstOrNull()?.account?.id
    }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }, label = { Text(if (strings.isArabic) "مصروف" else "Expense") })
                            FilterChip(selected = type == "INCOME", onClick = { type = "INCOME" }, label = { Text(if (strings.isArabic) "إيراد" else "Income") })
                        }
                        if (editingItemId != null) {
                            TextButton(onClick = { resetExpenseForm() }) {
                                Text(strings.cancel)
                            }
                        }
                    }
                    OutlinedTextField(title, { title = it }, label = { Text(if (strings.isArabic) "العنوان *" else "Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(category, { category = it }, label = { Text(strings.category) }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(amountText, { amountText = it }, label = { Text("${strings.amount} *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    DatePickerField(label = strings.date, selectedMillis = dateMillis, onDateSelected = { dateMillis = it })
                    if (accounts.isNotEmpty()) {
                        Text(strings.accounts, style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            accounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.account.id,
                                    onClick = { selectedAccountId = acc.account.id },
                                    label = { Text(acc.account.name) }
                                )
                            }
                        }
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
                                        category = category.trim().ifBlank { "Operating" },
                                        accountId = selectedAccountId ?: accounts.firstOrNull()?.account?.id,
                                        amount = amt,
                                        currencyCode = editingCurrencyCode ?: settings.defaultCurrencyCode,
                                        dateMillis = dateMillis,
                                        title = title.trim(),
                                        notes = notes.trim()
                                    )
                                )
                                resetExpenseForm()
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
                editingCurrencyCode = item.currencyCode
                type = item.type
                title = item.title
                category = item.category
                amountText = item.amount.toString()
                selectedAccountId = item.accountId ?: accounts.firstOrNull { it.account.isDefault }?.account?.id ?: accounts.firstOrNull()?.account?.id
                dateMillis = item.dateMillis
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
