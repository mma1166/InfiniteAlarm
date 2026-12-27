# InfiniteAlarm

An offline Android alarm clock built in Kotlin and Jetpack Compose that removes Samsung's 100-alarm Clock cap and bypasses Android's 500-alarm `AlarmManager` limit.

InfiniteAlarm stores an unlimited number of alarms in a local Room database and registers only the next upcoming trigger with the system `AlarmManager`. It requires no internet permission, no account, and no cloud sync.

---

## Screenshots

| Alarm List & Multi-Select | Bulk Interval Generator | Alarm Editor |
| :---: | :---: | :---: |
| ![Alarm List](docs/screenshots/alarm-list.png) | ![Bulk Generator](docs/screenshots/bulk-generator.png) | ![Alarm Editor](docs/screenshots/alarm-editor.png) |

| Except Dates (Holidays) | Ringing Screen | Settings & Reliability |
| :---: | :---: | :---: |
| ![Except Dates](docs/screenshots/except-dates.png) | ![Ringing Screen](docs/screenshots/alarm-ringing.png) | ![Settings](docs/screenshots/settings-permissions.png) |

---

## Features

### Unlimited Alarms & Grouping
- Store and manage unlimited alarms locally with Room.
- Organize alarms into custom groups (e.g., `General`, `Morning Office`, `Quick Nap`) and filter with dynamic group chips.
- Top countdown banner showing the exact time remaining until the next scheduled alarm or active snooze.
- Multi-select mode (long-press any alarm or tap the selection toggle) with **Select All**, **Select Group**, and bulk **Enable / Disable / Delete** actions.

### Bulk Interval Generator
- Generate batches of alarms across a time range (`From` to `To`, including overnight midnight wrap) using preset intervals (`5`, `10`, `15`, `30` minutes) or a custom interval.
- Live preview of the generated alarm count and timestamps before saving.
- Assign a group name, label, repeat schedule, ringtone, and optional auto-delete-after-ring in a single Room transaction.

### Flexible Scheduling & Unlimited Except Dates
- Four repeat modes backed by a unified day-of-week bitmask (`DayOfWeekMask`): **One-time**, **Weekdays (Mon–Fri)**, **Weekends (Sat–Sun)**, and **Daily / Custom days**.
- Add unlimited **Except Dates** (holidays or skip dates) at three scopes:
  - **Global** — skips all alarms on that date.
  - **Group** — skips all alarms in a specific group.
  - **Per-Alarm** — skips an individual alarm.
- Fast holiday entry with **Save & Add Another** and one-tap **Clear Past** cleanup.
- Automatically skips consecutive excluded dates (up to 366 days ahead).

### Ringing, Audio, Snooze & Pre-Alarm Notifications
- Full-screen lock-screen ringing activity (`AlarmRingActivity`) and high-priority heads-up alarm notification with **Snooze (5 min)** and **Dismiss** actions.
- Simultaneous alarms firing at the same minute are grouped and displayed together.
- **Universal 5-Minute Snooze** runs in an independent `AlarmManager` slot with a live silent countdown notification (chronometer + one-tap **Dismiss**) that survives process death and reboots.
- **Silent 30-Minute Upcoming Alarm Notification** alerts you before the next scheduled alarm with one-tap **Skip** (adds a per-alarm skip date for repeating alarms or disables/deletes one-time alarms) and **Skip Group Today** (disables/deletes today's one-time alarms in that group and adds a group skip date for repeating alarms) actions.
- Configurable default alarm ringtone plus per-alarm and bulk-generation ringtone selection, using `AudioAttributes.USAGE_ALARM` playback and optional vibration.
- Respects the Android system 12-hour (`AM/PM`) vs. 24-hour clock format across all screens, time pickers, and notifications.

### Device Reliability (Samsung One UI & Android 14+)
- Uses `AlarmManager.setAlarmClock(...)` so the system alarm icon reliably appears in the status bar and alarms wake the device out of Doze mode.
- First-launch permission modal and an in-app **Settings** reliability checklist with live status checks and one-tap shortcuts for:
  - Notifications (`POST_NOTIFICATIONS`)
  - Exact Alarms (`SCHEDULE_EXACT_ALARM`)
  - Full-Screen Alerts (`USE_FULL_SCREEN_INTENT`)
  - Battery Optimization Exemption (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) + Samsung One UI Unrestricted Battery guidance
- **Direct Boot aware** (`android:directBootAware="true"`): stores the Room database and preferences in Android's Device-Protected storage (with automatic one-time migration on unlock) so alarms reschedule on `LOCKED_BOOT_COMPLETED` and ring even after an overnight reboot or OS update before the phone is unlocked.
- Automatically reschedules on boot (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`), time/timezone changes, app updates, and exact-alarm permission changes.
- Hardened against intent spoofing (`AlarmReceiver` is `android:exported="false"`) and 100% offline (no `INTERNET` permission is declared in `AndroidManifest.xml`).

---

## Architecture

InfiniteAlarm uses a single-activity Jetpack Compose architecture with Room as the single source of truth and manual dependency injection via `AppContainer` in `InfiniteAlarmApp` (no Hilt/Dagger overhead).

### Three-Slot Scheduling Engine

Android limits each app to 500 concurrent `AlarmManager` alarms, and Samsung's stock Clock app caps users at 100 alarms. InfiniteAlarm avoids both limits by never registering all alarms with the OS:

1. **Slot 1 — Regular Alarms (`MAIN_REQUEST_CODE = 1001`)**
   - `NextTriggerCalculator` evaluates all enabled alarms against their repeat bitmask and applicable Except Dates using `java.time` (`LocalDate`, `LocalTime`, `ZonedDateTime`), producing strictly future timestamps aligned to exact minute boundaries (`second = 0, nano = 0`).
   - `AlarmScheduler.scheduleNext()` finds the earliest upcoming `triggerMillis`, collects all enabled alarm IDs matching that exact timestamp, and registers a single `AlarmManager.setAlarmClock(...)` entry.
   - When the alarm fires, `AlarmReceiver` validates the matched alarms, disables (or deletes if `autoDeleteAfterRing` is enabled) any one-time alarms, starts `AlarmRingService`, and immediately schedules the next earliest trigger using `nowOverride = maxOf(now, triggerMillis) + 1L` so back-to-back alarms (e.g., `08:00` and `08:01`) are never skipped.
   - One-time alarms store their target `oneTimeTriggerMillis` so missed alarms (for example, while the phone is powered off) automatically expire instead of silently rolling over to the next day.
   - If no enabled alarms remain, Slot 1 is canceled and the status bar alarm icon clears.

2. **Slot 2 — Universal Snooze (`SNOOZE_REQUEST_CODE = 1002`)**
   - Tapping **Snooze** persists the snooze target (`now + 5 min`, label, ringtone URI, vibration flag) in `SharedPreferences` (`AlarmPreferences`), registers Slot 2 with `AlarmManager.setAlarmClock(...)`, and posts a live silent chronometer countdown notification with a **Dismiss** action.
   - Dismissing another alarm does not cancel an active snooze; snoozes are only cleared when they fire or are explicitly dismissed from the snooze notification.
   - Keeping snooze in its own slot keeps `NextTriggerCalculator` pure calendar math and ensures snoozes and their countdown notification survive process death and device reboots.

3. **Slot 3 — 30-Minute Upcoming Alert (`UPCOMING_REQUEST_CODE = 1003`)**
   - Scheduled 30 minutes before Slot 1 using `AlarmManager.setExactAndAllowWhileIdle(...)` (never `setAlarmClock`, so the status bar icon always reflects the actual alarm time).
   - Posts a silent notification with **Skip** and **Skip Group Today** actions that write the corresponding `ExceptDateEntity` (or disable one-time alarms) and immediately re-run `scheduleNext()`.

### Database Schema

Room database (`AlarmDatabase`, v2, stored in Device-Protected storage for Direct Boot) with two tables:

- **`alarms` (`AlarmEntity`)**: `id`, `hour`, `minute`, `label`, `groupName`, `isEnabled`, `repeatDaysMask`, `snoozeUntilMillis`, `oneTimeTriggerMillis`, `vibrate`, `ringtoneUri`, `autoDeleteAfterRing`, `createdAt`.
- **`except_dates` (`ExceptDateEntity`)**: `id`, `dateEpochDay`, `reason`, `scopeType` (`GLOBAL` | `GROUP` | `ALARM`), `scopeTarget` — with a unique index on `(dateEpochDay, scopeType, scopeTarget)`.

Every write through `AlarmRepository` automatically invokes `AlarmScheduler.scheduleNext()`.

### Tech Stack

| Layer | Technology |
| :--- | :--- |
| Language | Kotlin `2.2.10` |
| UI | Jetpack Compose (`BOM 2026.02.01`), Material 3, Navigation Compose `2.10.2` |
| Persistence | Room `2.8.5` + KSP `2.3.15`, `SharedPreferences` |
| Time Math | `java.time` (`LocalDate`, `LocalTime`, `ZonedDateTime`, `DayOfWeek`) |
| DI | Manual (`AppContainer` in `InfiniteAlarmApp`) |
| Build | Gradle `9.6.0`, AGP `9.5.3` |
| SDK Levels | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 37` |

---

## Project Structure

```text
app/src/
├── main/
│   ├── AndroidManifest.xml
│   ├── java/com/infinitealarm/app/
│   │   ├── InfiniteAlarmApp.kt          # Application + AppContainer (manual DI)
│   │   ├── MainActivity.kt              # Hosts NavHost + onResume schedule sync
│   │   ├── data/
│   │   │   ├── AlarmDatabase.kt         # Room database definition
│   │   │   ├── AlarmEntity.kt           # alarms table entity
│   │   │   ├── ExceptDateEntity.kt      # except_dates table entity
│   │   │   ├── AlarmDao.kt              # Queries + bulk toggle/delete
│   │   │   ├── ExceptDateDao.kt         # CRUD + clear past dates
│   │   │   ├── AlarmRepository.kt       # Wraps DAOs + triggers AlarmScheduler
│   │   │   └── AlarmPreferences.kt      # Default ringtone + universal snooze state
│   │   ├── engine/
│   │   │   ├── DayOfWeekMask.kt         # Bitmask constants & DayOfWeek helpers
│   │   │   ├── NextTriggerCalculator.kt # Pure Kotlin next-trigger calculation
│   │   │   ├── AlarmScheduler.kt        # Three-slot AlarmManager scheduler
│   │   │   ├── AlarmReceiver.kt         # Alarm fire, boot, time/timezone receiver
│   │   │   └── AlarmRingService.kt      # Foreground service (audio, vibration, notif)
│   │   └── ui/
│   │       ├── NavGraph.kt              # 3-tab bottom bar + NavHost + permission modal
│   │       ├── AlarmListViewModel.kt    # StateFlow for alarms, filters, multi-select
│   │       ├── AlarmListScreen.kt       # Main screen, countdown banner, bulk bar
│   │       ├── BulkGeneratorSheet.kt    # Interval bulk generator sheet
│   │       ├── AlarmEditorScreen.kt     # Single alarm create/edit + per-alarm skips
│   │       ├── ExceptDatesScreen.kt     # Global & group holiday manager
│   │       ├── PermissionsScreen.kt     # Settings tab + reliability checklist + modal
│   │       ├── AlarmRingActivity.kt     # Full-screen lock-screen ringing UI
│   │       ├── TimeFormatUtils.kt       # System 12h/24h formatting helpers
│   │       └── theme/                   # Material 3 Color, Type, Theme
│   └── res/
│       ├── drawable/                    # Vector adaptive icon layers (bg, fg, monochrome)
│       └── mipmap-anydpi/               # Adaptive launcher icon definitions
└── test/java/com/infinitealarm/app/
    ├── engine/NextTriggerCalculatorTest.kt
    └── ui/
        ├── BulkGeneratorTest.kt
        └── CountdownFormatTest.kt
```

---

## Getting Started

### Prerequisites

- **Android Studio** (latest stable supporting AGP `9.5.3` and Kotlin `2.2.10`)
- **JDK 11** or higher (JDK 17/21 recommended for Gradle 9)
- **Android SDK** with platform **API 37** (`compileSdk = 37`) installed
- An Android device or emulator running **Android 8.0 (API 26)** or higher

### Clone the Repository

```bash
git clone https://github.com/mma1166/InfiniteAlarm.git
cd InfiniteAlarm
```

### Build & Run Unit Tests

**macOS / Linux:**

```bash
./gradlew testDebugUnitTest assembleDebug
```

**Windows (PowerShell):**

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Install on a Connected Device

With USB debugging enabled:

```bash
# macOS / Linux
./gradlew installDebug

# Windows (PowerShell)
.\gradlew.bat installDebug
```

Or open the project directly in Android Studio and click **Run**.

### Post-Install Setup (Recommended for Samsung One UI / Android 14+)

On first launch, InfiniteAlarm prompts for the permissions needed to fire reliably when the screen is off or the app is swiped from Recents:

1. **Notifications** — required to show the foreground alarm notification and heads-up banner.
2. **Alarms & Reminders (Exact Alarms)** — required on Android 12+ for exact `setAlarmClock` triggers.
3. **Full-Screen Intent** — required on Android 14+ to wake the lock screen with the ringing UI.
4. **Battery Optimization** — set to **Unrestricted** (on Samsung One UI: *App info -> Battery -> Unrestricted*) so the OS does not defer alarm broadcasts.

All four checks can be revisited at any time in the **Settings** tab.

---

## Contributing

Contributions are welcome. Before opening a pull request:

1. Keep the app 100% offline (do not add `INTERNET` or cloud/analytics dependencies).
2. Use `java.time` and `DayOfWeekMask` for all date/time logic (avoid `java.util.Calendar`).
3. Add or update unit tests in `app/src/test/` for scheduling or generator changes.
4. Verify the build and test suite pass with `./gradlew testDebugUnitTest assembleDebug`.

---

## License

This project is licensed under the MIT License. See the `LICENSE` file for details.
