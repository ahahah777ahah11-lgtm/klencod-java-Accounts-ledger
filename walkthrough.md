# Security Summary

## Audit Scope
A full code, configuration, persistence, and connectivity audit was conducted across the Smart Ledger Android application (`com.aistudio.smartledger.k7m2qx`, package namespace `com.example`), covering background workers, SMS dispatch flows, Google Drive backup transport, Firebase configuration, Android Auto Backup rules, Room database migrations, and double-entry/running-balance ledger calculations.

## Repaired Issues
1. **Prevented Silent Background SMS Dispatch (`OverdueReminderWorker.kt`, `MainViewModel.kt`, `SmsScreens.kt`)**:
   - **Previous behavior**: When `SEND_SMS` was already granted, `OverdueReminderWorker.doWork()` automatically sent `PENDING` scheduled SMS messages silently in the background via `SmsManagerService.sendDirectSms`.
   - **Fix**: Removed `SmsManagerService` invocation from `OverdueReminderWorker`. Due scheduled messages are now marked `READY_FOR_USER` and surfaced via an in-app and system `SCHEDULED_TASK` notification pointing to `SMS_HUB`, where explicit **Messaging App** (`ACTION_SENDTO`) and **Direct SMS** (gated by `SEND_SMS` runtime permission check) dispatch actions require direct user confirmation.
2. **Runtime Permission Gate in Reminders Center (`AccountingScreens.kt`)**:
   - **Previous behavior**: Single and bulk direct-SMS actions in `RemindersCenterScreen` called `vm.sendBulkDirectSms` / `vm.sendSmsToCustomer(..., SmsMethod.DIRECT_SMS)` without checking/requesting `Manifest.permission.SEND_SMS`.
   - **Fix**: Added an `ActivityResultContracts.RequestPermission()` launcher and explicit permission checks before dispatching `DIRECT_SMS` reminders.
3. **Google Drive Backup Multipart Format & File ID Validation (`GoogleDriveBackupService.kt`)**:
   - **Previous behavior**: Multipart uploads used `MultipartBody.FORM` (`multipart/form-data`) instead of `multipart/related` required by Google Drive API v3, and `existingId`/`fileId` values were interpolated directly into request URLs without character validation.
   - **Fix**: Switched multipart upload type to `multipart/related` and enforced strict regex validation (`^[a-zA-Z0-9._-]+$`, rejecting `..`, `/`, `?`, and whitespace) via `requireSafeDriveFileId` before building upload/download URLs.
4. **BroadcastReceiver Lifecycle Leak Fix (`SmsManagerService.kt`)**:
   - **Previous behavior**: Dynamically registered `BroadcastReceiver` instances for `SMS_SENT` / `SMS_DELIVERED` remained registered permanently if the carrier never delivered a delivery report.
   - **Fix**: Added an `AtomicBoolean`-guarded `unregisterSafely()` helper triggered on radio failure, delivery broadcast, send exception, and a 90-second fallback cleanup timer. Kept `ContextCompat.RECEIVER_NOT_EXPORTED` and `PendingIntent.FLAG_IMMUTABLE`.
5. **Excluded Sensitive Financial Stores from Unencrypted Auto Backup (`backup_rules.xml`, `data_extraction_rules.xml`)**:
   - **Previous behavior**: Default template comments allowed unencrypted Android OS Auto Backup of the local SQLite database, DataStore preferences, and SharedPreferences (including financial ledger records and PIN hashes).
   - **Fix**: Configured explicit `<exclude>` rules for `database`, `file` (`datastore`), and `sharedpref` across both `<full-backup-content>` and `<cloud-backup>`.
6. **Ledger Running-Balance & Document Number Integrity (`LedgerRepository.kt`)**:
   - **Previous behavior**: Backdated `recordDebt`, `recordPayment`, `confirmTransferAsPayment`, and customer-linked `createVoucher` entries did not replay chronological `balanceAfter` values, and timestamp-truncated document numbers could collide within the same millisecond.
   - **Fix**: Added an atomic sequence suffix (`nextDocumentCode`) for invoice, voucher, receipt bond, and account transfer numbers, and invoked `recalculateCustomerRunningBalancesInternal(customerId)` inside database transactions after ledger mutations.

## Verified Existing Safeguards
- **Database Migrations**: Room v6 (`AppDatabase.kt`) defines explicit non-destructive `MIGRATION_1_2` through `MIGRATION_5_6` with zero destructive fallback.
- **Biometric & PIN Access Control**: `MainActivity.kt` and `MainViewModel.kt` lock startup and background resumes (`>= 1500ms`) and gate sensitive routes (`DashboardRoute`, `AccountingStatementsRoute`, `AccountStatementRoute`, `BackupRestoreRoute`, `CloudSyncRoute`) via `BiometricAuthHelper`.
- **Google Play Storage Compliance**: Zero broad media permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`); media selection uses the Android Photo Picker.

---

## PoC Verification

### 1. Background SMS Prevention Verification
- **Test**: `AuditSecurityAndLedgerRobolectricTest.overdue worker never sends background sms even with permission and flags scheduled message for user`
- **Trace**:
  1. Granted `Manifest.permission.SEND_SMS` on the Robolectric `Application` shadow.
  2. Created an active customer and inserted a `ScheduledMessageEntity` with `scheduledAtMillis` in the past and `status = "PENDING"`.
  3. Executed `OverdueReminderWorker.executeReminderAndSchedulePass(context, db)`.
  4. Verified `db.messagingDao().getAllSmsLogsOnce()` remained empty (zero background SMS dispatches), `ScheduledMessageEntity.status` updated to `"READY_FOR_USER"`, and a `NotificationType.SCHEDULED_TASK` item was created targeting `SMS_HUB`.

### 2. Google Drive Multipart Type & Path-Traversal Rejection
- **Test**: `AuditSecurityAndLedgerRobolectricTest.google drive backup service uses multipart related and rejects invalid file ids`
- **Trace**:
  1. Injected an OkHttp `Interceptor` into `GoogleDriveBackupService` capturing request metadata on `uploadOrUpdateBackup(...)`.
  2. Verified the outgoing `Content-Type` header begins with `multipart/related`.
  3. Invoked `downloadBackupJson` with `"../../etc/passwd"`, `"abc/def?alt=json"`, and `"   "`, confirming `Result.isFailure == true` before any HTTP request is issued.

### 3. Chronological Running Balance & Unique Document Numbers
- **Test**: `AuditSecurityAndLedgerRobolectricTest.backdated transactions recalculate chronological running balance and rapid docs do not collide`
- **Trace**:
  1. Recorded a debt of `500.0` at Day 3, a backdated debt of `200.0` at Day 1, and a backdated payment of `150.0` at Day 2.
  2. Queried `accountingDao.getTransactionsForCustomerOnce(custId)` ordered by `dateMillis ASC, id ASC` and confirmed `balanceAfter` values are `200.0` (Day 1), `50.0` (Day 2), and `550.0` (Day 3).
  3. Issued consecutive `createInvoice` and `createVoucher` calls back-to-back and confirmed distinct `invoiceNumber` and `voucherNumber` identifiers.

### 4. Automated Build, Lint & Suite Execution
- `:app:compileDebugKotlin` (`compile_applet`): **Passed**
- `:app:testDebugUnitTest` (offline Robolectric SDK 36 + JVM unit tests): **58 tests run across 14 test suites — 58 passed, 0 failed, 0 skipped**
- `:app:assembleDebug`: **Passed** (`app/build/outputs/apk/debug/app-debug.apk`, 82 MB)
- `:app:compileDebugAndroidTestKotlin`: **Passed**
- `:app:lintDebug` / `:app:lint` (`lint_applet`): **Passed**
