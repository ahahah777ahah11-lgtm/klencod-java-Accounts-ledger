package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.importexport.ItemFieldKeys
import com.example.models.DuplicateAction
import com.example.models.SupplierEntity
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.ItemsExcelImportRoute
import com.example.ui.navigation.ProductsRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun SuppliersScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val suppliers by vm.suppliers.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var searchQuery by remember { mutableStateOf("") }
    var editingSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var companyName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var taxNumber by remember { mutableStateOf("") }
    var balanceText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var supplierToDelete by remember { mutableStateOf<SupplierEntity?>(null) }

    val filteredSuppliers = remember(suppliers, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) suppliers
        else suppliers.filter { s ->
            s.name.lowercase().contains(q) ||
                s.phone.lowercase().contains(q) ||
                s.companyName.lowercase().contains(q)
        }
    }

    val totalPayable = remember(suppliers) { suppliers.sumOf { it.openingBalance } }
    val itemCountBySupplier = remember(products) {
        products.filter { it.supplierId != null }.groupingBy { it.supplierId!! }.eachCount()
    }

    fun resetForm() {
        editingSupplier = null
        name = ""
        phone = ""
        companyName = ""
        email = ""
        address = ""
        taxNumber = ""
        balanceText = ""
        notes = ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.suppliers, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                text = if (strings.isArabic) "إدارة الموردين وربط الأصناف واستيرادها" else "Manage suppliers, opening payables, and item entry",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = if (strings.isArabic) "عدد الموردين" else "Suppliers",
                    value = "${suppliers.size}",
                    icon = Icons.Default.LocalShipping,
                    accentColor = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = if (strings.isArabic) "أرصدة الموردين" else "Opening Payables",
                    value = Formatters.formatAmount(totalPayable, currency),
                    icon = Icons.Default.Inventory2,
                    accentColor = semantic.warning,
                    containerColor = semantic.warningContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = strings.enterItems,
                    icon = Icons.Default.ShoppingBag,
                    onClick = { onNavigate(ProductsRoute()) },
                    modifier = Modifier.weight(1f).testTag("suppliers_enter_items_btn")
                )
                SecondaryActionButton(
                    text = strings.itemsExcelImport,
                    icon = Icons.Default.TableChart,
                    onClick = { onNavigate(ItemsExcelImportRoute) },
                    modifier = Modifier.weight(1f).testTag("suppliers_import_excel_btn")
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = if (strings.isArabic) "فواتير الموردين والصور" else "Supplier Invoices",
                    icon = Icons.Default.Description,
                    onClick = { onNavigate(com.example.ui.navigation.SupplierInvoicesRoute) },
                    modifier = Modifier.weight(1f)
                )
                SecondaryActionButton(
                    text = if (strings.isArabic) "رواتب الموظفين" else "Employee Salaries",
                    icon = Icons.Default.CheckCircle,
                    onClick = { onNavigate(com.example.ui.navigation.EmployeeSalariesRoute) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = if (strings.isArabic) "إغلاق الجرد السنوي" else "Annual Inventory Close",
                    icon = Icons.Default.Edit,
                    onClick = { onNavigate(com.example.ui.navigation.AnnualInventoryClosureRoute) },
                    modifier = Modifier.weight(1f)
                )
                SecondaryActionButton(
                    text = if (strings.isArabic) "مسح باركود الفاتورة" else "Barcode Scan",
                    icon = Icons.Default.Search,
                    onClick = { onNavigate(com.example.ui.navigation.BarcodeScannerRoute) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (editingSupplier != null) (if (strings.isArabic) "تعديل بيانات المورد" else "Edit Supplier") else (if (strings.isArabic) "إضافة مورد جديد" else "Add New Supplier"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (editingSupplier != null) {
                            TextButton(onClick = { resetForm() }) {
                                Text(strings.cancel)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (strings.isArabic) "اسم المورد *" else "Supplier Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("supplier_name_input")
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text(strings.phoneNumber) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_phone_input")
                        )
                        OutlinedTextField(
                            value = companyName,
                            onValueChange = { companyName = it },
                            label = { Text(strings.companyName) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_company_input")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(if (strings.isArabic) "البريد الإلكتروني" else "Email") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_email_input")
                        )
                        OutlinedTextField(
                            value = taxNumber,
                            onValueChange = { taxNumber = it },
                            label = { Text(if (strings.isArabic) "الرقم الضريبي" else "Tax Number") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_tax_input")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text(strings.address) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_address_input")
                        )
                        OutlinedTextField(
                            value = balanceText,
                            onValueChange = { balanceText = it },
                            label = { Text(strings.openingBalance) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("supplier_balance_input")
                        )
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        modifier = Modifier.fillMaxWidth().testTag("supplier_notes_input")
                    )

                    PrimaryActionButton(
                        text = if (editingSupplier != null) (if (strings.isArabic) "تحديث المورد" else "Update Supplier") else (if (strings.isArabic) "حفظ المورد" else "Save Supplier"),
                        icon = Icons.Default.Add,
                        onClick = {
                            if (name.isBlank()) {
                                vm.postMessage(if (strings.isArabic) "أدخل اسم المورد" else "Enter supplier name")
                            } else {
                                vm.saveSupplier(
                                    SupplierEntity(
                                        id = editingSupplier?.id ?: 0L,
                                        name = name.trim(),
                                        phone = phone.trim(),
                                        companyName = companyName.trim(),
                                        email = email.trim(),
                                        address = address.trim(),
                                        taxNumber = taxNumber.trim(),
                                        openingBalance = Formatters.parseAmount(balanceText) ?: 0.0,
                                        notes = notes.trim(),
                                        createdAtMillis = editingSupplier?.createdAtMillis ?: System.currentTimeMillis()
                                    )
                                )
                                resetForm()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_supplier_button")
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text(if (strings.isArabic) "بحث في الموردين..." else "Search suppliers...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("suppliers_search_input")
            )
        }

        if (filteredSuppliers.isEmpty()) {
            item {
                EmptyStateCard(
                    title = strings.noDataYet,
                    subtitle = if (strings.isArabic) "أضف مورداً أعلاه أو استورد الأصناف من Excel ليتم ربطها تلقائياً" else "Add a supplier above or import items from Excel to auto-link suppliers"
                )
            }
        } else {
            items(filteredSuppliers, key = { it.id }) { supplier ->
                val linkedCount = itemCountBySupplier[supplier.id] ?: 0
                LedgerCard(modifier = Modifier.testTag("supplier_card_${supplier.id}")) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(supplier.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                val subParts = listOfNotNull(
                                    supplier.companyName.takeIf { it.isNotBlank() },
                                    supplier.phone.takeIf { it.isNotBlank() },
                                    supplier.address.takeIf { it.isNotBlank() }
                                )
                                if (subParts.isNotEmpty()) {
                                    Text(subParts.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            StatusPill(
                                text = "$linkedCount ${if (strings.isArabic) "صنف" else "items"}",
                                textColor = MaterialTheme.colorScheme.primary,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }

                        if (supplier.openingBalance != 0.0 || supplier.taxNumber.isNotBlank()) {
                            Text(
                                text = buildString {
                                    if (supplier.openingBalance != 0.0) {
                                        append("${strings.openingBalance}: ${Formatters.formatAmount(supplier.openingBalance, currency)}")
                                    }
                                    if (supplier.taxNumber.isNotBlank()) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${if (strings.isArabic) "ضريبي:" else "Tax:"} ${supplier.taxNumber}")
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.warning
                            )
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { onNavigate(ProductsRoute(preselectedSupplierId = supplier.id)) },
                                modifier = Modifier.testTag("enter_items_supplier_${supplier.id}")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "إدخال أصناف" else "Enter Items")
                            }
                            Row {
                                IconButton(onClick = {
                                    editingSupplier = supplier
                                    name = supplier.name
                                    phone = supplier.phone
                                    companyName = supplier.companyName
                                    email = supplier.email
                                    address = supplier.address
                                    taxNumber = supplier.taxNumber
                                    balanceText = if (supplier.openingBalance == 0.0) "" else supplier.openingBalance.toString()
                                    notes = supplier.notes
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = if (strings.isArabic) "تعديل" else "Edit")
                                }
                                IconButton(onClick = { supplierToDelete = supplier }) {
                                    Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    supplierToDelete?.let { target ->
        ConfirmActionDialog(
            title = if (strings.isArabic) "حذف المورد" else "Delete Supplier",
            message = if (strings.isArabic) "هل تريد حذف المورد '${target.name}'؟" else "Delete supplier '${target.name}'?",
            confirmText = strings.delete,
            dismissText = strings.cancel,
            onConfirm = {
                vm.deleteSupplier(target)
                if (editingSupplier?.id == target.id) resetForm()
                supplierToDelete = null
            },
            onDismiss = { supplierToDelete = null }
        )
    }
}

@Composable
fun ItemsExcelImportScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val preview by vm.itemsImportPreview.collectAsStateWithLifecycle()
    val report by vm.lastItemsImportReport.collectAsStateWithLifecycle()
    val suppliers by vm.suppliers.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    var dupAction by remember { mutableStateOf(DuplicateAction.SKIP) }
    var selectedDefaultSupplierId by remember { mutableStateOf<Long?>(null) }
    var autoCreateSuppliers by remember { mutableStateOf(true) }

    val excelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.inspectItemsExcelUri(uri)
    }
    val templateSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) vm.exportItemsTemplateXlsx(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.itemsExcelImport, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (strings.isArabic)
                    "استيراد الأصناف والمنتجات والأسعار والكميات وربطها بالموردين مباشرة من ملفات Excel (XLSX / XLS) و CSV."
                else
                    "Import items, SKUs, prices, opening stock, and supplier links directly from Excel (XLSX / XLS) or CSV files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryActionButton(
                    text = if (strings.isArabic) "اختيار ملف الأصناف (Excel / CSV)" else "Select Items File (XLSX / XLS / CSV)",
                    icon = Icons.Default.FileDownload,
                    onClick = {
                        vm.suppressNextBackgroundLock()
                        excelPicker.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-excel",
                                "text/csv",
                                "text/comma-separated-values",
                                "*/*"
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pick_items_excel_btn")
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = if (strings.isArabic) "حفظ نموذج Excel" else "Sample Excel Template",
                        icon = Icons.Default.Description,
                        onClick = {
                            vm.suppressNextBackgroundLock()
                            templateSaver.launch("SmartLedger-items-template.xlsx")
                        },
                        modifier = Modifier.weight(1f).testTag("download_items_template_btn")
                    )
                    SecondaryActionButton(
                        text = strings.enterItems,
                        icon = Icons.Default.ShoppingBag,
                        onClick = { onNavigate(ProductsRoute()) },
                        modifier = Modifier.weight(1f).testTag("items_import_open_products_btn")
                    )
                }
            }
        }

        if (isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        report?.let { rep ->
            item {
                LedgerCard(modifier = Modifier.testTag("items_import_report_card")) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (strings.isArabic) "نتيجة استيراد الأصناف" else "Items Import Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${if (strings.isArabic) "الملف" else "File"}: ${rep.fileName} (${rep.fileType})")
                        Text("${if (strings.isArabic) "أصناف مضافة" else "Imported Items"}: ${rep.importedCount}", color = semantic.success, fontWeight = FontWeight.SemiBold)
                        Text("${if (strings.isArabic) "أصناف محدثة" else "Updated Items"}: ${rep.updatedCount}")
                        Text("${if (strings.isArabic) "موردين مضافين تلقائياً" else "Auto-Created Suppliers"}: ${rep.createdSuppliers}")
                        Text("${if (strings.isArabic) "تكرارات متخطاة" else "Skipped Duplicates"}: ${rep.skippedDuplicates}", color = semantic.warning)
                        if (rep.invalidRows > 0) {
                            Text("${if (strings.isArabic) "صفوف غير صالحة" else "Invalid Rows"}: ${rep.invalidRows}", color = semantic.danger)
                        }
                        PrimaryActionButton(
                            text = if (strings.isArabic) "عرض الأصناف المدخلة" else "View Entered Items",
                            icon = Icons.Default.ShoppingBag,
                            onClick = { onNavigate(ProductsRoute()) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        preview?.let { p ->
            if (p.availableSheets.isNotEmpty()) {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (strings.isArabic) "أوراق العمل في Excel:" else "Workbook Sheets:", fontWeight = FontWeight.Bold)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                p.availableSheets.forEach { sheet ->
                                    FilterChip(
                                        selected = p.selectedSheet == sheet,
                                        onClick = { vm.selectItemsExcelSheet(sheet) },
                                        label = { Text(sheet.substringAfterLast("/")) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "إعدادات الموردين للأصناف المستوردة" else "Supplier Linking Options", fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (strings.isArabic) "إنشاء المورد تلقائياً من عمود Excel" else "Auto-create missing suppliers from sheet",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = autoCreateSuppliers, onCheckedChange = { autoCreateSuppliers = it })
                        }
                        if (suppliers.isNotEmpty()) {
                            Text(if (strings.isArabic) "المورد الافتراضي (عند خلو عمود المورد):" else "Default Supplier (if column empty):", style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = selectedDefaultSupplierId == null,
                                    onClick = { selectedDefaultSupplierId = null },
                                    label = { Text(if (strings.isArabic) "بدون" else "None") }
                                )
                                suppliers.forEach { sup ->
                                    FilterChip(
                                        selected = selectedDefaultSupplierId == sup.id,
                                        onClick = { selectedDefaultSupplierId = sup.id },
                                        label = { Text(sup.name) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "مطابقة أعمدة الأصناف (Excel Mapping)" else "Item Column Mapping", fontWeight = FontWeight.Bold)
                        ItemFieldKeys.allFields.forEach { fieldKey ->
                            var expanded by remember { mutableStateOf(false) }
                            val mappedCol = p.columnMapping[fieldKey] ?: "—"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(fieldKey, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Box {
                                    OutlinedButton(onClick = { expanded = true }) {
                                        Text(mappedCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                        DropdownMenuItem(text = { Text("— (None)") }, onClick = {
                                            expanded = false
                                            vm.updateItemsImportMapping(fieldKey, null)
                                        })
                                        p.columns.forEach { col ->
                                            DropdownMenuItem(text = { Text(col) }, onClick = {
                                                expanded = false
                                                vm.updateItemsImportMapping(fieldKey, col)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "ملخص المعاينة ومعالجة التكرار" else "Preview & Duplicate Handling", fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("${if (strings.isArabic) "صالح" else "Valid"}: ${p.validCount}", semantic.success, semantic.successContainer)
                            StatusPill("${if (strings.isArabic) "مكرر" else "Dup"}: ${p.duplicateCount}", semantic.warning, semantic.warningContainer)
                            StatusPill("${if (strings.isArabic) "خطأ" else "Err"}: ${p.invalidCount}", semantic.danger, semantic.dangerContainer)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = dupAction == DuplicateAction.SKIP, onClick = { dupAction = DuplicateAction.SKIP }, label = { Text(if (strings.isArabic) "تخطي المكرر" else "Skip Duplicates") })
                            FilterChip(selected = dupAction == DuplicateAction.UPDATE_EXISTING, onClick = { dupAction = DuplicateAction.UPDATE_EXISTING }, label = { Text(if (strings.isArabic) "تحديث الموجود" else "Update Existing") })
                            FilterChip(selected = dupAction == DuplicateAction.IMPORT_NEW, onClick = { dupAction = DuplicateAction.IMPORT_NEW }, label = { Text(if (strings.isArabic) "استيراد كجديد" else "Import New") })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryActionButton(
                                text = if (strings.isArabic) "تأكيد استيراد الأصناف" else "Confirm Import Items",
                                icon = Icons.Default.CheckCircle,
                                enabled = p.validCount > 0,
                                onClick = {
                                    vm.confirmExecuteItemsImport(
                                        duplicateAction = dupAction,
                                        defaultSupplierId = selectedDefaultSupplierId,
                                        autoCreateSuppliers = autoCreateSuppliers
                                    )
                                },
                                modifier = Modifier.weight(1f).testTag("confirm_items_import_btn")
                            )
                            SecondaryActionButton(
                                text = strings.cancel,
                                onClick = { vm.clearItemsImportState() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            items(p.parsedRows.take(50), key = { it.rowIndex }) { row ->
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "#${row.rowIndex} • ${row.name.ifBlank { "(No Item Name)" }}",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "SKU: ${row.sku.ifBlank { "—" }} | Cat: ${row.category} | Cost: ${row.costPrice} | Sell: ${row.sellPrice} | Qty: ${row.stockQuantity} ${row.unit}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (row.supplierName.isNotBlank()) {
                            Text(
                                "${if (strings.isArabic) "المورد:" else "Supplier:"} ${row.supplierName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (!row.isValid) {
                            Text(row.validationError, color = semantic.danger, style = MaterialTheme.typography.labelSmall)
                        }
                        if (row.duplicateReason.isNotBlank()) {
                            Text(row.duplicateReason, color = semantic.warning, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
