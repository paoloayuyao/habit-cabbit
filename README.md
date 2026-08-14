# Habit Cabbit

A native Android habit tracker — Kotlin + Jetpack Compose (Material 3).

Track daily habits on a week strip or a per-habit month calendar, keep streaks,
review history and stats, and get reminders. All data lives on-device; there is
no backend and no network permission.

**Status:** feature-complete, unstyled. The logic and navigation are done — the
next pass is visual design (see [For the design dev](#for-the-design-dev)).

---

## Build & run

Requirements: JDK 17, Android SDK (compileSdk 35), an emulator or device on API 26+.

```bash
# From the repo root. Create local.properties first (it's gitignored):
#   sdk.dir=/path/to/Android/Sdk           (or use Android Studio, which writes it)

./gradlew :app:assembleDebug        # build the debug APK
./gradlew :app:installDebug         # install to a running emulator/device
./gradlew :app:testDebugUnitTest    # run the JVM unit tests
```

Or just open the project in Android Studio and Run.

- `applicationId` / package: `com.habitcabbit`
- `minSdk` 26, `targetSdk` 35, `versionName` 0.1.0
- One external dependency: `sh.calvin.reorderable` (drag-to-reorder). Everything
  else is AndroidX / Compose (BOM 2024.12.01), AGP 8.7.3, Kotlin 2.1.0.

---

## Project structure

The whole app is three Kotlin files under `app/src/main/java/com/habitcabbit/`:

| File | What's in it |
|---|---|
| `MainActivity.kt` | Single Activity + **all** UI. `HabitGridScreen` is the one composable; a `screen` state string routes between Home / Manage / History / Stats / Settings / Themes / About. Every screen and dialog is here. |
| `HabitStore.kt` | The data model (`Habit`) + JSON load/save + pure logic (`streak`, `longestStreak`, `perfectStreak`). No Android dependencies — this is what the unit tests cover. |
| `Reminders.kt` | Alarm scheduling, the `BroadcastReceiver`, and notification posting. |

Tests: `app/src/test/java/com/habitcabbit/HabitStoreTest.kt`.

There is **no theme package** — the app uses Compose's default Material 3 color
scheme (that's where the purple comes from). Adding a real theme is the first
design task; see below.

---

## Screens

Reached via the **☰** menu (top-right). Home hides itself from the menu when
already on Home. System **Back** returns to Home from any sub-screen.

| Screen | Purpose |
|---|---|
| **Home** | Week strip (Mon/Sun-first, tap cells to toggle, 🔥 streaks) with a Month toggle → per-habit month calendar chosen from a dropdown. |
| **Manage Habits** | Drag-to-reorder (≡ handle), rename, archive (hide but keep history), delete, and set per-habit reminders (max 3 times each). |
| **History** | Years → Months → tap a month to open its calendar. |
| **Stats** | Longest streak, longest all-habits-complete streak, favorite habit, best current streak, active streaks, total check-ins. |
| **Settings** | Start of week (Mon/Sun), a global daily nudge (toggle + time), and backup Export/Import. |
| **About** | Version + open-source license credits. |
| **Themes** | ⚠️ **Placeholder** — renders "Themes — coming soon". Intended for the design dev to implement (light/dark, accent, etc.). |
| **Tip jar** | ⚠️ **Placeholder** — a "Coming soon" dialog. |

---

## For the design dev

The biggest surface is that **the app has no custom visual identity yet**:

- **No theme.** Colors are Compose M3 defaults. Create a `ui/theme/` package
  (`Color.kt`, `Theme.kt`, `Type.kt`) and wrap the content in your `MaterialTheme`.
  In code, the accent is read as `MaterialTheme.colorScheme.primary` and a light
  tint as `primary.copy(alpha = …)`, so theming the color scheme recolors the app.
- **App icon** is the stock Android icon (`@android:drawable/sym_def_app_icon` in
  the manifest). Replace with real adaptive icons.
- **App theme** in the manifest is `@android:style/Theme.Material.Light.NoActionBar`
  — swap for a proper (Material 3 / status-bar-aware) app theme.
- **Notification icon** is the stock bell (`android.R.drawable.ic_popup_reminder`
  in `Reminders.kt`). Needs a real monochrome status-bar icon.
- **Time picker** uses the platform `TimePickerDialog`, which renders in the system
  theme (green), not the app palette. Consider the Compose M3 `TimePicker` if you
  want it on-brand.
- **The `Themes` screen and `Tip jar`** are stubs waiting for real implementations.

Accessibility left as follow-ups (marked in code): the 3-row chip cap and row
heights are fixed rather than font-scale-adaptive.

---

## Data & persistence

- Habits are stored as JSON in the app's private files dir (`habits.json`).
  `Habit` = name + set of completed ISO dates (`"2026-08-14"`) + archived flag +
  a list of reminder times (`"HH:mm"`, max 3). The JSON reader is
  backward-compatible across every field that's been added.
- **Backup** (Settings → Export/Import) uses the Storage Access Framework, so no
  storage permission is needed. Import **merges by habit name** — it never
  deletes existing data.
- Small preferences (start-of-week, the daily-nudge on/off + time) live in
  `SharedPreferences`.

## Reminders

Two independent layers, both in `Reminders.kt`:

- **Per-habit** (set in Manage): one alarm per (habit, time), up to 3 per habit.
- **Global daily nudge** (Settings): one alarm that posts "N habits left today".

Both use inexact `setAndAllowWhileIdle` alarms (no exact-alarm permission), only
notify if there's something still undone that day, re-arm for the next day when
they fire, and are re-armed on boot (`BOOT_COMPLETED`) and app launch.
`POST_NOTIFICATIONS` is requested the first time a reminder is enabled.
