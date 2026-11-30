package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.cloud.findActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.BalanceStatus
import com.example.models.CustomerEntity
import com.example.models.CustomerFilter
import com.example.models.CustomerSort
import com.example.models.CustomerStatus
import com.example.models.DebtTier
import com.example.models.TransactionType
import com.example.ui.MainViewModel
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GradientHeroBanner
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.*
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun CustomerListScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val allSummaries by vm.customerSummaries.collectAsStateWithLifecycle()
    val search by vm.customerSearch.collectAsStateWithLifecycle()
    val filter by vm.customerFilter.collectAsStateWithLifecycle()
    val sort by vm.customerSort.collectAsStateWithLifecycle()
    val selectedIds by vm.selectedCustomerIds.collectAsStateWithLifecycle()
    val groups by vm.customerGroups.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var showAdvancedFilter by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var minBalanceText by remember { mutableStateOf("") }
    var maxBalanceText by remember { mutableStateOf("") }
    var dueBeforeMillis by remember { mutableStateOf<Long?>(null) }
    var showSaveGroupDialog by remember { mutableStateOf(false) }
    var groupNameInput by remember { mutableStateOf("") }
    var groupDescInput by remember { mutableStateOf("") }

    val categories = remember(allSummaries) {
        listOf("ALL") + allSummaries.map { it.customer.category.ifBlank { "General" } }.distinct().sorted()
    }

    val filtered = remember(allSummaries, search, filter, sort, selectedCategory, minBalanceText, maxBalanceText, dueBeforeMillis) {
        val q = search.trim()
        val minBal = Formatters.parseAmount(minBalanceText)
        val maxBal = Formatters.parseAmount(maxBalanceText)
        allSummaries.filter { cs ->
            val matchesQuery = q.isBlank() ||
                cs.customer.fullName.contains(q, ignoreCase = true) ||
                cs.customer.phone.contains(q, ignoreCase = true) ||
                cs.customer.companyName.contains(q, ignoreCase = true)
            val matchesFilter = when (filter) {
                CustomerFilter.ALL -> cs.customer.status == CustomerStatus.ACTIVE.name
                CustomerFilter.OUTSTANDING -> cs.customer.status == CustomerStatus.ACTIVE.name && cs.currentBalance > 0.005
                CustomerFilter.OVERDUE -> cs.isOverdue
                CustomerFilter.SETTLED -> cs.customer.status == CustomerStatus.ACTIVE.name && cs.currentBalance in -0.005..0.005
                CustomerFilter.CREDIT -> cs.customer.status == CustomerStatus.ACTIVE.name && cs.currentBalance < -0.005
                CustomerFilter.ARCHIVED -> cs.customer.status == CustomerStatus.ARCHIVED.name
            }
            val matchesCat = selectedCategory == "ALL" || cs.customer.category.equals(selectedCategory, ignoreCase = true)
            val matchesMin = minBal == null || cs.currentBalance >= minBal
            val matchesMax = maxBal == null || cs.currentBalance <= maxBal
            val matchesDue = dueBeforeMillis == null || (cs.customer.dueDateMillis != null && cs.customer.dueDateMillis <= dueBeforeMillis!!)
            matchesQuery && matchesFilter && matchesCat && matchesMin && matchesMax && matchesDue
        }.let { list ->
            when (sort) {
                CustomerSort.NAME_ASC -> list.sortedBy { it.customer.fullName.lowercase() }
                CustomerSort.BALANCE_DESC -> list.sortedByDescending { it.currentBalance }
                CustomerSort.BALANCE_ASC -> list.sortedBy { it.currentBalance }
                CustomerSort.RECENT_DESC -> list.sortedByDescending { it.customer.lastTransactionDateMillis ?: it.customer.createdAtMillis }
            }
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onNavigate(AddCustomerRoute) },
                containerColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("fab_add_customer")
            ) {
                Icon(Icons.Default.Add, contentDescription = strings.addCustomer)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { vm.setCustomerSearch(it) },
                    placeholder = { Text(strings.search) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("customer_search_input")
                )
                IconButton(onClick = { showAdvancedFilter = !showAdvancedFilter }) {
                    Icon(Icons.Default.FilterList, contentDescription = strings.filter, tint = if (showAdvancedFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onNavigate(CustomerGroupsRoute) }) {
                    Icon(Icons.Default.GroupWork, contentDescription = strings.customerGroups, tint = MaterialTheme.colorScheme.primary)
                }
            }

            if (showAdvancedFilter) {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "تصفية متقدمة (الرصيد، الاستحقاق، التصنيف)" else "Advanced Selection Filters", fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(if (cat == "ALL") (if (strings.isArabic) "كل التصنيفات" else "All Categories") else cat) }
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minBalanceText,
                                onValueChange = { minBalanceText = it },
                                label = { Text(if (strings.isArabic) "الرصيد من" else "Min Bal") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxBalanceText,
                                onValueChange = { maxBalanceText = it },
                                label = { Text(if (strings.isArabic) "الرصيد إلى" else "Max Bal") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        DatePickerField(
                            label = if (strings.isArabic) "مستحق حتى تاريخ" else "Due on/before date",
                            selectedMillis = dueBeforeMillis,
                            onDateSelected = { dueBeforeMillis = it }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                selectedCategory = "ALL"; minBalanceText = ""; maxBalanceText = ""; dueBeforeMillis = null
                            }) { Text(if (strings.isArabic) "إعادة ضبط الفلتر" else "Reset Filters") }
                            TextButton(onClick = { vm.selectAllCustomers(filtered.map { it.customer.id }) }) {
                                Text(if (strings.isArabic) "تحديد النتائج (${filtered.size})" else "Select Filtered (${filtered.size})")
                            }
                        }
                    }
                }
            }

            // Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CustomerFilter.entries.forEach { f ->
                    val label = when (f) {
                        CustomerFilter.ALL -> if (strings.isArabic) "النشطون" else "Active"
                        CustomerFilter.OUTSTANDING -> if (strings.isArabic) "عليهم ديون" else "Outstanding"
                        CustomerFilter.OVERDUE -> if (strings.isArabic) "متأخرون" else "Overdue"
                        CustomerFilter.SETTLED -> if (strings.isArabic) "مسدد" else "Settled"
                        CustomerFilter.CREDIT -> if (strings.isArabic) "رصيد دائن" else "Credit"
                        CustomerFilter.ARCHIVED -> if (strings.isArabic) "مؤرشف" else "Archived"
                    }
                    FilterChip(
                        selected = filter == f,
                        onClick = { vm.setCustomerFilter(f) },
                        label = { Text(label) }
                    )
                }
            }

            // Sort + Quick Groups Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CustomerSort.entries.forEach { s ->
                    val label = when (s) {
                        CustomerSort.NAME_ASC -> if (strings.isArabic) "الاسم" else "Name"
                        CustomerSort.BALANCE_DESC -> if (strings.isArabic) "الأعلى رصيداً" else "Highest Bal"
                        CustomerSort.BALANCE_ASC -> if (strings.isArabic) "الأقل رصيداً" else "Lowest Bal"
                        CustomerSort.RECENT_DESC -> if (strings.isArabic) "الأحدث" else "Recent"
                    }
                    FilterChip(
                        selected = sort == s,
                        onClick = { vm.setCustomerSort(s) },
                        label = { Text(label) }
                    )
                }
                groups.forEach { grp ->
                    FilterChip(
                        selected = false,
                        onClick = { vm.applyCustomerGroup(grp) },
                        label = { Text("${grp.name} (${grp.memberIds().size})") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { vm.selectAllCustomers(filtered.map { it.customer.id }) },
                    modifier = Modifier.testTag("select_all_customers_button")
                ) {
                    Icon(Icons.Default.CheckBox, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("${strings.selectAll} (${filtered.size})")
                }
                if (selectedIds.isNotEmpty()) {
                    TextButton(
                        onClick = { vm.clearCustomerSelection() },
                        modifier = Modifier.testTag("clear_selection_button")
                    ) {
                        Icon(Icons.Default.ClearAll, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("${strings.clearSelection} (${selectedIds.size})")
                    }
                    OutlinedButton(onClick = { showSaveGroupDialog = true }) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "حفظ كمجموعة" else "Save Group")
                    }
                    Button(
                        onClick = { onNavigate(SmsBulkRoute) },
                        modifier = Modifier.testTag("bulk_sms_selected_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.bulkSms)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = strings.noDataYet,
                            subtitle = if (strings.isArabic) "أضف عميلاً جديداً أو غيّر خيارات البحث والتصفية" else "Add a customer or adjust search/filter criteria",
                            actionLabel = strings.addCustomer,
                            onAction = { onNavigate(AddCustomerRoute) }
                        )
                    }
                } else {
                    items(filtered, key = { it.customer.id }) { summary ->
                        val c = summary.customer
                        val isSelected = selectedIds.contains(c.id)
                        val balColor = when (summary.balanceStatus) {
                            BalanceStatus.OUTSTANDING -> if (summary.isOverdue) semantic.danger else semantic.warning
                            BalanceStatus.SETTLED -> semantic.success
                            BalanceStatus.CREDIT -> MaterialTheme.colorScheme.primary
                        }
                        val balBg = when (summary.balanceStatus) {
                            BalanceStatus.OUTSTANDING -> if (summary.isOverdue) semantic.dangerContainer else semantic.warningContainer
                            BalanceStatus.SETTLED -> semantic.successContainer
                            BalanceStatus.CREDIT -> MaterialTheme.colorScheme.primaryContainer
                        }

                        LedgerCard(
                            modifier = Modifier.testTag("customer_card_${c.id}"),
                            onClick = { onNavigate(CustomerDetailsRoute(c.id)) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { vm.toggleCustomerSelection(c.id) },
                                    modifier = Modifier.testTag("customer_checkbox_${c.id}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${c.phone} • ${c.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (summary.isOverdue) {
                                            Text(
                                                text = if (strings.isArabic) "متأخر ${summary.overdueDays} يوم" else "${summary.overdueDays}d overdue",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.danger
                                            )
                                        }
                                        if (summary.debtTier != DebtTier.NONE) {
                                            Text(
                                                text = summary.debtTier.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (summary.debtTier == DebtTier.CRITICAL || summary.debtTier == DebtTier.HIGH) semantic.danger else semantic.warning
                                            )
                                        }
                                    }
                                }
                                StatusPill(
                                    text = Formatters.formatAmount(summary.currentBalance, currency),
                                    textColor = balColor,
                                    backgroundColor = balBg
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(onClick = {
                                    val dial = Intent(Intent.ACTION_DIAL, "tel:${c.phone}".toUri())
                                    context.startActivity(dial)
                                }) {
                                    Icon(Icons.Default.Call, contentDescription = strings.call, tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onNavigate(SmsSingleRoute(c.id)) }) {
                                    Icon(Icons.Default.Sms, contentDescription = strings.sendSms, tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onNavigate(RecordDebtRoute(c.id)) }) {
                                    Icon(Icons.Default.PostAdd, contentDescription = strings.recordDebt, tint = semantic.danger)
                                }
                                IconButton(onClick = { onNavigate(RecordPaymentRoute(c.id)) }) {
                                    Icon(Icons.Default.Payments, contentDescription = strings.recordPayment, tint = semantic.success)
                                }
                                IconButton(onClick = { onNavigate(EditCustomerRoute(c.id)) }) {
                                    Icon(Icons.Default.Edit, contentDescription = strings.editCustomer, tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = {
                                    vm.setCustomerArchived(c.id, c.status != CustomerStatus.ARCHIVED.name)
                                }) {
                                    Icon(
                                        imageVector = if (c.status == CustomerStatus.ARCHIVED.name) Icons.Default.Unarchive else Icons.Default.Archive,
                                        contentDescription = strings.archive,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveGroupDialog) {
        AlertDialog(
            onDismissRequest = { showSaveGroupDialog = false },
            title = { Text(if (strings.isArabic) "حفظ كمجموعة قابلة لإعادة الاستخدام" else "Save Reusable Customer Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${if (strings.isArabic) "عدد المحددين" else "Selected"}: ${selectedIds.size}")
                    OutlinedTextField(
                        value = groupNameInput,
                        onValueChange = { groupNameInput = it },
                        label = { Text(if (strings.isArabic) "اسم المجموعة *" else "Group Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = groupDescInput,
                        onValueChange = { groupDescInput = it },
                        label = { Text(strings.description) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveCustomerGroup(groupNameInput, groupDescInput, selectedIds)
                    groupNameInput = ""; groupDescInput = ""; showSaveGroupDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveGroupDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun CustomerGroupsScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val groups by vm.customerGroups.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val selectedIds by vm.selectedCustomerIds.collectAsStateWithLifecycle()

    var groupName by remember { mutableStateOf("") }
    var groupDesc by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.customerGroups, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "إنشاء مجموعة من العملاء المحددين (${selectedIds.size})" else "Create Group from Selected (${selectedIds.size})", fontWeight = FontWeight.Bold)
                    OutlinedTextField(groupName, { groupName = it }, label = { Text(if (strings.isArabic) "اسم المجموعة *" else "Group Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("group_name_input"))
                    OutlinedTextField(groupDesc, { groupDesc = it }, label = { Text(strings.description) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    PrimaryActionButton(
                        text = if (strings.isArabic) "حفظ المجموعة" else "Save Group",
                        icon = Icons.Default.GroupAdd,
                        onClick = {
                            vm.saveCustomerGroup(groupName, groupDesc, selectedIds)
                            groupName = ""; groupDesc = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_group_button")
                    )
                }
            }
        }
        if (groups.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, if (strings.isArabic) "حدد عملاء من قائمة العملاء ثم احفظهم كمجموعة" else "Select customers in Customer List and save them as a reusable group") }
        } else {
            items(groups, key = { it.id }) { grp ->
                val ids = grp.memberIds()
                val memberNames = customers.filter { ids.contains(it.customer.id) }.take(4).joinToString(", ") { it.customer.fullName }
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(grp.name, fontWeight = FontWeight.Bold)
                                if (grp.description.isNotBlank()) Text(grp.description, style = MaterialTheme.typography.bodySmall)
                                Text(memberNames.ifBlank { "${ids.size} members" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill("${ids.size}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryActionButton(
                                text = if (strings.isArabic) "تحميل للتحديد" else "Load Selection",
                                onClick = { vm.applyCustomerGroup(grp) },
                                modifier = Modifier.weight(1f)
                            )
                            PrimaryActionButton(
                                text = strings.bulkSms,
                                icon = Icons.AutoMirrored.Filled.Send,
                                onClick = {
                                    vm.applyCustomerGroup(grp)
                                    onNavigate(SmsBulkRoute)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { vm.deleteCustomerGroup(grp) }) {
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
fun AddEditCustomerScreen(
    vm: MainViewModel,
    customerId: Long? = null,
    onDone: (Long?) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEdit = customerId != null

    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var altPhone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var companyName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var notes by remember { mutableStateOf("") }
    var dueDateMillis by remember { mutableStateOf<Long?>(null) }
    var openingBalanceText by remember { mutableStateOf("") }
    var isOptedOutSms by remember { mutableStateOf(false) }
    var isArchived by remember { mutableStateOf(false) }
    var existingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var similarDuplicates by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }
    var showDuplicateDialog by remember { mutableStateOf(false) }

    if (customerId != null) {
        val summary by vm.observeCustomer(customerId).collectAsStateWithLifecycle(initialValue = null)
        LaunchedEffect(summary?.customer?.id) {
            val c = summary?.customer ?: return@LaunchedEffect
            if (existingCustomer == null) {
                existingCustomer = c
                fullName = c.fullName
                phone = c.phone
                altPhone = c.altPhone
                address = c.address
                companyName = c.companyName
                category = c.category
                notes = c.notes
                dueDateMillis = c.dueDateMillis
                isOptedOutSms = c.isOptedOutSms
                isArchived = c.status == CustomerStatus.ARCHIVED.name
            }
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri ->
        if (contactUri != null) {
            val projection = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME)
            context.contentResolver.query(contactUri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val contactId = c.getString(0)
                    val name = c.getString(1) ?: ""
                    if (fullName.isBlank()) fullName = name
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(contactId),
                        null
                    )?.use { pc ->
                        if (pc.moveToFirst()) {
                            phone = Formatters.normalizePhone(pc.getString(0) ?: "")
                        }
                    }
                }
            }
        }
    }

    val permUiState by vm.permissionUiState.collectAsStateWithLifecycle()
    val contactsPermState = permUiState.stateFor(com.example.permissions.AppPermissionId.READ_CONTACTS)

    val contactPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val activity = context.findActivity()
        val updated = vm.onPermissionResult(Manifest.permission.READ_CONTACTS, granted, activity)
        if (granted) {
            contactPickerLauncher.launch(null)
        } else {
            val permDenied = updated?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED
            vm.postMessage(
                if (strings.isArabic) {
                    if (permDenied) "صلاحية جهات الاتصال مرفوضة نهائياً؛ يمكنك الإدخال يدوياً أو فتح الإعدادات."
                    else "يرجى منح صلاحية جهات الاتصال للاختيار أو أدخل البيانات يدوياً."
                } else {
                    if (permDenied) "Contacts permission permanently denied; enter manually or enable in Android Settings."
                    else "Contacts permission denied; enter customer details manually."
                }
            )
        }
    }

    fun performSave() {
        if (isEdit && existingCustomer != null) {
            vm.updateCustomer(
                existingCustomer!!.copy(
                    fullName = fullName,
                    phone = phone,
                    altPhone = altPhone,
                    address = address,
                    companyName = companyName,
                    category = category,
                    notes = notes,
                    dueDateMillis = dueDateMillis,
                    isOptedOutSms = isOptedOutSms,
                    status = if (isArchived) CustomerStatus.ARCHIVED.name else CustomerStatus.ACTIVE.name
                )
            ) { onDone(customerId) }
        } else {
            val opening = Formatters.parseAmount(openingBalanceText) ?: 0.0
            vm.addCustomer(
                CustomerEntity(
                    fullName = fullName,
                    phone = phone,
                    altPhone = altPhone,
                    address = address,
                    companyName = companyName,
                    category = category,
                    notes = notes,
                    dueDateMillis = dueDateMillis,
                    isOptedOutSms = isOptedOutSms
                ),
                openingBalance = opening
            ) { newId -> onDone(newId) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isEdit) strings.editCustomer else strings.addCustomer,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("${strings.fullName} *") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_name_input")
                        )
                        IconButton(
                            onClick = {
                                when {
                                    vm.permissionManager.hasContactsPermission() -> contactPickerLauncher.launch(null)
                                    contactsPermState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED -> {
                                        com.example.permissions.AndroidSettingsManager.openAppSettings(context)
                                    }
                                    else -> {
                                        vm.markPermissionRequested(Manifest.permission.READ_CONTACTS)
                                        contactPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("customer_pick_contact_btn")
                        ) {
                            Icon(Icons.Default.Contacts, contentDescription = "Pick Contact", tint = MaterialTheme.colorScheme.primary)
                        }
                    }

                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("${strings.phoneNumber} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_phone_input")
                    )

                    OutlinedTextField(
                        value = altPhone,
                        onValueChange = { altPhone = it },
                        label = { Text(strings.altPhone) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = companyName,
                        onValueChange = { companyName = it },
                        label = { Text(strings.companyName) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(strings.address) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(strings.category) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DatePickerField(
                        label = strings.dueDate,
                        selectedMillis = dueDateMillis,
                        onDateSelected = { dueDateMillis = it }
                    )

                    if (!isEdit) {
                        OutlinedTextField(
                            value = openingBalanceText,
                            onValueChange = { openingBalanceText = it },
                            label = { Text(strings.openingBalance) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (strings.isArabic) "إلغاء استقبال رسائل SMS" else "Opt out of SMS reminders")
                        Switch(checked = isOptedOutSms, onCheckedChange = { isOptedOutSms = it })
                    }

                    if (isEdit) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (strings.isArabic) "أرشفة العميل" else "Archive customer")
                            Switch(checked = isArchived, onCheckedChange = { isArchived = it })
                        }
                    }

                    PrimaryActionButton(
                        text = strings.save,
                        onClick = {
                            scope.launch {
                                val similar = vm.findSimilarCustomers(fullName, phone, customerId)
                                if (similar.isNotEmpty()) {
                                    similarDuplicates = similar
                                    showDuplicateDialog = true
                                } else {
                                    performSave()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_customer_button")
                    )
                }
            }
        }
    }

    if (showDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateDialog = false },
            title = { Text(if (strings.isArabic) "سجل عميل مشابه" else "Similar Customer Found") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (strings.isArabic) "يوجد عملاء مطابقون بالاسم أو رقم الهاتف:" else "Found existing customer(s) with matching name or phone:")
                    similarDuplicates.forEach { dup ->
                        Text("• ${dup.fullName} (${dup.phone})", fontWeight = FontWeight.Bold)
                    }
                    Text(if (strings.isArabic) "هل تريد مراجعة البيانات أم المتابعة بالحفظ؟" else "Review existing record or proceed anyway?")
                }
            },
            confirmButton = {
                Button(onClick = {
                    showDuplicateDialog = false
                    performSave()
                }) { Text(if (strings.isArabic) "حفظ على أي حال" else "Save Anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun CustomerDetailsScreen(
    vm: MainViewModel,
    customerId: Long,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val summary by vm.observeCustomer(customerId).collectAsStateWithLifecycle(initialValue = null)
    val transactions by vm.observeCustomerTransactions(customerId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allSmsLogs by vm.smsLogs.collectAsStateWithLifecycle()
    val customerSms = remember(allSmsLogs, customerId) { allSmsLogs.filter { it.customerId == customerId } }
    val currency = vm.currentCurrencySymbol()

    val cs = summary
    if (cs == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(title = strings.loading, subtitle = "")
        }
        return
    }
    val c = cs.customer

    var showEditBalanceDialog by remember { mutableStateOf(false) }
    var balanceEditExactMode by remember { mutableStateOf(true) }
    var adjIsDebit by remember { mutableStateOf(true) }
    var balanceInput by remember { mutableStateOf("") }
    var balanceReason by remember { mutableStateOf("") }

    var showQuickEditDialog by remember { mutableStateOf(false) }
    var quickName by remember { mutableStateOf("") }
    var quickPhone by remember { mutableStateOf("") }

    var editingTx by remember { mutableStateOf<com.example.models.TransactionEntity?>(null) }
    var txAmountInput by remember { mutableStateOf("") }
    var txDescInput by remember { mutableStateOf("") }
    var txNotesInput by remember { mutableStateOf("") }
    var deletingTx by remember { mutableStateOf<com.example.models.TransactionEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                title = "${c.fullName} (${cs.debtTier.name})",
                subtitle = "${c.phone} • ${c.accountNumber.ifBlank { "ACC-${c.id}" }} • ${c.category}",
                primaryLabel = strings.currentBalance,
                primaryValue = Formatters.formatAmount(cs.currentBalance, currency)
            ) {
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${strings.totalDebts}: ${Formatters.formatAmount(cs.totalDebts, currency)}", color = colorWhiteSoft())
                    Text("${strings.totalPayments}: ${Formatters.formatAmount(cs.totalPayments, currency)}", color = colorWhiteSoft())
                }
            }
        }

        // Customer Account Details Actions (including Edit Balance & Edit Name/Phone)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryActionButton(
                        text = strings.recordDebt,
                        icon = Icons.Default.PostAdd,
                        containerColor = semantic.danger,
                        onClick = { onNavigate(RecordDebtRoute(c.id)) },
                        modifier = Modifier.weight(1f).testTag("detail_record_debt_btn")
                    )
                    PrimaryActionButton(
                        text = strings.recordPayment,
                        icon = Icons.Default.Payments,
                        containerColor = semantic.success,
                        onClick = { onNavigate(RecordPaymentRoute(c.id)) },
                        modifier = Modifier.weight(1f).testTag("detail_record_payment_btn")
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = if (strings.isArabic) "إنشاء فاتورة" else "Create Invoice",
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = { onNavigate(InvoicesRoute(customerId = c.id, openNewForm = true)) },
                        modifier = Modifier.weight(1f).testTag("detail_create_invoice_btn")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "سند قبض" else "Receipt Bond",
                        icon = Icons.Default.Payments,
                        onClick = { onNavigate(VouchersRoute(customerId = c.id, voucherType = "RECEIPT", openNewForm = true)) },
                        modifier = Modifier.weight(1f).testTag("detail_receipt_bond_btn")
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = if (strings.isArabic) "تعديل الرصيد" else "Edit Balance",
                        icon = Icons.Default.Edit,
                        onClick = {
                            balanceEditExactMode = true
                            balanceInput = cs.currentBalance.toString()
                            balanceReason = ""
                            showEditBalanceDialog = true
                        },
                        modifier = Modifier.weight(1f).testTag("edit_balance_button")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "الاسم والهاتف" else "Name & Phone",
                        icon = Icons.Default.Edit,
                        onClick = {
                            quickName = c.fullName
                            quickPhone = c.phone
                            showQuickEditDialog = true
                        },
                        modifier = Modifier.weight(1f).testTag("quick_edit_customer_btn")
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = strings.sendSms,
                        icon = Icons.Default.Sms,
                        onClick = { onNavigate(SmsSingleRoute(c.id)) },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryActionButton(
                        text = strings.call,
                        icon = Icons.Default.Call,
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_DIAL, "tel:${c.phone}".toUri()))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = strings.editCustomer,
                        icon = Icons.Default.Edit,
                        onClick = { onNavigate(EditCustomerRoute(c.id)) },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryActionButton(
                        text = strings.accountStatements,
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = { onNavigate(AccountStatementRoute(c.id)) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = strings.share,
                        icon = Icons.Default.Share,
                        onClick = {
                            val statementText = buildString {
                                appendLine("${strings.accountStatements}: ${c.fullName} (${c.phone})")
                                appendLine("${strings.totalDebts}: ${Formatters.formatAmount(cs.totalDebts, currency)}")
                                appendLine("${strings.totalPayments}: ${Formatters.formatAmount(cs.totalPayments, currency)}")
                                appendLine("${strings.currentBalance}: ${Formatters.formatAmount(cs.currentBalance, currency)}")
                            }
                            vm.pdfGenerator.shareText(statementText, strings.share)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryActionButton(
                        text = strings.exportPdf,
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = { onNavigate(AccountStatementRoute(c.id)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (customerSms.isNotEmpty()) {
            item {
                Text(if (strings.isArabic) "رسائل العميل (${customerSms.size})" else "Customer SMS History (${customerSms.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(customerSms.take(5), key = { "sms_${it.id}" }) { log ->
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${log.direction} • ${Formatters.formatDateTime(log.sentAtMillis, strings.isArabic)}", style = MaterialTheme.typography.labelSmall)
                            Text(log.messageBody, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        StatusPill(log.status, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                }
            }
        }

        item {
            Text(strings.transactionHistory, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        if (transactions.isEmpty()) {
            item {
                EmptyStateCard(title = strings.noDataYet, subtitle = if (strings.isArabic) "لا توجد معاملات لهذا العميل بعد" else "No transactions recorded yet")
            }
        } else {
            items(transactions.reversed(), key = { it.id }) { tx ->
                val isPay = tx.type == TransactionType.PAYMENT.name ||
                    tx.type == TransactionType.TRANSFER_PAYMENT.name ||
                    tx.type == TransactionType.ADJUSTMENT_CREDIT.name
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.description.ifBlank { tx.type }, fontWeight = FontWeight.Bold)
                            Text(
                                "${Formatters.formatDate(tx.dateMillis, strings.isArabic)} • ${tx.type}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (tx.notes.isNotBlank()) {
                                Text(tx.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = (if (isPay) "-" else "+") + Formatters.formatAmount(tx.amount, currency),
                                    color = if (isPay) semantic.success else semantic.danger,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${if (strings.isArabic) "الرصيد بعد" else "Bal"}: ${Formatters.formatAmount(tx.balanceAfter, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                editingTx = tx
                                txAmountInput = tx.amount.toString()
                                txDescInput = tx.description
                                txNotesInput = tx.notes
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = if (strings.isArabic) "تعديل" else "Edit", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { deletingTx = tx }) {
                                Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(top = 6.dp), color = semantic.cardBorder.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (showEditBalanceDialog) {
        val parsed = Formatters.parseAmount(balanceInput)
        val previewBal = when {
            parsed == null -> cs.currentBalance
            balanceEditExactMode -> parsed
            adjIsDebit -> cs.currentBalance + parsed
            else -> cs.currentBalance - parsed
        }
        AlertDialog(
            onDismissRequest = { showEditBalanceDialog = false },
            title = { Text(if (strings.isArabic) "تعديل رصيد العميل" else "Edit Customer Balance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${strings.currentBalance}: ${Formatters.formatAmount(cs.currentBalance, currency)}", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = balanceEditExactMode,
                            onClick = {
                                balanceEditExactMode = true
                                balanceInput = cs.currentBalance.toString()
                            },
                            label = { Text(if (strings.isArabic) "تعيين الرصيد" else "Set Exact") }
                        )
                        FilterChip(
                            selected = !balanceEditExactMode,
                            onClick = {
                                balanceEditExactMode = false
                                balanceInput = ""
                            },
                            label = { Text(if (strings.isArabic) "تسوية (+/-)" else "Adjust (+/-)") }
                        )
                    }
                    if (!balanceEditExactMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = adjIsDebit, onClick = { adjIsDebit = true }, label = { Text(if (strings.isArabic) "زيادة (+)" else "Debit (+)") })
                            FilterChip(selected = !adjIsDebit, onClick = { adjIsDebit = false }, label = { Text(if (strings.isArabic) "تخفيض (-)" else "Credit (-)") })
                        }
                    }
                    OutlinedTextField(
                        value = balanceInput,
                        onValueChange = { balanceInput = it },
                        label = { Text(if (balanceEditExactMode) (if (strings.isArabic) "الرصيد الجديد" else "New Balance") else strings.amount) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_balance_amount_input")
                    )
                    OutlinedTextField(
                        value = balanceReason,
                        onValueChange = { balanceReason = it },
                        label = { Text(if (strings.isArabic) "سبب التعديل" else "Adjustment Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "${if (strings.isArabic) "الرصيد الناتج" else "Resulting Balance"}: ${Formatters.formatAmount(previewBal, currency)}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val v = Formatters.parseAmount(balanceInput)
                    if (v == null) {
                        vm.postMessage(if (strings.isArabic) "أدخل قيمة صحيحة" else "Enter a valid number")
                    } else if (balanceEditExactMode) {
                        vm.editCustomerBalance(c.id, v, balanceReason) { showEditBalanceDialog = false }
                    } else {
                        vm.recordBalanceAdjustment(c.id, v, adjIsDebit, balanceReason) { showEditBalanceDialog = false }
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditBalanceDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showQuickEditDialog) {
        AlertDialog(
            onDismissRequest = { showQuickEditDialog = false },
            title = { Text(if (strings.isArabic) "تعديل الاسم ورقم الهاتف" else "Edit Name & Phone") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quickName,
                        onValueChange = { quickName = it },
                        label = { Text("${strings.fullName} *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("quick_edit_name_input")
                    )
                    OutlinedTextField(
                        value = quickPhone,
                        onValueChange = { quickPhone = it },
                        label = { Text("${strings.phoneNumber} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("quick_edit_phone_input")
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateCustomer(c.copy(fullName = quickName, phone = quickPhone)) {
                        showQuickEditDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showQuickEditDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    editingTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { editingTx = null },
            title = { Text(if (strings.isArabic) "تعديل المعاملة" else "Edit Transaction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = txAmountInput,
                        onValueChange = { txAmountInput = it },
                        label = { Text("${strings.amount} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = txDescInput,
                        onValueChange = { txDescInput = it },
                        label = { Text(strings.description) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = txNotesInput,
                        onValueChange = { txNotesInput = it },
                        label = { Text(strings.notes) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = Formatters.parseAmount(txAmountInput)
                    if (amt == null || amt <= 0.0) {
                        vm.postMessage(if (strings.isArabic) "أدخل مبلغاً أكبر من صفر" else "Enter valid amount")
                    } else {
                        vm.editTransaction(tx.id, amt, tx.dateMillis, txDescInput, txNotesInput) {
                            editingTx = null
                        }
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingTx = null }) { Text(strings.cancel) }
            }
        )
    }

    deletingTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { deletingTx = null },
            title = { Text(if (strings.isArabic) "تأكيد حذف المعاملة" else "Delete Transaction") },
            text = {
                Text(
                    if (strings.isArabic) "سيتم حذف المعاملة (${Formatters.formatAmount(tx.amount, currency)}) وإعادة احتساب رصيد العميل تلقائياً."
                    else "This will delete the transaction (${Formatters.formatAmount(tx.amount, currency)}) and recalculate the customer's running balance."
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.deleteTransaction(tx.id)
                    deletingTx = null
                }) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deletingTx = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun colorWhiteSoft() = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f)
