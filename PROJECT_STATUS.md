# Restaurant Robot App — Project Status & Context File
# Read this file at the start of every new conversation.
# Location: C:\Users\mecaf\RobotSample\PROJECT_STATUS.md

---

## WHAT THIS PROJECT IS

A restaurant guest-guiding robot app for an **OrionStar robot** (device ID: ZTT46P1000FX).
- Robot detects a guest at the entrance
- Staff taps a free table on the grid
- Robot navigates to that table, guest follows
- Staff taps DONE, robot returns to entrance automatically
- Tables tracked as EMPTY (green) or OCCUPIED (red)
- Freeing an occupied table requires a 4-digit admin PIN (default: 1234)

---

## PROJECT LOCATION

```
C:\Users\mecaf\RobotSample\
```

Main app source: `app\src\main\java\com\ainirobot\robotos\`
Layouts: `app\src\main\res\layout\`
SDK jar: `app\libs\robotservice.jar`

---

## BUILD & INSTALL COMMANDS

```powershell
# Build
cd C:\Users\mecaf\RobotSample
$env:JAVA_HOME = "C:/Program Files/Android/Android Studio/jbr"
.\gradlew assembleDebug

# If device offline, restart ADB first:
cd C:\Users\mecaf\AppData\Local\Android\Sdk\platform-tools
.\adb kill-server; Start-Sleep -Seconds 2; .\adb start-server; Start-Sleep -Seconds 2; .\adb devices

# Install
.\adb install -r "C:\Users\mecaf\RobotSample\app\build\outputs\apk\debug\app-debug.apk"
```

Build config: AGP 8.1.4, Gradle 8.4, Kotlin 1.9.0, compileSdk 34, targetSdk 29, jvmTarget 1.8

---

## ROBOT SDK KEY FACTS

- SDK jar: `robotservice.jar` — OrionStar RobotOS
- Connect: `RobotApi.getInstance().connectServer(context, ApiListener)`
- **Navigation uses `Pose` objects (x, y, theta as floats) — NOT location names**
  - `RobotApi.getInstance().startNavigation(reqId, Pose, safeDistance, timeout, ActionListener)`
  - Pose class: `com.ainirobot.coreservice.client.actionbean.Pose(float x, float y, float theta)`
- **`setLocation()` API is BROKEN on this robot** — always returns result=1. Do NOT use it.
- `getPosition(reqId, CommandListener)` — 2-param onResult, returns JSON: `{"px":x,"py":y,"theta":t}`
- `getMapName(reqId, CommandListener)` — 3-param onResult, returns map name string
- `isRobotEstimate(reqId, CommandListener)` — 2-param onResult, returns "true"/"false"
- Active map name: `newmap-0617160744`
- Map file location on robot: `/mnt/sdcard/robot/map/newmap-0617160744/place.json` (DO NOT MODIFY)
- Position field constants: `Definition.JSON_NAVI_POSITION_X` = "px", etc.

---

## ALL FILES CREATED OR MODIFIED

### New Java files (all in `app\src\main\java\com\ainirobot\robotos\`)

| File | Purpose |
|------|---------|
| `LocationStore.java` | Saves/loads table Pose data in SharedPreferences. Keys: `{name}_x`, `{name}_y`, `{name}_t`. Prefs file: "robot_locations". |
| `PinDialog.java` | 4-digit PIN dialog with large keypad. Default PIN "1234". `show(ctx, subtitle, callback)` for auth. `showChangePinFlow(ctx)` for 3-step change. PIN stored in SharedPreferences key "admin_pin". |
| `TableManager.java` | Singleton. Holds 6 tables (table_1..table_6). Tracks EMPTY/OCCUPIED status. Reset on app restart (by design). |

### Modified Java files

| File | What changed |
|------|-------------|
| `fragment/WelcomeFragment.java` | Added "Setup Map" button handler |
| `fragment/MapSetupFragment.java` | Completely rewritten. Checks map+localization, then shows 7 save buttons (entrance + table_1..6). Saves positions to LocationStore (SharedPreferences). NO robot file access. Also has "Change PIN" button. |
| `fragment/TableGridFragment.java` | Shows 3x3 grid of 6 tables. Green=empty+saved, grey=empty+unsaved, red=occupied. Red tap shows PinDialog. Captures loop vars as final locals in lambdas. Uses stored `mContext` not `getContext()`. |
| `fragment/NavigatingToTableFragment.java` | Uses `LocationStore.load()` then `startNavigation(reqId, Pose, ...)`. `mNavigationDone` flag prevents double-callbacks. CANCEL sets `mNavigationDone=true`. `onDestroyView` ALWAYS calls `stopNavigation` (no guard) to ensure nav service is clean. |
| `fragment/ArrivedAtTableFragment.java` | Shows arrival screen. "DONE" → 1 second delay → `startNavigation` to entrance Pose. Checks return code of `startNavigation` — shows SKIP button if rc!=0. `onDestroyView` stops navigation if `mReturning`. |
| `MainActivity.java` | Added `FLAG_KEEP_SCREEN_ON`. |

### New layout files (in `app\src\main\res\layout\`)

| File | Purpose |
|------|---------|
| `fragment_restaurant_welcome.xml` | RelativeLayout. "GUEST ARRIVED" centered, "Setup Map" pinned bottom-right. |
| `fragment_table_grid.xml` | GridLayout 3 cols, hint TextView, BACK button. |
| `fragment_navigating_to_table.xml` | Robot emoji, status text, CANCEL button. |
| `fragment_arrived_at_table.xml` | Checkmark, status text, "DONE — RETURN TO ENTRANCE" button. |
| `fragment_map_setup.xml` | Status, instructions, debug, Re-check btn, ScrollView with save buttons, DONE + Change PIN buttons. |
| `dialog_pin.xml` | 4 dot indicators + 10 digit keys + backspace + cancel. |

### New drawable files

| File | Purpose |
|------|---------|
| `pin_dot_empty.xml` | Oval outline for unfilled PIN dot |
| `pin_dot_filled.xml` | Solid white oval for filled PIN dot |
| `pin_key_bg.xml` | Dark rounded rect for keypad buttons, pressed state darker |

---

## APP FLOW (complete)

```
MainActivity
└─ WelcomeFragment
   ├─ [GUEST ARRIVED] → TableGridFragment
   │   ├─ Green table tap → NavigatingToTableFragment
   │   │   ├─ startNavigation(Pose) — robot moves to table
   │   │   ├─ Success → ArrivedAtTableFragment
   │   │   │   └─ [DONE] → 1s delay → startNavigation(entrance Pose)
   │   │   │       ├─ Success/Error → WelcomeFragment
   │   │   │       └─ rc!=0 → shows SKIP button → WelcomeFragment
   │   │   ├─ Error → shows message + BACK button
   │   │   └─ [CANCEL] → TableGridFragment
   │   ├─ Grey table tap → Toast "go to Setup Map first"
   │   └─ Red table tap → PinDialog → correct PIN → setEmpty → rebuild grid
   └─ [Setup Map] → MapSetupFragment
       ├─ Checks getMapName() + isRobotEstimate()
       ├─ 7 buttons: entrance, table_1..table_6
       │   └─ Tap → getPosition() → LocationStore.save() → button turns green
       ├─ [Re-check] → re-runs map+localization check
       ├─ [Change PIN] → PinDialog.showChangePinFlow()
       └─ [DONE] → WelcomeFragment
```

---

## SETUP PROCEDURE (on robot, one time per restaurant)

1. Build the robot's map using OrionStar's built-in Map Management tool (Settings → top-right 5x)
2. Set the robot's initial position on the map
3. Open the restaurant app → tap "Setup Map" (bottom-right)
4. App shows "Ready" when map + localization confirmed
5. Drive robot to entrance → tap "Save position as: Entrance" → turns green
6. Drive robot to Table 1 → tap its button → repeat for all 6 tables
7. All 7 buttons green → setup complete
8. Tap DONE

Positions stored in app's own SharedPreferences — zero robot system files modified.
Works independently on any robot. Re-run Setup Map if robot map changes.

---

## IMPORTANT TECHNICAL DECISIONS

1. **Pose-based navigation** instead of name-based: `setLocation()` API is broken on this robot (always result=1). Switched to `startNavigation(reqId, Pose, safeDistance, timeout, listener)` with coordinates stored in app's own SharedPreferences.

2. **Never modify robot's map files**: `/mnt/sdcard/robot/map/.../place.json` is owned by CoreService (root:sdcard_rw), app cannot write to it even with WRITE_EXTERNAL_STORAGE due to SELinux. More importantly, modifying it would be wrong design — app should be self-contained.

3. **stopNavigation always in NavigatingToTableFragment.onDestroyView**: Ensures nav service is in clean idle state before ArrivedAtTableFragment starts return navigation. Calling stop on an idle robot is safe.

4. **1-second delay before return navigation**: Nav service needs brief settling time after completing table navigation. Without this, `startNavigation` returns non-zero and fires no callbacks, leaving user stuck.

5. **startNavigation return code checked**: rc != 0 means the call was rejected (no callbacks will fire). Shows SKIP button so user is never stuck.

6. **Admin PIN for freeing tables**: Guests must not be able to accidentally free occupied tables. Default PIN 1234, stored in SharedPreferences key "admin_pin" in "robot_locations" prefs file.

7. **ERROR_IN_DESTINATION handled as "already arrived"**: If the robot is within the 1.5m coordinateDeviation of a saved table position when navigation starts, the SDK fires `ERROR_IN_DESTINATION` (-113) instead of moving. We treat this as instant arrival — table is marked occupied and ArrivedAtTableFragment is shown. This happens in testing when table positions are saved close to the robot's idle location.

---

## SDK ERROR CODES (ActionListener.onError)

| Code | Constant | Meaning |
|------|----------|---------|
| -1   | ACTION_RESPONSE_ALREADY_RUN | Navigation already in progress, stop first |
| -2   | ACTION_RESPONSE_NOT_SUPPORT_ACTION | API not supported on this firmware |
| -5   | ACTION_RESPONSE_PARAMETER_ERROR | Invalid parameters |
| -6   | ACTION_RESPONSE_REQUEST_RES_ERROR | Wheels busy with another action |
| -108 | ERROR_DESTINATION_NOT_EXIST | Named destination not in place.json |
| -109 | ERROR_DESTINATION_CAN_NOT_ARRAIVE | Path blocked, avoid timeout |
| -113 | ERROR_IN_DESTINATION | Robot already within arrival threshold (treated as success) |
| -116 | ERROR_NOT_ESTIMATE | Robot not localized on map |

place.json has only 3 built-in locations: "New Spot1", "Stand-by Point", "Positioning Point".
None of our custom names are in place.json. Pose-based navigation is used instead.

---

## KNOWN LIMITATIONS

- TableManager state resets on app restart (tables show empty after reboot). By design for simplicity.
- Only 6 tables supported. To add more: update `TableManager.java` and `MapSetupFragment.java` LOCATIONS array.
- If robot loses localization mid-navigation, ERROR_NOT_ESTIMATE fires and user sees error message.
- coordinateDeviation is 1.5m — if table positions are saved within 1.5m of the robot's idle spot, navigation instantly "arrives". Save table positions from a different physical location than the entrance.

---

## ADB USEFUL COMMANDS

```powershell
$ADB = "C:\Users\mecaf\AppData\Local\Android\Sdk\platform-tools\adb.exe"

# Check connection
& $ADB devices

# View live logs from the app
& $ADB logcat -s "System.err" com.ainirobot.robotos

# View navigation logs
& $ADB logcat -d | Select-String "navi_pose|NaviModule|startNav"

# Current robot position
& $ADB logcat -c; Start-Sleep 2; & $ADB logcat -d | Select-String "navi_pose" | Select-Object -Last 1

# Restart app on robot
& $ADB shell "am force-stop com.ainirobot.robotos"
& $ADB shell "am start -n com.ainirobot.robotos/.MainActivity"
```

---

## CRITICAL: ENTRANCE POSITION MUST BE AWAY FROM WALLS

**The entrance position saved via Setup Map (or auto-saved at navigation start) MUST be at least 1–2 m away from all walls.**

If the entrance is saved against a wall, the SDK path planner fires:
```
status=1020  data="The goal is out of map or more dangerous"
```
This fires immediately (<100 ms) after `startNavigation` begins. The robot never moves.

The path planner accepts the position as a *source* (the robot can sit there), but rejects it as a *destination*. The robot can navigate TO TABLE 3 from a wall position, but cannot navigate BACK to a wall position.

**How to fix at setup time:** In Setup Map, drive the robot to the center of the entrance area — not touching any wall — then tap "Save position as: Entrance". If the robot idles against a wall, move it ~1 m toward the dining area first.

**What the code does when this happens:**
1. `startNavigation` to entrance → `status=1020` (Out of map) fires within 100 ms
2. `stopNavigation` called → SDK fires `onResult(3, "")` — this stop-ack is **ignored** (not a valid result)
3. After 8 seconds, retry with same entrance pose
4. If retry also fails → screen shows "Could not navigate back automatically. Guide robot manually, then tap GO TO MENU."
5. Staff taps GO TO MENU → app returns to WelcomeFragment, table freed

**Key SDK behavior documented here:**
- `onResult(status=3, response="")` = stopNavigation acknowledgment, NOT a navigation result
- `onStatusUpdate(status=1020, data="The goal is out of map…")` = path planner rejected the destination
- Both can fire before `onError` — handle them explicitly

---

## WHAT TO WORK ON NEXT (if continuing)

- [x] Full end-to-end test: tap table → robot navigates → tap DONE → robot returns to entrance
- [ ] Fix entrance save: update MapSetupFragment instructions to tell staff to save entrance 1–2 m away from walls
- [ ] Consider persisting table OCCUPIED state across app restarts (SharedPreferences)
- [ ] Consider adding a "reset all tables" admin function (force all to empty)
