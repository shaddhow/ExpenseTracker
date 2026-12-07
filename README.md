# SpendSnap

*Snap it. Track it.* A modern Android personal expense & income tracker built with Kotlin, SQLite, Firebase, and Gemini AI, featuring an **Obsidian & Fresh Lime** dual-theme UI, Plus Jakarta Sans typography, and BDT (`৳`) currency support.

## Features

- **Dashboard (`DashboardFragment`):**
  - Time-aware greeting (`Good morning` / `Good afternoon` / `Good evening` / `Good night`) with a live, data-driven daily spending insight.
  - Live monthly balance card with budget percentage pill and clickable **Income** / **Expenses** chips.
  - 7-day (`Sat–Fri`) weekly spending bar chart with distinct per-day gradient colors and a tap-to-inspect **Day Transactions** bottom sheet.
  - Quick action tiles (`Add ৳`, `AI Scan`, `Budget`, `Insights`) and a `NestedScrollView` **Recent** list with **See all transactions** below.
- **Smart Entry (`AI Scan`, `Voice Log`, `Paste SMS`):**
  - **AI Scan (`SmartSnapAnalyzer`):** Hybrid **Firebase AI (`gemini-2.5-flash`)** + offline **Google ML Kit Image Labeling** fallback. Snap any item or receipt to auto-detect title, category, and visible price.
  - **Voice Log (`SmartVoiceParser`):** Speak multiple items naturally in English, Banglish, or Bangla and save them all in one tap from the **Voice Log Review** sheet.
  - **Wallet & Bank Tracker (`MfsTransactionParser`, `MfsNotificationListenerService`):** Supports **bKash, Nagad, Rocket, Upay, CellFin, Tap** & **BD Banks** (`Cash Out` + Fee, `Payment`, `Pay Bill`, `Send Money`, `Cash In`) via **Paste SMS** or live notification auto-detect with `TrxID` duplicate protection.
- **Smart Icon Search & AI SVG Generator (`SmartIconResolver`, `LucideVectorDrawable`):**
  - Instant offline keyword matching across bundled vector icons, online search across **Lucide & Tabler** (`6,500+` stroke icons via Iconify), and **Gemini AI** keyword/SVG generation fallback.
- **Add / Edit Transaction (`AddExpenseActivity`):**
  - Supports **Expense**, **Income**, and **Transfer** types, 8 categories (`Food`, `Transport`, `Shopping`, `Bills`, `Leisure`, `Education`, `Health`, `Other`), custom icon picker, date picker, and automatic keyboard scroll (`InsetsExt`).
- **History (`HistoryFragment`):**
  - Searchable, filterable (`All`, `Expense`, `Income`) transaction list with **collapsible day groups** (showing entry count and daily total), transaction action sheet (Edit, Change icon, Delete), and **Undo** snackbar.
- **Analytics (`NotificationsFragment` & `DonutChartView`):**
  - Interactive `DonutChartView` with rounded capsule arcs, sweep animation, and category breakdown across **Week**, **Month**, and **Year** periods, plus Key Metrics (`Daily avg`, `Top category`, `Monthly budget`).
- **Swipeable Navigation & Haptics (`MainActivity`, `CurvedBottomNavView`, `HapticHelper`):**
  - Horizontally swipeable 4-tab `ViewPager2` (`Home`, `History`, `Analytics`, `Profile`) synced with an animated `CurvedBottomNavView` and configurable haptic feedback.
- **Profile & Settings (`ProfileFragment`):**
  - Inline display name editing, circular profile photo persistence (Camera / Gallery / Remove), and Quick Stats (`Entries`, `Budget used`, `Net balance`).
  - Google Sign-In & two-way Cloud Firestore sync (`AuthManager`, `CloudSyncManager`), plus Guest / Offline mode.
  - Dark mode switch, Monthly budget editor with preset chips, Daily reminder toggle (`8:30 PM`), Haptic feedback toggle, **Log out** (returning to `WelcomeActivity`), and **Reset all data** in the Data section.
- **Popups, Banners & Notifications:**
  - `28dp` rounded Material dialogs & bottom sheets (`AppDialogs`), bottom-nav-anchored Snackbars (`AppFeedback`), top slide-down In-App Banners (`MainActivity`), and system notification channels (`budget_alerts` at 80%+ spend and `reminders` via `NotificationHelper` & `ReminderReceiver`).

## Tech Stack

- **Language:** Kotlin (`compileSdk 37`, `minSdk 24`)
- **UI:** Android Views, Material Components, `ViewPager2`, Edge-to-Edge (`enableEdgeToEdge()`), custom `CurvedBottomNavView`, `DonutChartView`, `SplashLogoView`, and `LucideVectorDrawable`
- **Local Storage:** SQLite (`ExpenseDatabase`, `TransactionRepository`) + `SharedPreferences` (`UserManager`)
- **AI & Vision:** Firebase AI Logic (`gemini-2.5-flash`) + Google ML Kit Image Labeling (`17.0.9`)
- **Cloud, Auth & Security:** Firebase Authentication (Google Sign-In), Cloud Firestore, and Firebase App Check (Debug & Play Integrity)

## Getting Started (Collaborators)

1. Clone the repository and switch to a new branch from `main`:
   ```bash
   git clone https://github.com/shaddhow/ExpenseTracker.git
   cd ExpenseTracker
   git checkout -b your-feature-branch
   ```
2. Open the project in Android Studio and sync Gradle.
3. Build and run on an emulator or Android device (`minSdk 24`).
   > Note: Guest mode and ML Kit offline scan work without internet. For Google Sign-In and Firebase App Check on a new machine, register your debug SHA-1 and `DebugAppCheckProvider` token from Logcat in the Firebase Console.
4. Push your branch and open a Pull Request to `main`.
