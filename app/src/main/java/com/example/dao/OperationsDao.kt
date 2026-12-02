package com.example.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.models.AccountEntity
import com.example.models.CategoryBudgetEntity
import com.example.models.CurrencyEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.ProductEntity
import com.example.models.RecurringInvoiceEntity
import com.example.models.SupplierEntity
import com.example.models.EmployeeEntity
import com.example.models.SupplierInvoiceEntity
import com.example.models.AnnualInventoryClosureEntity
import com.example.models.TransferEntity
import com.example.models.VoucherEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OperationsDao {
    // Transfers
    @Query("SELECT * FROM transfers ORDER BY dateMillis DESC, id DESC")
    fun observeAllTransfers(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY id ASC")
    suspend fun getAllTransfersOnce(): List<TransferEntity>

    @Query("SELECT COUNT(*) FROM transfers WHERE company = :company AND LOWER(TRIM(referenceNumber)) = LOWER(TRIM(:referenceNumber))")
    suspend fun countTransferDuplicate(company: String, referenceNumber: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransfer(transfer: TransferEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTransfersReplace(items: List<TransferEntity>)

    @Update
    suspend fun updateTransfer(transfer: TransferEntity)

    // Accounts
    @Query("SELECT * FROM accounts ORDER BY isDefault DESC, id ASC")
    fun observeAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun getAllAccountsOnce(): List<AccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllAccountsReplace(items: List<AccountEntity>)

    @Update
    suspend fun updateAccount(account: AccountEntity)

    // Currencies
    @Query("SELECT * FROM currencies ORDER BY isBase DESC, code ASC")
    fun observeAllCurrencies(): Flow<List<CurrencyEntity>>

    @Query("SELECT * FROM currencies ORDER BY id ASC")
    suspend fun getAllCurrenciesOnce(): List<CurrencyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCurrency(currency: CurrencyEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCurrenciesReplace(items: List<CurrencyEntity>)

    @Update
    suspend fun updateCurrency(currency: CurrencyEntity)

    @Query("UPDATE currencies SET isBase = CASE WHEN code = :baseCode THEN 1 ELSE 0 END")
    suspend fun setBaseCurrency(baseCode: String)

    // Suppliers
    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE ASC")
    fun observeAllSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY id ASC")
    suspend fun getAllSuppliersOnce(): List<SupplierEntity>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: Long): SupplierEntity?

    @Query("SELECT * FROM suppliers WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findSupplierByName(name: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: SupplierEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSuppliersReplace(items: List<SupplierEntity>)

    @Update
    suspend fun updateSupplier(supplier: SupplierEntity)

    @Delete
    suspend fun deleteSupplier(supplier: SupplierEntity)

    // Products & Inventory
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE ASC")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE supplierId = :supplierId ORDER BY name COLLATE NOCASE ASC")
    fun observeProductsBySupplier(supplierId: Long): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY id ASC")
    suspend fun getAllProductsOnce(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getProductById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findProductByName(name: String): ProductEntity?

    @Query("SELECT * FROM products WHERE sku != '' AND LOWER(TRIM(sku)) = LOWER(TRIM(:sku)) LIMIT 1")
    suspend fun findProductBySku(sku: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllProductsReplace(items: List<ProductEntity>)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    @Query("UPDATE products SET supplierName = :supplierName WHERE supplierId = :supplierId")
    suspend fun updateProductsSupplierName(supplierId: Long, supplierName: String)

    @Query("DELETE FROM products WHERE importSourceKey = :sourceKey")
    suspend fun deleteProductsByImportSource(sourceKey: String): Int

    @Query("SELECT * FROM inventory_movements ORDER BY dateMillis DESC, id DESC")
    fun observeInventoryMovements(): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements ORDER BY id ASC")
    suspend fun getAllInventoryMovementsOnce(): List<InventoryMovementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInventoryMovement(movement: InventoryMovementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllInventoryMovementsReplace(items: List<InventoryMovementEntity>)

    // Invoices
    @Query("SELECT * FROM invoices ORDER BY dateMillis DESC, id DESC")
    fun observeAllInvoices(): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices ORDER BY id ASC")
    suspend fun getAllInvoicesOnce(): List<InvoiceEntity>

    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    suspend fun getInvoiceById(id: Long): InvoiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInvoice(invoice: InvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllInvoicesReplace(items: List<InvoiceEntity>)

    @Update
    suspend fun updateInvoice(invoice: InvoiceEntity)

    @Query("UPDATE invoices SET customerName = :customerName WHERE customerId = :customerId")
    suspend fun updateInvoiceCustomerName(customerId: Long, customerName: String)

    @Query("DELETE FROM invoices WHERE id = :id")
    suspend fun deleteInvoiceById(id: Long)

    // Vouchers
    @Query("SELECT * FROM vouchers ORDER BY dateMillis DESC, id DESC")
    fun observeAllVouchers(): Flow<List<VoucherEntity>>

    @Query("SELECT * FROM vouchers ORDER BY id ASC")
    suspend fun getAllVouchersOnce(): List<VoucherEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoucher(voucher: VoucherEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllVouchersReplace(items: List<VoucherEntity>)

    @Query("DELETE FROM vouchers WHERE id = :id")
    suspend fun deleteVoucherById(id: Long)

    // Expenses & Income
    @Query("SELECT * FROM expenses_income ORDER BY dateMillis DESC, id DESC")
    fun observeAllExpensesIncome(): Flow<List<ExpenseIncomeEntity>>

    @Query("SELECT * FROM expenses_income ORDER BY id ASC")
    suspend fun getAllExpensesIncomeOnce(): List<ExpenseIncomeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenseIncome(item: ExpenseIncomeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllExpensesIncomeReplace(items: List<ExpenseIncomeEntity>)

    @Update
    suspend fun updateExpenseIncome(item: ExpenseIncomeEntity)

    @Delete
    suspend fun deleteExpenseIncome(item: ExpenseIncomeEntity)

    // Category Budgets
    @Query("SELECT * FROM category_budgets ORDER BY categoryName COLLATE NOCASE ASC")
    fun observeAllCategoryBudgets(): Flow<List<CategoryBudgetEntity>>

    @Query("SELECT * FROM category_budgets ORDER BY id ASC")
    suspend fun getAllCategoryBudgetsOnce(): List<CategoryBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategoryBudget(budget: CategoryBudgetEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCategoryBudgetsReplace(items: List<CategoryBudgetEntity>)

    @Update
    suspend fun updateCategoryBudget(budget: CategoryBudgetEntity)

    @Query("DELETE FROM category_budgets WHERE id = :id")
    suspend fun deleteCategoryBudgetById(id: Long)

    // Recurring Invoices
    @Query("SELECT * FROM recurring_invoices ORDER BY dayOfMonth ASC, id DESC")
    fun observeAllRecurringInvoices(): Flow<List<RecurringInvoiceEntity>>

    @Query("SELECT * FROM recurring_invoices ORDER BY id ASC")
    suspend fun getAllRecurringInvoicesOnce(): List<RecurringInvoiceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringInvoice(item: RecurringInvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllRecurringInvoicesReplace(items: List<RecurringInvoiceEntity>)

    @Update
    suspend fun updateRecurringInvoice(item: RecurringInvoiceEntity)

    @Query("DELETE FROM recurring_invoices WHERE id = :id")
    suspend fun deleteRecurringInvoiceById(id: Long)

    @Query("SELECT COUNT(*) FROM invoices WHERE customerId = :customerId")
    suspend fun countInvoicesForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM vouchers WHERE customerId = :customerId")
    suspend fun countVouchersForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM transfers WHERE linkedCustomerId = :customerId")
    suspend fun countTransfersForCustomer(customerId: Long): Int

    @Query("SELECT * FROM products WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getProductsByImportBatch(batchId: String): List<ProductEntity>

    @Query("SELECT COUNT(*) FROM inventory_movements WHERE productId = :productId")
    suspend fun countInventoryMovementsForProduct(productId: Long): Int

    @Query("UPDATE products SET isManuallyModified = 1, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun markProductManuallyModified(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnProduct(id: Long)

    // Cleanup for restore
    @Query("DELETE FROM transfers") suspend fun deleteAllTransfers()
    @Query("DELETE FROM accounts") suspend fun deleteAllAccounts()
    @Query("DELETE FROM currencies") suspend fun deleteAllCurrencies()
    @Query("DELETE FROM inventory_movements") suspend fun deleteAllInventoryMovements()
    @Query("DELETE FROM products") suspend fun deleteAllProducts()
    @Query("DELETE FROM suppliers") suspend fun deleteAllSuppliers()
    @Query("DELETE FROM invoices") suspend fun deleteAllInvoices()
    @Query("DELETE FROM vouchers") suspend fun deleteAllVouchers()
    @Query("DELETE FROM expenses_income") suspend fun deleteAllExpensesIncome()
    @Query("DELETE FROM category_budgets") suspend fun deleteAllCategoryBudgets()
    @Query("DELETE FROM recurring_invoices") suspend fun deleteAllRecurringInvoices()

    // Employees & Salaries
    @Query("SELECT * FROM employees ORDER BY name COLLATE NOCASE ASC")
    fun observeAllEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees ORDER BY id ASC")
    suspend fun getAllEmployeesOnce(): List<EmployeeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployee(employee: EmployeeEntity): Long

    @Update
    suspend fun updateEmployee(employee: EmployeeEntity)

    @Delete
    suspend fun deleteEmployee(employee: EmployeeEntity)

    // Supplier Invoices (with photo & bills)
    @Query("SELECT * FROM supplier_invoices ORDER BY dateMillis DESC, id DESC")
    fun observeAllSupplierInvoices(): Flow<List<SupplierInvoiceEntity>>

    @Query("SELECT * FROM supplier_invoices WHERE supplierId = :supplierId ORDER BY dateMillis DESC, id DESC")
    fun observeSupplierInvoicesBySupplier(supplierId: Long): Flow<List<SupplierInvoiceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplierInvoice(invoice: SupplierInvoiceEntity): Long

    @Update
    suspend fun updateSupplierInvoice(invoice: SupplierInvoiceEntity)

    @Delete
    suspend fun deleteSupplierInvoice(invoice: SupplierInvoiceEntity)

    // Annual Inventory Closures
    @Query("SELECT * FROM annual_inventory_closures ORDER BY closedAtMillis DESC")
    fun observeAllInventoryClosures(): Flow<List<AnnualInventoryClosureEntity>>

    @Query("SELECT * FROM annual_inventory_closures WHERE fiscalYear = :fiscalYear LIMIT 1")
    suspend fun getClosureByFiscalYear(fiscalYear: String): AnnualInventoryClosureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInventoryClosure(closure: AnnualInventoryClosureEntity): Long
}
