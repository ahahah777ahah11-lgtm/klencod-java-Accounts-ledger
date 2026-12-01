package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.models.EmployeeEntity
import com.example.models.SupplierEntity
import com.example.models.SupplierInvoiceEntity
import com.example.models.AnnualInventoryClosureEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceEntity
import com.example.ui.MainViewModel
import com.example.utils.Formatters
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeScannerScreen(
    onCodeScanned: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("مسح باركود الفاتورة / Barcode Scanner") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (hasCameraPermission) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        val executor = ContextCompat.getMainExecutor(ctx)

                        cameraProviderFuture.addListener({
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            val scanner = BarcodeScanning.getClient()
                            val analysisExecutor = Executors.newSingleThreadExecutor()

                            val imageAnalyzer = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { analysis ->
                                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                        processImageProxy(scanner, imageProxy) { scannedValue ->
                                            onCodeScanned(scannedValue)
                                        }
                                    }
                                }

                            try {
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageAnalyzer
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }, executor)

                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(260.dp, 120.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = "وجه الكاميرا نحو باركود الفاتورة",
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("إذن الكاميرا مطلوب لمسح الباركود", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("منح إذن الكاميرا")
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
private fun processImageProxy(scanner: com.google.mlkit.vision.barcode.BarcodeScanner, imageProxy: ImageProxy, onResult: (String) -> Unit) {
    val mediaImage = imageProxy.image
    if (mediaImage != null) {
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                for (barcode in barcodes) {
                    barcode.rawValue?.let { value ->
                        if (value.isNotBlank()) {
                            onResult(value)
                        }
                    }
                }
            }
            .addOnFailureListener {
                it.printStackTrace()
            }
            .addOnCompleteListened {
                imageProxy.close()
            }
    } else {
        imageProxy.close()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierInvoicesAndPhotosScreen(
    viewModel: MainViewModel,
    onOpenBarcodeScanner: () -> Unit,
    scannedInvoiceNumber: String?,
    onClearScannedCode: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val suppliers by viewModel.allSuppliersFlow.collectAsState(initial = emptyList())
    val supplierInvoices by viewModel.allSupplierInvoicesFlow.collectAsState(initial = emptyList())

    var showAddDialog by remember { mutableStateOf(false) }
    var selectedSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var invoiceNumber by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(scannedInvoiceNumber) {
        if (!scannedInvoiceNumber.isNullOrBlank()) {
            invoiceNumber = scannedInvoiceNumber
            showAddDialog = true
            onClearScannedCode()
        }
    }

    val cameraImageUri = remember {
        val file = File(context.cacheDir, "supplier_inv_${System.currentTimeMillis()}.jpg")
        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            photoUri = cameraImageUri
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            photoUri = uri
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("فواتير ومستندات الموردين (تصوير الفاتورة)") },
                actions = {
                    IconButton(onClick = onOpenBarcodeScanner) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "مسح باركود")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                invoiceNumber = ""
                amountText = ""
                notes = ""
                photoUri = null
                selectedSupplier = suppliers.firstOrNull()
                showAddDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = "إضافة فاتورة مورد")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (supplierInvoices.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("لا توجد فواتير موردين مصورة أو مسجلة بعد", style = MaterialTheme.typography.bodyLarge)
                            Text("اضغط على زر (+) لإضافة فاتورة وتصوير مستند المورد", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(supplierInvoices) { inv ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(inv.supplierName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(Formatters.formatAmount(inv.amount), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("رقم الفاتورة: ${inv.invoiceNumber}", style = MaterialTheme.typography.bodyMedium)
                            Text("التاريخ: ${Formatters.formatDate(inv.dateMillis, true)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (inv.notes.isNotBlank()) {
                                Text("ملاحظات: ${inv.notes}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (inv.photoPath.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("مرفق صورة الفاتورة للمورد", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("إضافة فاتورة وتصوير مستند المورد") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("المورد:", style = MaterialTheme.typography.bodyMedium)
                    // Simple dropdown or selector for suppliers
                    if (suppliers.isEmpty()) {
                        Text("لا يوجد موظفون أو موردون مسجلون. ياضافة مورد أولاً.", color = MaterialTheme.colorScheme.error)
                    } else {
                        var expanded by remember { mutableStateOf(false) }
                        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedSupplier?.name ?: "اختر المورد")
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            suppliers.forEach { sup ->
                                DropdownMenuItem(
                                    text = { Text(sup.name) },
                                    onClick = {
                                        selectedSupplier = sup
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = invoiceNumber,
                        onValueChange = { invoiceNumber = it },
                        label = { Text("رقم الفاتورة (أو امسح الباركود)") },
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = onOpenBarcodeScanner) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = "مسح باركود")
                            }
                        }
                    )

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("المبلغ الإجمالي") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("ملاحظات الفاتورة") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { takePictureLauncher.launch(cameraImageUri) },
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تصوير الفاتورة")
                        }
                        OutlinedButton(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("من المعرض")
                        }
                    }

                    if (photoUri != null) {
                        Text("تم إرفاق صورة الفاتورة بنجاح", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sup = selectedSupplier
                        val amt = amountText.toDoubleOrNull() ?: 0.0
                        if (sup != null && invoiceNumber.isNotBlank() && amt > 0) {
                            scope.launch {
                                viewModel.addSupplierInvoice(
                                    supplierId = sup.id,
                                    supplierName = sup.name,
                                    invoiceNumber = invoiceNumber,
                                    amount = amt,
                                    photoPath = photoUri?.toString().orEmpty(),
                                    notes = notes
                                )
                                showAddDialog = false
                            }
                        }
                    }
                ) {
                    Text("حفظ وإضافة لحساب المورد")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeSalaryScreen(viewModel: MainViewModel) {
    val scope = rememberCoroutineScope()
    val employees by viewModel.allEmployeesFlow.collectAsState(initial = emptyList())
    var showAddEmployeeDialog by remember { mutableStateOf(false) }
    var showPaySalaryDialog by remember { mutableStateOf(false) }
    var selectedEmployee by remember { mutableStateOf<EmployeeEntity?>(null) }

    var empName by remember { mutableStateOf("") }
    var empPosition by remember { mutableStateOf("") }
    var empSalary by remember { mutableStateOf("") }
    var empPhone by remember { mutableStateOf("") }
    var empNotes by remember { mutableStateOf("") }
    var payAmount by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("إدارة الموظفين والرواتب") })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                empName = ""
                empPosition = ""
                empSalary = ""
                empPhone = ""
                empNotes = ""
                showAddEmployeeDialog = true
            }) {
                Icon(Icons.Default.PersonAdd, contentDescription = "إضافة موظف")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (employees.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Badge, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("لا يوجد موظفون مسجلون بعد", style = MaterialTheme.typography.bodyLarge)
                            Text("اضغط على زر (+) لإضافة موظف جديد ورواتبه", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(employees) { emp ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(emp.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (emp.position.isNotBlank()) {
                                        Text("الوظيفة: ${emp.position}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text("الراتب: ${Formatters.formatAmount(emp.baseSalary)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("الهاتف: ${emp.phone.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        selectedEmployee = emp
                                        payAmount = emp.baseSalary.toString()
                                        showPaySalaryDialog = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("صرف الراتب")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddEmployeeDialog) {
        AlertDialog(
            onDismissRequest = { showAddEmployeeDialog = false },
            title = { Text("إضافة موظف جديد") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = empName, onValueChange = { empName = it }, label = { Text("اسم الموظف") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = empPosition, onValueChange = { empPosition = it }, label = { Text("المسمى الوظيفي") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = empSalary, onValueChange = { empSalary = it }, label = { Text("الراتب الأساسي") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = empPhone, onValueChange = { empPhone = it }, label = { Text("رقم الهاتف") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = empNotes, onValueChange = { empNotes = it }, label = { Text("ملاحظات") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sal = empSalary.toDoubleOrNull() ?: 0.0
                        if (empName.isNotBlank() && sal > 0) {
                            scope.launch {
                                viewModel.addEmployee(empName, empPosition, sal, empPhone, empNotes)
                                showAddEmployeeDialog = false
                            }
                        }
                    }
                ) {
                    Text("حفظ الموظف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddEmployeeDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showPaySalaryDialog && selectedEmployee != null) {
        AlertDialog(
            onDismissRequest = { showPaySalaryDialog = false },
            title = { Text("صرف راتب للموظف: ${selectedEmployee!!.name}") },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = payAmount,
                        onValueChange = { payAmount = it },
                        label = { Text("مبلغ الصرف") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = payAmount.toDoubleOrNull() ?: 0.0
                        if (amt > 0) {
                            scope.launch {
                                viewModel.recordEmployeeSalary(selectedEmployee!!.name, amt, "صرف راتب أساسي / إضافي")
                                showPaySalaryDialog = false
                            }
                        }
                    }
                ) {
                    Text("تأكيد صرف الراتب")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPaySalaryDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnualInventoryClosureScreen(viewModel: MainViewModel) {
    val scope = rememberCoroutineScope()
    val closures by viewModel.allInventoryClosuresFlow.collectAsState(initial = emptyList())
    var showCloseDialog by remember { mutableStateOf(false) }
    var fiscalYearInput by remember { mutableStateOf("2026") }
    var notesInput by remember { mutableStateOf("إغلاق الجرد السنوي اليدوي") }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("إغلاق الجرد السنوي للمستودع") })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCloseDialog = true }) {
                Icon(Icons.Default.Lock, contentDescription = "إغلاق الجرد")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (closures.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Inventory, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("لا توجد عمليات إغلاق جرد سنوي مسجلة بعد", style = MaterialTheme.typography.bodyLarge)
                            Text("اضغط على زر القفل لإجراء عملية إغلاق الجرد السنوي وحساب صافي الأرباح وقيمة البضاعة", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(closures) { closure ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("السنة المالية: ${closure.fiscalYear}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("صافي الربح: ${Formatters.formatAmount(closure.netProfit)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("إجمالي قيمة المخزون: ${Formatters.formatAmount(closure.totalStockValue)}", style = MaterialTheme.typography.bodyMedium)
                            Text("عدد الأصناف: ${closure.totalProductsCount}", style = MaterialTheme.typography.bodySmall)
                            Text("إجمالي المبيعات: ${Formatters.formatAmount(closure.totalSalesAmount)} | إجمالي المصروفات: ${Formatters.formatAmount(closure.totalExpensesAmount)}", style = MaterialTheme.typography.bodySmall)
                            Text("تاريخ الإغلاق: ${Formatters.formatDate(closure.closedAtMillis, true)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showCloseDialog) {
        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            title = { Text("إغلاق الجرد السنوي الجديد") },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fiscalYearInput, onValueChange = { fiscalYearInput = it }, label = { Text("السنة المالية (مثل 2026)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notesInput, onValueChange = { notesInput = it }, label = { Text("ملاحظات الإغلاق") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (fiscalYearInput.isNotBlank()) {
                            scope.launch {
                                viewModel.closeAnnualInventory(fiscalYearInput, notesInput)
                                showCloseDialog = false
                            }
                        }
                    }
                ) {
                    Text("تأكيد إغلاق الجرد السنوي")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloseDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
