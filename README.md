# NFSUG2 for Android

Runs the Windows PC release of *Need for Speed Underground 2* (`SPEED2.EXE`, x86-32, Direct3D 9)
natively on arm64 Android phones. The game's code is **statically recompiled to ARM64 once, on your
PC**, and runs on a C++ runtime that implements the Windows and DirectX APIs the game uses
(Win32, Direct3D 9 → OpenGL ES 3.2, DirectInput 8, DirectSound → AAudio). The app layer is in Java.

Reference device: Poco X6 Pro 5G (Dimensity 8300, Mali-G615, Android 16), tested over wireless ADB.

## Contents

- [Bring your own game](#bring-your-own-game)
- [Requirements](#requirements)
- [Build and install](#build-and-install)
- [Playing](#playing)
- [How it works](#how-it-works)
- [Performance](#performance)
- [Development](#development)
- [Troubleshooting](#troubleshooting)
- [Status and roadmap](#status-and-roadmap)

## Bring your own game

This project contains **no game code or data** and must never be distributed with any.
It provides the runtime and a static recompiler. Each player builds a personal APK from their own
official copy of the game:

1. `tools/recomp/recomp.py` reads **your** `SPEED2.EXE` and writes C++ to
   `android/app/src/main/cpp/generated/`.
2. The Android build compiles that C++ into the APK as native ARM64 code.
3. At boot, the runtime checks that the `SPEED2.EXE` on the phone is the exact file the APK was
   built from (size + FNV-1a 64). On a mismatch it does not run the native code; it falls back to
   the (slow) interpreter.

The generated code and the APK are derived from your copy of the game. **Keep them to
yourself: never commit, upload or share them.** `.gitignore` excludes `generated/`, build outputs
and `*.apk`.

## Requirements

| What | Version / notes |
|---|---|
| Game | NFS Underground 2 PC, v1.2 `SPEED2.EXE` (4,800,512 bytes) with its full data folders |
| Phone | arm64 Android 10+ with OpenGL ES 3.2 (developed on Android 16 / Mali-G615); ~4 GB free storage |
| PC | Windows, PowerShell 7, Python 3.11+ (the scripts create `.venv` with `pefile` and `capstone`) |
| Android tooling | Android SDK with platform-tools (`adb`), NDK 29.0.14206865, CMake 3.22.1 |
| Java | JDK 21 (Gradle 8.9 wrapper, AGP 8.7.3 are fetched by the build) |

Enable **Developer options → Wireless debugging** (or USB debugging) on the phone and pair it
with `adb pair` once.

## Build and install

One command recompiles your executable, builds the APK, installs it and copies your game data:

```powershell
tools/build_apk.ps1 -GameDir "D:\Games\NFS Underground 2" -Install -PushData
```

| Switch | Effect |
|---|---|
| `-GameDir` | Your installed game folder (must contain `SPEED2.EXE`) |
| `-Install` | `adb install -r` the APK (keeps existing app data and saves) |
| `-PushData` | Copies the game data to `/sdcard/Android/data/com.rea.nfsug2/files/game/` |
| `-Profile <file>` | Extra function entry points recorded on the device (`files/user/aot_profile.txt`) |

Recompiling takes about a minute and the APK build a few more. Re-run with only `-Install` after
code changes; the game data only needs pushing once.

> **Never uninstall the app.** Uninstalling deletes `/sdcard/Android/data/com.rea.nfsug2`, including
> the pushed game data and settings. Installing over it (`adb install -r`) is safe. Saves in the
> shared `Games` folder (below) survive an uninstall.

On the phone, open **NFSUG2**, check that the launcher finds `SPEED2.EXE`, and tap **Start game**.

### Save games

Saves live in **Internal storage → Games → NFS Underground 2** (`/sdcard/Games/NFS Underground 2`).
The launcher creates the folder if it doesn't exist. It uses the PC's layout
(`%LOCALAPPDATA%\NFS Underground 2`), one folder per profile, so profiles can be copied between PC
and phone with a file manager or with:

```powershell
adb push "$env:LOCALAPPDATA\NFS Underground 2\." "/sdcard/Games/NFS Underground 2/"
```

Using a shared folder needs **All files access** (Android 11+) or the storage permission
(Android 10). The launcher asks for it with **Allow access to the Games folder**. On the first run
with access, saves from the old app-private location (`files/user/profile/AppData/Local/NFS
Underground 2`) are copied over; a profile already in the Games folder is never overwritten. Without
access, saves stay in the old location.

## Playing

### Controls

The on-screen pad is an Xbox controller, and physical controllers use the same layout. Both
drive the game through its own default keyboard bindings, the `DIKEYBOARD_*` actions of the
DirectInput action maps in `SPEED2.EXE`. A control's function follows the map the game has
active: driving, or menus. A button held while the game switches maps keeps its old meaning
until you release it. The small caption on each on-screen button shows its current function.

| Xbox control | Driving | Menus |
|---|---|---|
| RT | Gas (Up + W) | Menu button 3 (`.`) |
| LT | Brake / reverse (Down + S) | Menu button 2 (`,`) |
| Left stick | Steer (Left / Right) | Navigate (arrows) |
| D-pad ▲ ◀ ▼ ▶ | Engage event (Enter), world map (M), legend (T), messages (Tab) | Navigate (arrows) |
| A | E-brake (Space) | Select (Enter) |
| B | Nitrous (Left Alt) | Back (Esc) |
| X | Look back (B) | Customise (C) |
| Y | Change camera (C) | Preset (P) |
| RB / LB | Shift up / down (Left Shift / Left Ctrl) | R1 / L1 (`]` / `[`) |
| Start | Pause (Esc) | Back (Esc) |
| Back | Reset car (R) | Quit (Q) |
| Right stick up / down (controller only) | Shift up / down | Zoom in / out (Home / End) |
| LS / RS click (controller only) | Hydraulics pressurise / bounce (H / J) | Race options (R) / help (H) |

The PC version has no keyboard binding for some console menu buttons. Customise and Preset on
X / Y are the nearest equivalents in the game's menu map.

On screen, RT and LT sit side by side at the bottom right, so one thumb can slide between gas
and brake. The left stick floats: touch anywhere on the free left half. The overlay hides
itself while a physical controller is in use (toggle it on the launcher screen). Physical
keyboards are passed through as-is.

Windows input mods such as XtendedInput or the WidescreenFix `.asi` plugins are not loaded
(the app provides its own `dinput8`). Copying them to the phone has no effect.

### Widescreen (16:9)

The game runs at 16:9. The **Resolution** option's six entries are replaced with 16:9 sizes. The
menu still shows the old 4:3 names for these entries:

| Option shows | Renders at |
|---|---|
| 640x480 | 854x480 |
| 800x600 (default) | 960x540 |
| 1024x768 | 1280x720 |
| 1280x960 | 1600x900 |
| 1280x1024 | 1920x1080 |
| 1600x1200 | 2560x1440 |

- **3D view:** Hor+. It keeps the original 4:3 vertical view and shows more at the sides, instead of
  the stock game's Vert- crop.
- **Menus and HUD:** these are laid out for 4:3, so they are kept in a centred 4:3 area instead of
  being stretched. Full-screen fades and overlays still cover the whole screen.
- **Phone screen:** the 16:9 frame is fitted to the phone's screen with thin side bars.

How it works: `runtime/game_patches.def` lists host replacements for three pieces of game code
(`GetRacingResolution` at `0x5BF610`, and two instructions of the view projection at
`0x5C7F56`/`0x5C7FE8`). The recompiler emits calls to them, and refuses to run if the original
bytes differ. The runtime registers them for the interpreter as well. They are applied only when
the executable's identity check passes.

### Files on the phone

| Path (under `/sdcard/Android/data/com.rea.nfsug2/files/`) | Contents |
|---|---|
| `game/` | Your game data (`SPEED2.EXE`, `GLOBAL`, `CARS`, `TRACKS`, …, plus the 0-byte `foobar` disc marker) |
| `user/log.txt`, `user/log.prev.txt` | Runtime log of the current and previous run |
| `user/registry.txt` | The game's registry settings (graphics options, …) |
| `user/profile/` | The game's Windows user profile; save games only without Games-folder access (see [Save games](#save-games)) |
| `/sdcard/Games/NFS Underground 2/` (shared storage) | Save games, one folder per profile |
| `user/aot_profile.txt` | Functions seen at run time, for the recompiler's `-Profile` |

## How it works

```
Java   LauncherActivity → GameActivity (":game" process)
       SurfaceView + GamepadOverlayView (touch) + ControllerInput (pads/keyboards) → NativeBridge (JNI)

C++    runtime/process     boot, PEB/TEB, guest threads (16 MB host stacks), fault handler
       runtime/aot         recompiled-function table, EXE identity check, profiling counters
       runtime/vfs         Windows paths → game/ and user/ folders
       core/memory         guest 4 GiB address space in one host reservation (host = base + guest)
       core/guest_heap     HeapAlloc / GlobalAlloc / LocalAlloc
       loader/pe_loader    maps SPEED2.EXE at 0x400000, binds imports to HLE thunks
       cpu/                x86 semantics shared by the interpreter and the recompiled code:
                           ops.h (integer, lazy flags), x87_ops.h (FPU), mmx.cpp, interp.cpp
       cpu/aot_rt.h        runtime support for generated code (calls, fused flags, helpers)
       generated/          YOUR recompiled game code (not part of the project)
       hle/                kernel32, user32, advapi32 (registry), winmm, ws2_32, …;
                           COM objects for DirectInput 8 and DirectDraw
       gfx/                Direct3D 9 → GLES 3.2: device and resources (d3d9.cpp), draws (d3d9_draw.cpp),
                           shader bytecode → GLSL (shader_translator), fixed-function emulation (ffp),
                           texture formats incl. DXT decode (texconv), EGL (gl_context)
       audio/dsound        DirectSound buffers mixed into an AAudio stream
       platform/           input state (pads → key events), window
```

- **Guest ↔ host calls.** Imported functions and COM methods are 4-byte thunk slots at
  `0x7F000000` that dispatch to C++ (`hle::dispatch`). Host → guest callbacks (window procedure,
  timers, DirectInput enumeration) use `hle::call_guest`.
- **COM objects** live in guest memory as `[vtable][id]`; the id indexes a lock-free table of host
  objects.

### Static recompiler (`tools/recomp/recomp.py`)

- **Discovery.** Starts from the entry point, every code pointer in the relocation table (which
  survives in an unnamed section at RVA `0x4F5000`) and the optional device profile. It follows call
  targets to a fixed point and resolves switch jump tables through relocated table entries. Result:
  ~18.6k functions, 1.18M instructions.
- **Emission.** One C++ function per guest function: basic blocks are `goto` labels, direct calls are
  direct C++ calls, and guest registers live in locals. Semantics come from the interpreter's own
  helpers, so both engines give bit-identical results. 98% of instructions are native; the rest
  (mostly MMX/SSE/3DNow!) are single-stepped by the interpreter in place.
- **Flag optimisation.** A per-function flag liveness pass. Flag producers whose flags are never
  read compute only their result (85%). A `cmp`/`test`/`add`/`sub`/`inc`/`dec` followed by
  `jcc`/`setcc`/`cmovcc` becomes a direct C++ comparison (100k branches).
- **x87** instructions call an always-inline core with constant operands, so each folds to straight
  code on host doubles.
- Output is written atomically (temp folder, then swapped in).

### Graphics

- **Coordinates.** Frames are rendered top-down, and Present flips while blitting to the window.
  The vertex epilogue applies D3D's Y flip, half-pixel offset and depth range.
- **Shaders.** vs/ps 1.x–2.0 bytecode is translated to GLSL ES 3.20. Fixed-function stages
  become generated shaders keyed by state.
- **Textures.** DXT1/3/5 are decoded on the CPU, because Mali GPUs have no S3TC support.
- **Dynamic geometry** (`*UP` draws) streams through an unsynchronised mapped ring buffer.
- **State blocks** are compiled to `memcpy` ranges.

## Performance

Measured on the reference phone, free-roam while driving at speed: **48–60 FPS** (vsync-capped at 60).
Menus run at 60 FPS. The log reports, every 5 s:

```
presented N frames, FPS ...
  gfx/5s: draw / present / texture upload time, ring-buffer traffic
  cpu/5s: instructions still run by the interpreter (should be ~0.01%)
```

| Optimisation | Effect |
|---|---|
| Static recompilation instead of interpretation | 7 → 21 FPS free-roam |
| Inline x87 core | removed 31% of the main thread; 21 → ~55 FPS |
| Flag liveness and branch fusion | removed lazy-flag materialisation (6.7%) |
| Mapped, unsynchronised vertex ring | removed 1.6 ms stalls per `*UP` draw |
| Lock-free COM lookup, sampled stats timing | removed ~9% mutex/clock overhead |
| Per-attachment FBO cache, no redundant FBO binds | removed per-switch re-attach and revalidation (~5%) |
| Per-program uniform shadow, render-state shadow | draw cost ~14 → ~6 µs; max-settings free-roam 22 → 33–52 FPS |

### Profiling on the device

```powershell
adb shell simpleperf record --app com.rea.nfsug2 -e cpu-clock -f 2000 --duration 15 -o /data/local/tmp/perf.data
adb pull /data/local/tmp/perf.data
python $NDK/simpleperf/binary_cache_builder.py -i perf.data -lib android/app/build/intermediates/merged_native_libs/debug
$NDK/simpleperf/bin/windows/x86_64/simpleperf.exe report -i perf.data --symfs binary_cache --sort comm,symbol
```

Add `--call-graph dwarf,8192` (short durations) to see callers.

**Frame capture:** `adb shell touch /sdcard/Android/data/com.rea.nfsug2/files/user/capture` makes the
next frame write `user/capture.txt` (every draw: render target, shaders, bound textures with format /
size / texture-transform flags, key render states, plus `SetTexture` and state-block events),
`user/shaders/*.glsl` (translated shaders) and `user/rt_*.ppm` (each sampled render target). Generated functions appear as
`F_<guest address>`.

## Development

```powershell
tools/run_device.ps1             # build, install (keeps data), autostart, print the log tail
tools/run_device.ps1 -Trace      # also log the first 32 calls of every Win32/COM function
tools/run_device.ps1 -NoBuild    # reinstall and launch the last build
```

`run_device.ps1` builds whatever is in `generated/`; run `build_apk.ps1` (or `recomp.py`) after
changing the recompiler. When several ADB transports list the same phone, set `$env:ANDROID_SERIAL`.

Other tools:

| Tool | Purpose |
|---|---|
| `tools/pe_survey.py`, `tools/isa_census.py` | Import survey and instruction census of `SPEED2.EXE` (output in `analysis/`) |
| `tools/tests/fused_flags_test.cpp` | Checks the recompiler's fused conditions and flag-free forms against the interpreter (49M cases). Build with NDK clang `--target=aarch64-linux-android29 -std=c++20 -O2 -static-libstdc++ -I android/app/src/main/cpp`, push and run with adb. |

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| Very low FPS; log says `AOT: ... does not match` | The phone's `SPEED2.EXE` differs from the one the APK was built from. Rebuild with `build_apk.ps1` from the same file you pushed. |
| Launcher says `SPEED2.EXE` not found | Push the data again (`-PushData`), or check the folder name `files/game/`. |
| Game stops at the disc check | The 0-byte `foobar` marker file is missing from `files/game/`. |
| `adb` lists the phone twice | Set `$env:ANDROID_SERIAL` to one of the entries. |
| Wireless ADB stops connecting | Re-enable Wireless debugging (its port changes), then `adb mdns services` / `adb connect`. |
| Status line at the bottom shows `Memory fault @… (EIP …)` or `CPU fault at …` | The game's code crashed; the details (registers, stack) are in `files/user/log.txt`. Please report the line. |
| Anything else | Read `files/user/log.txt` (and `log.prev.txt` after a crash). |

## Status and roadmap

Working: boot to gameplay, career, free-roam and races, saves, menus, rendering (including max
settings: car reflections, road reflections, light glow, motion blur), audio, touch and controller
input, static recompilation with identity check.

Fixed for max graphics settings (2026-11-27):

- **Crash ("Memory fault @00000048") when enabling car reflections / changing resolution.** In
  D3D9, a texture's surfaces share the texture's reference count. The game releases the cube texture
  right after `GetCubeMapSurface`, which destroyed it in the old model. Surfaces now forward
  AddRef/Release to their texture, and render-target cube maps are real GL cube maps with
  per-face framebuffers.
- **Blue "sheet" road / streaky car reflections.** ps 1.1–1.3 `tex` ignored `D3DTTFF_PROJECTED`
  (projected light maps and the planar road reflection were sampled unprojected), and
  `texm3x2*/texm3x3*/texdp3/texreg2*/texbem` dropped source modifiers such as `_bx2`. Both are fixed
  (projection is part of the ps 1.x shader-variant key).
- **Audio-library race.** The game serialises its non-reentrant audio library by suspending the
  audio thread (`SuspendThread` from `0x5BE1E0`), which the runtime ignored (fault at `0073927D`).
  `SuspendThread` now stops the target at its next safe point (guest function entry, interpreter
  step, or return from host code).
- **`shld`/`shrd` are native**, which removes the interpreted `_allshr` hot spot (millions of
  instructions per second in some scenes).

Memory at max settings: ~450–800 MB resident, guest heap ~185 MB (logged every 5 s as `mem:`).

Open:

- **Max settings performance:** free-roam 33–52 FPS and races ~28–40 FPS (up to ~1,750 draws per
  frame). The game thread is CPU-bound by its own code plus GL submission. The next step would be a
  separate GL submission thread (record D3D calls, replay on a render thread).
- **Audio decoder thread** still interprets its MMX code. It runs on its own core, but
  native MMX emission would cut its CPU use.
- **GPU driver overhead** (~17% at ~800 draws/frame) could be cut by caching GL state.
- **DXT textures** are decoded to RGBA8 (4–8× their size); transcoding to ASTC would save memory.
- **Controller mode:** native DirectInput gamepad (analog steering) is disabled (`kExposeGamepad`)
  until it matches the game's controller configuration. Rumble is not implemented yet.
- **Robustness:** SEH `RaiseException`, hiding the mouse cursor.
