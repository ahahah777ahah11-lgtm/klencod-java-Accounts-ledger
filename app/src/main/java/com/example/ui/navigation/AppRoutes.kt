package com.example.ui.navigation

import kotlinx.serialization.Serializable

// Original 30 Screens Mapped to Type-Safe Serializable Navigation Routes
@Serializable object HomeRoute                      // 1. Home Screen
@Serializable object DashboardRoute                 // 2. Financial Dashboard
@Serializable object CustomersRoute                 // 3. Customer List
@Serializable object AddCustomerRoute               // 4. Add Customer
@Serializable data class EditCustomerRoute(val customerId: Long) // 5. Edit Customer Information
@Serializable data class CustomerDetailsRoute(val customerId: Long) // 6. Customer Account Details
@Serializable data class RecordDebtRoute(val customerId: Long = -1L) // 7. Record New Debt
@Serializable data class RecordPaymentRoute(val customerId: Long = -1L) // 8. Record Payment
@Serializable object TransactionsRoute              // 9. Transaction History
@Serializable object CustomerBalancesRoute          // 10. Customer Balances
@Serializable object OverdueDebtsRoute              // 11. Overdue Debts
@Serializable data class SmsSingleRoute(val customerId: Long = -1L) // 12. SMS Messaging
@Serializable object SmsBulkRoute                   // 13. Bulk SMS Messaging (Batch SMS <= 20)
@Serializable object TransfersRoute                 // 14. Incoming Transfers
@Serializable data class InvoicesRoute(val customerId: Long = -1L, val openNewForm: Boolean = false) // 15. Invoices
@Serializable data class VouchersRoute(val customerId: Long = -1L, val voucherType: String = "RECEIPT", val openNewForm: Boolean = false) // 16. Payment & Disbursement Vouchers
@Serializable object AccountsRoute                  // 17. Account Management
@Serializable data class ProductsRoute(val preselectedSupplierId: Long = -1L) // 18. Product / Item Entry & Management
@Serializable object InventoryRoute                 // 19. Inventory Management
@Serializable object CurrenciesRoute                // 20. Currency Management
@Serializable object ExpensesIncomeRoute            // 21. Expenses and Income
@Serializable object ReportsRoute                   // 22. Financial Reports
@Serializable data class AccountStatementRoute(val customerId: Long = -1L) // 23. Account Statements
@Serializable object DbImportRoute                  // 24. Database Import
@Serializable object ExcelCsvImportRoute            // 25. Excel and CSV Import
@Serializable object DataExportRoute                // 26. Data Export
@Serializable object BackupRestoreRoute             // 27. Backup and Restore
@Serializable object SettingsRoute                  // 28. Settings
@Serializable object SmsTemplatesRoute              // 29. SMS Template Management
@Serializable object ImportLogsRoute                // 30. Import History and Error Logs
@Serializable object OperationsHubRoute             // Hub connecting Operations modules
@Serializable object MoreHubRoute                   // Hub connecting Reports, Import/Export & Settings

// v2 Advanced Screens
@Serializable object CustomerGroupsRoute            // 31. Reusable Customer Groups
@Serializable data class BatchSmsRoute(val batchId: Long = -1L) // 32. Batch SMS Controller & Execution
@Serializable object SmsHubRoute                    // 33. Comprehensive SMS Management Center
@Serializable object RemindersCenterRoute           // 34. Automatic 3-Phase Financial Reminder Center
@Serializable object AppearanceCustomizerRoute      // 35. Advanced Themes, Colors & Icons Customizer
@Serializable object PermissionsRoute               // 36. Dedicated Permissions Manager
@Serializable object NotificationsCenterRoute       // 37. Enhanced Notification Center & Inbox
@Serializable object GlobalSearchRoute              // 38. Global Search across Customers, Transactions, SMS, Transfers & Invoices
@Serializable object OcrScannerRoute                // 39. Paper Invoice & Record OCR Scanner
@Serializable object AccountingStatementsRoute      // 40. Financial Statements (P&L, Balance Sheet, Trial Balance, Aging, Cash Flow, Journal)
@Serializable object CloudSyncRoute                 // 41. Cloud Sync (Firestore, Google Drive & Daily Auto-Backups)
@Serializable object SuppliersRoute                 // 42. Supplier Management & Item Assignment
@Serializable object ItemsExcelImportRoute          // 43. Excel Items / Products Import
@Serializable object SupplierInvoicesRoute          // 44. Supplier Purchase Invoices & Photos
@Serializable object EmployeeSalariesRoute          // 45. Employee Salaries & Payroll
@Serializable object AnnualInventoryClosureRoute    // 46. Annual Inventory Closure
@Serializable object BarcodeScannerRoute            // 47. Barcode Scanner Camera
