\# InfiniteAlarm — Architecture \& Engineering Rules



\## 1. Goal \& Target Device

Offline Android alarm app for Samsung Galaxy S24 FE (One UI / Android 14–17).

Solves Samsung's 100-alarm cap and Android's 500-alarm `AlarmManager` limit.

Supports unlimited alarms, bulk interval generation, bulk multi-select toggle/delete, day-of-week repetition, and unlimited "Except Dates" (holidays).



\## 2. Tech Stack \& Strict Constraints (Token-Minimal)

\- Language: Kotlin (100% offline, NO internet permission, NO cloud/auth/Outlook).

\- UI: Jetpack Compose + Material 3 + Navigation Compose.

\- Database: Room + KSP (single source of truth).

\- DI: Manual DI via `AppContainer` in `InfiniteAlarmApp : Application()` (DO NOT add Hilt/Dagger to keep builds fast and boilerplate minimal).

\- Time API: `java.time` (`LocalDate`, `LocalTime`, `LocalDateTime`, `ZonedDateTime`, `DayOfWeek`). Enable core library desugaring if `minSdk < 26`; set `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`.

\- Coding rule: Write complete files; no TODO stubs; no unnecessary comments; verify every phase with `./gradlew testDebugUnitTest assembleDebug`.



\## 3. Package Structure

com.infinitealarm.app

├── InfiniteAlarmApp.kt          # Application + AppContainer (DB, Repo, Scheduler)

├── MainActivity.kt              # Hosts NavHost + permission checks

├── data/

│   ├── AlarmDatabase.kt         # Room DB

│   ├── AlarmEntity.kt           # Alarm table

│   ├── ExceptDateEntity.kt      # Holiday / skip dates table

│   ├── AlarmDao.kt              # Queries + bulk update/delete

│   ├── ExceptDateDao.kt         # CRUD for except dates

│   └── AlarmRepository.kt       # Wraps DAOs + auto-calls scheduler on every mutation

├── engine/

│   ├── NextTriggerCalculator.kt # Pure Kotlin unit-testable date/time math

│   ├── AlarmScheduler.kt        # Schedules ONLY the single next trigger in AlarmManager

│   ├── AlarmReceiver.kt         # BroadcastReceiver (ring, boot, time/timezone change)

│   └── AlarmRingService.kt      # ForegroundService (USAGE\_ALARM audio + vibration + full-screen notif)

└── ui/

&#x20;   ├── NavGraph.kt              # Sealed routes + NavHost

&#x20;   ├── AlarmListViewModel.kt    # StateFlow for alarms, filters, multi-select mode

&#x20;   ├── AlarmListScreen.kt       # Main screen + bulk action bar

&#x20;   ├── BulkGeneratorSheet.kt    # From-To-Interval generator screen/sheet

&#x20;   ├── AlarmEditorScreen.kt     # Create/edit single alarm + repeat + per-alarm except dates

&#x20;   ├── ExceptDatesScreen.kt     # Manage unlimited Global Holidays + per-group skip dates

&#x20;   ├── PermissionsScreen.kt     # Samsung S24 FE reliability checklist

&#x20;   └── AlarmRingActivity.kt     # Lock-screen full-screen ringing UI (Dismiss / Snooze)



\## 4. Database Schema (Room)

\### Table: `alarms` (`AlarmEntity`)

\- `id: Long` (PK, autoGenerate = true)

\- `hour: Int` (0..23)

\- `minute: Int` (0..59)

\- `label: String` (default "")

\- `groupName: String` (default "General" — e.g., "Morning Office", "Evening Standup", "Quick Nap")

\- `isEnabled: Boolean` (default true)

\- `repeatDaysMask: Int` (Bitmask: Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64; 0 = One-time)

\- `snoozeUntilMillis: Long?` (nullable; overrides next trigger when snoozed)

\- `vibrate: Boolean` (default true)

\- `ringtoneUri: String?` (nullable; null = system default alarm sound)

\- `autoDeleteAfterRing: Boolean` (default false — optional for random one-time nap alarms)

\- `createdAt: Long`



\### Table: `except\_dates` (`ExceptDateEntity`)

\- `id: Long` (PK, autoGenerate = true)

\- `dateEpochDay: Long` (`LocalDate.toEpochDay()`)

\- `reason: String` (e.g., "Christmas", "Company Holiday")

\- `scopeType: String` (`"GLOBAL"`, `"GROUP"`, or `"ALARM"`)

\- `scopeTarget: String?` (null for GLOBAL, groupName for GROUP, alarmId.toString() for ALARM)

\- Unique index on `(dateEpochDay, scopeType, scopeTarget)`



\## 5. Core Scheduling Engine (Bypassing 100 \& 500 Alarm Limits)

1\. \*\*Single-Slot Strategy:\*\* Never register all alarms with Android's `AlarmManager`. Store unlimited rows in Room, then compute the \*\*single earliest upcoming trigger timestamp\*\* across all enabled alarms and schedule ONLY that one using `AlarmManager.setAlarmClock(AlarmClockInfo(triggerMillis, showIntent), pendingIntent)`.

2\. \*\*Simultaneous Alarms:\*\* If multiple enabled alarms share the exact same next `triggerMillis`, `AlarmReceiver` queries all enabled alarms matching that minute, displays their combined labels on `AlarmRingActivity`, and marks/reschedules all of them.

3\. \*\*NextTriggerCalculator Logic (Pure Kotlin, 100% Unit Tested):\*\*

&#x20;  - Input: `alarm: AlarmEntity`, `exceptDates: Set<LocalDate>`, `now: ZonedDateTime`.

&#x20;  - If `snoozeUntilMillis != null \&\& snoozeUntilMillis > now.toInstant().toEpochMilli()`: return `snoozeUntilMillis`.

&#x20;  - If `repeatDaysMask == 0` (One-time):

&#x20;    - Candidate = today at `(hour, minute)`. If `candidate <= now`, add 1 day.

&#x20;    - While `candidate.toLocalDate() in exceptDates`, add 1 day (cap loop at 366 days; return null if none).

&#x20;    - Return `candidate.toInstant().toEpochMilli()`.

&#x20;  - If `repeatDaysMask > 0` (Repeating):

&#x20;    - Iterate `dayOffset` from `0` to `366`:

&#x20;      - Candidate = `now.toLocalDate().plusDays(dayOffset)` at `(hour, minute)` in system timezone.

&#x20;      - Check: `candidate > now` AND day-of-week bit is set in `repeatDaysMask` AND `candidate.toLocalDate() !in exceptDates`.

&#x20;      - First match wins -> return epoch millis.

4\. \*\*Reschedule Triggers:\*\* Always call `AlarmScheduler.scheduleNext()` after: DB insert/update/delete/bulk-toggle, alarm fire, dismiss, snooze, `BOOT\_COMPLETED`, `LOCKED\_BOOT\_COMPLETED`, `TIME\_SET`, `TIMEZONE\_CHANGED`, `MY\_PACKAGE\_REPLACED`.

5\. \*\*One-Time Behavior on Fire:\*\* Disable alarm (`isEnabled = false`)—or delete if `autoDeleteAfterRing == true`—then immediately call `scheduleNext()`.



\## 6. Samsung Galaxy S24 FE Reliability Requirements

\- Manifest Permissions:

&#x20; - `SCHEDULE\_EXACT\_ALARM`, `USE\_FULL\_SCREEN\_INTENT`, `POST\_NOTIFICATIONS`, `RECEIVE\_BOOT\_COMPLETED`, `VIBRATE`, `WAKE\_LOCK`, `FOREGROUND\_SERVICE`, `FOREGROUND\_SERVICE\_MEDIA\_PLAYBACK`, `REQUEST\_IGNORE\_BATTERY\_OPTIMIZATIONS`.

\- `AlarmRingActivity`:

&#x20; - Call `setShowWhenLocked(true)` and `setTurnScreenOn(true)` + `KeyguardManager.requestDismissKeyguard()` + `FLAG\_KEEP\_SCREEN\_ON`.

&#x20; - Launched via `AlarmRingService` foreground notification (`NotificationManager.IMPORTANCE\_HIGH`, `setCategory(CATEGORY\_ALARM)`, `setFullScreenIntent(pendingIntent, true)`).

\- Audio: `MediaPlayer` with `AudioAttributes.USAGE\_ALARM` + `CONTENT\_TYPE\_SONIFICATION`, looping until Dismiss or Snooze.



\## 7. Complete UI Navigation Path \& Screen Specs

