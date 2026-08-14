# CLAUDE.md

Guidance for Claude Code working in this repo. See `README.md` for the full tour.

## What this is

A native Android habit tracker (Kotlin + Jetpack Compose, Material 3). On-device
only — no backend, no network permission. Feature-complete; the open work is
visual design (a real theme, app/notification icons, and the `Themes` + `Tip jar`
screens, which are currently placeholders).

## Commands

```bash
./gradlew :app:assembleDebug        # build
./gradlew :app:installDebug         # install to a running device/emulator
./gradlew :app:testDebugUnitTest    # unit tests (HabitStoreTest)
```

`local.properties` (gitignored) must set `sdk.dir`. To target one device when
several are attached: `ANDROID_SERIAL=<serial> ./gradlew :app:installDebug`.

## Architecture

Three files under `app/src/main/java/com/habitcabbit/`:

- `MainActivity.kt` — single Activity, single composable (`HabitGridScreen`). A
  `screen` state string routes between all screens; there is no nav library.
- `HabitStore.kt` — `Habit` model + JSON persistence + pure streak/stats logic.
  Keep new logic here and unit-test it (it has no Android deps).
- `Reminders.kt` — AlarmManager scheduling, `ReminderReceiver`, notifications.

Persistence: `habits.json` in filesDir; small settings in `SharedPreferences`.
The JSON reader stays backward-compatible when the model grows.

## Conventions

- Prefer the standard library / platform features over new dependencies. The only
  third-party lib is `sh.calvin.reorderable`.
- Keep the UI in `MainActivity.kt` unless it gets genuinely unwieldy; match the
  existing compact Compose style.
- Habit **names are treated as unique** (used as map/animation keys and reminder
  alarm keys). If duplicate names are ever allowed, switch to a stable id.
- After a change, verify on the **`habitcabbit` AVD** — confirm with
  `adb -s <emulator> emu avd name` before installing; don't assume a port.
