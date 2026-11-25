# Project Analysis, Architecture, Schema & Testing Report

## 1. Project Inspection & Package Configuration Report
- **Initial & Upgraded State**: Maintained the existing `namespace = "com.example"` and `applicationId = "com.aistudio.smartledger.k7m2qx"` across all modules (`ui`, `database`, `models`, `dao`, `repositories`, `sms`, `workers`, `reports`, `backup`, `importexport`, `notifications`, `utils`) while upgrading cleanly from Room schema v1 to v2.
- **Non-Destructive Database Migration (`MIGRATION_1_2`)**: All existing v1 customer, debt, payment, transfer, settings, and accounting records are preserved during schema upgrade from version 1 to version 2 without destructive fallback.
- **Configurable Identity**: `app_name` is localized in `res/values/strings.xml` (`Smart Ledger`) and `res/values-ar/strings.xml` (`دفتر الحسابات`), and store/business identity remains dynamically configurable in `SettingsEntity`.

## 2. Architecture & Implemented v2 Modules
- **28-Table Room Database (`AppDatabase` v2)**:
  - Preserved v1 tables: `customers`, `accounts`, `currencies`, `debts`, `payments`, `opening_balances`, `adjustments`, `transactions`, `transfers`, `sms_logs`, `sms_templates`, `reminders`, `app_settings`, `audit_logs`, `backup_history`, `import_history`, `products`, `inventory_movements`, `invoices`, `vouchers`, `expenses_income`.
  - Added v2 tables: `customer_groups`, `sms_batches`, `sms_batch_items`, `scheduled_messages`, `notifications_history`, `notification_preferences`, `technical_error_logs`.
- **Advanced Customer Selection & Batch SMS (`<= 20` per batch)**:
  - Multi-criteria selection (single/multiple/all/outstanding/overdue/balance-range/due-date/category), reusable `CustomerGroupEntity`, and strict `SmsTemplateEngine.divideIntoBatches(..., MAX_BATCH_SIZE = 20)`.
  - `BatchSmsScreen` + `MainViewModel` batch engine supports pause, resume, progress & remaining batch tracking, retry failed only, and explicit authorization dialog before re-sending already processed items.
  - Fresh DB balance lookup (`LedgerRepository.getFreshCustomerSummary`) immediately before preparing each message, supporting all 9 variables including `{تاريخ_الاستحقاق}`.
- **3-Phase Automatic Financial Reminders & Scheduled SMS**:
  - `LedgerRepository.evaluateReminders` computes `BEFORE_DUE`, `ON_DUE`, and `AFTER_DUE` phases strictly from `dueDateMillis` + `overdueDaysGrace`, tracks `daysDelta`, enforces `maxReminderCount` and `minReminderIntervalHours`, excludes opted-out customers, and automatically marks reminders `STOPPED_PAID` when full settlement brings balance `<= 0.005`.
  - `OverdueReminderWorker` evaluates phases, processes due scheduled messages when SMS permission is granted, posts typed channel notifications, and records any failures to `technical_error_logs`.
- **Comprehensive SMS Hub & Default SMS Role Evaluation**:
  - Unified `SmsHubScreen` with Outgoing, Incoming (with manual incoming logger), Scheduled, Failed, Batches, Search/Category filters, and `SmsPerformanceStats`.
  - Honest evaluation of Android `RoleManager.ROLE_SMS` (`SmsManagerService.isDefaultSmsApp()`): recommends Method 1 (`ACTION_SENDTO` zero-permission) and Method 2 (`SEND_SMS` direct background dispatch) over full Default SMS Handler (`ROLE_SMS`), because Google Play restricts `ROLE_SMS` strictly to full system messaging replacement apps.
- **17-Category Settings, Appearance Customizer & Security**:
  - Live-preview `AppearanceCustomizerScreen` supporting 5 presets + custom hex colors, font scale (`0.85x–1.35x`), card style (`FLAT`/`OUTLINED`/`ELEVATED`), corner radius, list density, and 4 Icon Style Packs (`FILLED`, `OUTLINED`, `ROUNDED`, `TWO_TONE`).
  - SHA-256 PIN app lock (`AppLockOverlay`) + API 28+ native `android.hardware.biometrics.BiometricPrompt`, customizable Home shortcuts, and `GlobalSearchScreen`.
- **Permissions Manager & Enhanced Notification Center**:
  - `PermissionsScreen` exposes live permission status, plain-language rationale, runtime request launcher, App Settings deep link, and Google Play compliant SAF/Photo Picker storage explanation.
  - `NotificationsCenterScreen` provides in-app notification inbox, deep-link tap navigation, per-type toggles for all 12 `NotificationType` values, and DND (`dndStartHour..dndEndHour`), sound, vibration, and 3 importance channels (`HIGH`/`DEFAULT`/`LOW`).

## 3. Verification Scope & Environment Notes
- **Android Build (`compile_applet`)**: Succeeded cleanly against `compileSdk 36` / `minSdk 24`.
- **Unit & Robolectric Tests (`:app:testDebugUnitTest`, 15/15 passed, 0 failures, 0 skipped)**:
  - `SmartLedgerRobolectricTest` (7/7): Customer CRUD & archiving, accounting balance formula & overpayment guard, due-date + grace-period overdue calculation, transfer duplicate prevention & confirmation, SMS template validation, Arabic CSV/XLSX/SQLite import, and JSON backup/restore.
  - `AdvancedFeaturesRobolectricTest` (5/5): Non-destructive Room `MIGRATION_1_2` preserving v1 records, batch division strictly capped at `<= 20` recipients across 1/20/40/100 customers, duplicate-resend protection & failed retry, 3-phase reminders (`BEFORE_DUE`, `ON_DUE`, `AFTER_DUE`) with automatic `STOPPED_PAID` on full payment, and scheduled/incoming SMS, DND windows, notification preferences, theme/icon settings, and SHA-256 PIN hashing.
  - `ComposeUiRobolectricTest` (1/1), `ExampleRobolectricTest` (1/1), `ExampleUnitTest` (1/1): Bottom navigation & Compose UI rendering across primary screens.
- Physical hardware SMS carrier delivery, physical fingerprint sensor UX, and live Android emulator/device UI rendering require testing on a physical device or Android Studio emulator.
