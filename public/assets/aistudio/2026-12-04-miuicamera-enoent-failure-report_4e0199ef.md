# MiuiCamera APK ENOENT on ColorOS 17 (sweet) — Full Failure Report

Date: 2026-12-04
Device: Xiaomi Redmi Note 10 Pro Max (sweet/sweetin), product `OP595DL1`, model `CPH2573`
ROM: ColorOS 17 port (Android 16 base), KernelSU-Next root
Kernel: `4.14.357-openela #11 SMP PREEMPT`
Constraint for this investigation: **do not change the device SELinux enforcing state** (Enforcing=1 must stay). No permissive tests anymore.

Purpose of this document: hand every failure, contradiction, and already-ruled-out cause to an external AI (Google AI Studio) so it can propose the next fix without repeating the dead ends.

---

## 1. Symptom

`com.android.camera` (the ported OPPO/OnePlus Leica camera) cannot start. It dies ~15 ms after launch.

```
linker  : Warning: unable to resolve "/system/priv-app/MiuiCamera/MiuiCamera.apk": No such file or directory
ziparchive: Unable to open '/system/priv-app/MiuiCamera/MiuiCamera.apk': No such file or directory
         : Failed to open APK '/system/priv-app/MiuiCamera/MiuiCamera.apk': I/O error
DexPathList[[], ...]
ClassNotFoundException: Didn't find class "androidx.core.app.CoreComponentFactory"
NullPointerException at ActivityThread.handleBindApplication
```

Process facts at death:
- Package: `com.android.camera`
- UID: `10409`
- SELinux context: `u:r:priv_app_36:s0:c512,c768`
- `CapEff: 0000000000000000`

The same ENOENT occurs system-wide for this path. `systemui` (PID 3327, real UID **10297**) hit it at 16:03:31 while preloading assets:

```
E ndroid.systemui: Failed to open APK '/system/priv-app/MiuiCamera/MiuiCamera.apk': I/O error
W ziparchive     : Unable to open '/system/priv-app/MiuiCamera/MiuiCamera.apk': No such file or directory
W ResourcesManager: failed to preload asset path '/system/priv-app/MiuiCamera/MiuiCamera.apk'
```

`pm path com.android.camera` returns `/system/priv-app/MiuiCamera/MiuiCamera.apk`.

---

## 2. Environment / mechanism

- Module: `/data/adb/modules/starlight_leica64_coloros17`
  - `post-fs-data.sh` self-mounts overlays (anti-bootloop logic present)
  - `service.sh`, `sepolicy.rule`, `system.prop`
  - `system/priv-app/MiuiCamera/MiuiCamera.apk` (206,423,308 bytes)
  - `system/etc/permissions/privapp-permissions-com.android.camera.xml`
  - `system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml`
  - `system/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml`
- APK on disk: mode 0644, root:root, nlink 2, inode 210748, dev 253:53 (f2fs on `/dev/block/dm-53` = userdata), mtime 2026-12-04 14:47.
- `/data/adb` is mode 0700 root. App UIDs cannot traverse it. That is expected for KernelSU.
- KernelSU-Next: `ksud 3.0.0`; `su_compat=1`, `selinux_hide=1`; `mount_hide=0`, `kernel_umount=0`, `avc_spoof=0`; `susfs=0`.
- Zygisk is not running (`zygisk_running: false`).
- `adb shell` is root (`uid=0`, domain `u:r:ksu:s0`).
- `runcon u:r:priv_app_36:s0 ...` is denied. There is no tool to set the app domain for a test shell.
- No strace, no kprobes/syscall tracepoints. `/sys/kernel/tracing/uprobe_events` exists; `options/event-fork` and `set_event_pid` exist.
- Android app processes get **per-launch singleton mount namespaces** on this ROM (`mnt:[40265348xx]`). init is `4026531840` (658 procs), one shared namespace `4026533854` (121 procs), and many per-process namespaces. This is not stock AOSP behavior and is central to the investigation.

---

## 3. Mount stack at `/system/priv-app` (app namespace mountinfo)

Captured from a frozen camera process (mount IDs / parent IDs):

| Mount ID | Parent | Dev | Mountpoint | Type | Source/lowerdir | Master |
|---|---|---|---|---|---|---|
| 2000000110 | 6835 | 0:4096 | `/system/priv-app` | overlay | module `system/priv-app` : `/system/priv-app` | 200000 |
| 7720 | 2000000110 | 0:102 | `/system/priv-app` | overlay | `/data/local/tmp/starlight_privapp` | 200024 |
| 8315 | 7720 | 0:142 | `/system/priv-app` | overlay | `/data/local/tmp/starlight_privapp_real` : `/mnt/real_system/priv-app` | 200025 |
| 8316 | 8315 | 253:53 | `/system/priv-app/MiuiCamera` | f2fs bind | source `/adb/modules/starlight_leica64_coloros17/system/priv-app/MiuiCamera` (i.e. `/data/adb/...`) | 51 |
| 8317 | 8315 | 0:153 | `/system/priv-app` | overlay | same lowerdir as 0:142 | 200026 |

Key structural facts:
- The **bind mount 8316 is attached below overlay 8315, while 8317 (0:153) is stacked on top of 8315 at the same mountpoint**. Path lookup lands on 8317 and never sees the bind. The bind is therefore **ineffective**.
- 0:142 and 0:153 are duplicate overlays made during experiments.
- `stat -f` on the APK reports `fstype=overlay` in init ns and in the app ns; the f2fs bind is not what serves the path.
- init namespace stack (partially captured): mount `2000000000` (0:4096, shared:200000) → `8685` (0:102, shared:200024) → 0:142 → 0:153.
- A namespace sweep found the `MiuiCamera` bind string in every namespace; overlay lines do not contain the string, so this only proves the bind is present, not that it is reachable.
- `/mnt/real_system/priv-app` (stock system) contains **no `MiuiCamera` directory**. The stock system does not ship this camera.

---

## 4. Verified facts that contradict the ENOENT

These were all measured on a **frozen** camera process (`kill -STOP` before it crashes), inspecting its own namespace:

1. `head -c 4 /system/priv-app/MiuiCamera/MiuiCamera.apk` → `PK`, exit 0:
   - as root,
   - as UID 10409,
   - as UID 1000,
   - inside the app's mount namespace via `nsenter -t <pid> -m`.
2. `ls -la` inside the namespace shows the APK (206,423,308 bytes, 0644 root, nlink 2) and the directory (0755).
3. `stat -f` on the APK shows `overlay` in init ns and in the app ns, including when running as UID 10409.
4. The frozen process has `Uid: 10409`, `CapEff: 0000000000000000`, `State: T`, context `u:r:priv_app_36:s0:c512,c768`.
5. Outside the namespace as UID 10409 with zero caps (`busybox setuidgid`), the APK also opens fine in init/zygote/systemui namespaces. (Caveat: `setuidgid` keeps the `ksu` SELinux domain.)

So by every *visible* mount/credential check, the file exists and is readable by the app's UID. The app still gets ENOENT.

---

## 5. Failures and dead ends (cumulative)

### F1. Original module overlay did not reliably serve the APK
The module's pfd overlay chain at `/system/priv-app` was not the topmost mount and was hidden/stacked by later overlays. Path resolution ended on other overlay layers. Repro/verification by mountinfo (see section 3).

### F2. Bind mount placed under a hidden layer
The `MiuiCamera` bind (mount 8316) has parent 8315 while a sibling overlay (8317, 0:153) is mounted on top of 8315 at `/system/priv-app`. The bind is never reached using normal path walk. Fixing layer order in experiments did not fix the app.

### F3. Module `etc/permissions` and `etc/sysconfig` overlays silently fail
`starlight_leica_pfd.log` reports mount exit codes 0, but:
- `/system/etc/permissions` contains **no** `privapp-permissions-com.android.camera.xml`
- `/system/etc/sysconfig` contains **no** `hiddenapi-package-whitelist-com.android.camera.xml`
- `grep -r com.android.camera` in both merged dirs finds nothing.

Consequences (secondary, not the ENOENT cause): the app never gets its privileged permissions (CAMERA, SYSTEM_CAMERA, WRITE_MEDIA_STORAGE, WRITE_SECURE_SETTINGS, MODIFY_AUDIO_ROUTING, INTERACT_ACROSS_USERS, START_ACTIVITIES_FROM_BACKGROUND, STATUS_BAR, PACKAGE_USAGE_STATS, MOUNT_UNMOUNT_FILESYSTEMS, ACCESS_LOCAL_NETWORK) and its hidden-api whitelist is not applied.

### F4. `dumpsys package` shows a broken dexopt state
```
Dexopt state: [com.android.camera]
  path: /system/priv-app/MiuiCamera/MiuiCamera.apk
  arm64: [status=run-from-apk] [reason=unknown] [primary-abi] [location is error]
queryable via uses-library: (empty)
```
"location is error" is abnormal and was never explained.

### F5. DAC was ruled out, but only under the wrong SELinux domain
UID 10409 with zero capabilities can read the APK via `setuidgid`, but `setuidgid` keeps the process in `u:r:ksu:s0`, not `u:r:priv_app_36:s0:c512,c768`. This proves ordinary DAC is not the blocker; it does not prove domain-specific behavior is innocent.

### F6. The SELinux permissive test is unreliable and must not be repeated
A global permissive test previously still reproduced the failure with no `avc: denied`. However, KernelSU-Next `selinux_hide=1` can mask/report enforcement state changes, so it is not established that permissive actually took effect during that test. **Do not change enforcing state**: it breaks Play Integrity and the user forbade it.

### F7. Zygisk / KernelSU toggles ruled out
Zygisk not running. `mount_hide=0`, `kernel_umount=0`, `avc_spoof=0`, `susfs=0`, `umount_paths=0`. dmesg only shows KernelSU `su->sh` hooks (`ksu_handle_stat/faccessat/execveat_sucomp`), which are for the `su` path, not app paths.

### F8. **Critical methodology flaw: `nsenter -m` without setting root**
All "the app namespace can read the APK" results used:
```
busybox nsenter -t <pid> -m busybox setuidgid 10409 ...
```
BusyBox `nsenter` has `-r[DIR] Set root directory` and it was **not used**. Entering a mount namespace does **not** change the caller's root/`fs->root`; path lookups can therefore resolve through the caller's root mount without crossing the target namespace's mount tree. The successful reads may have been resolved in the init namespace, not the app's real path view.

This is the leading reason the "file is readable but the app gets ENOENT" contradiction exists. Earlier conclusions that "the app namespace is fine at the VFS level" are **not trustworthy** until repeated with root switching.

### F9. App lifetime is ~15 ms; normal capture misses it
`pidof` polling and `am start -D` miss the process. Workaround that works: a tight watcher loop around `am start` that runs `kill -STOP <pid>` the instant `pidof` reports the package. Caught PIDs 7865, 8034, 8485; each had a fresh singleton mount namespace. It is not yet proven that the frozen process is the one that would crash (freeze happens before `handleBindApplication`; the namespace/root may still change after resume).

### F10. Freeze/resume crash was not matched by PID
After inspecting the frozen process, it was unfrozen with `kill -CONT` **and** `am force-stop` was issued. The force-stop kills it, so the crash log after unfreeze was never correlated to the same PID. It is unverified that the frozen process would have crashed, and unverified that its captured namespace is the final one used at crash time.

### F11. Low crash PID 2726 is unexplained
The original crash log references a low PID (2726). Catchable instances are now high PIDs (7865/8034/8485). The origin of the low-PID report was never resolved; it may have been a preload/zygote event, but this was not proven.

### F12. `systemui` (UID 10297) hits the same path failure
This makes the bug broader than the camera app and argues against a camera-app-specific sandbox. A read test with the *real* systemui UID (10297, not 1000) has not been run.

### F13. Device module source is not in the host repo
`roms/coloros/fixes/miuicamera-ksu` on the host is a different, older module (`miuicamera_sweet`, 108,368,332 B APK, sha256 `21de5c4c...`, bake-in primary). The device module `starlight_leica64_coloros17` source was not located, so fixes cannot be diffed against a known-good variant.

---

## 6. Ruled out (with caveats)

| Cause | Status | Basis |
|---|---|---|
| Missing file / bad path | Ruled out | `pm path`, file listing, 206 MB APK present |
| Wrong mount (timing of module mount) | Ruled out for init ns | mountinfo shows overlays long before crash |
| Ordinary DAC / permissions | Ruled out | UID 10409 zero caps reads file in all testable namespaces |
| `/data/adb` 0700 blocking app | Ruled out for the *mounted* overlay | overlay lower is resolved by kernel at mount time; path served via overlay, not app traversal of `/data/adb` |
| SELinux standard type enforcement | Unproven / do not retest | permissive test was inconclusive (F6); no AVCs observed; SELinux must stay enforcing |
| Zygisk | Ruled out | `zygisk_running: false` |
| KernelSU mount hiding | Ruled out | all relevant toggles disabled; dmesg shows su-only hooks |
| Bind mount as the serving layer | Ruled out | bind is hidden under 0:153 overlay; path served by overlay |
| Overlayfs unreadable lower | Ruled out for test contexts | `PK` read succeeds, `stat -f` = overlay |

---

## 7. Leading hypotheses (ranked)

### H1 (primary): `fs->root` / mount-namespace mismatch in per-app namespaces
This ROM gives app processes singleton mount namespaces. If the process enters the new mount namespace (or is created in it) without its root path being re-anchored, `fs->root` can reference a mount tree that does not contain the module overlays. Path walk then resolves `/system/priv-app/MiuiCamera` on the stock system (which has no `MiuiCamera`, section 3) and returns ENOENT, even though the process's namespace, inspected through `/proc/<pid>/mounts` or via a non-root-switching `nsenter`, looks correct.

The flawed `nsenter -m` tests (F8) are fully consistent with this: they resolved through the caller's (init) root and succeeded, while the app resolved through its own `fs->root` and failed.

Decisive tests (read-only):
1. Freeze a fresh camera process with the SIGSTOP watcher.
2. From init ns, read the app's real root path:
   - `readlink /proc/<pid>/root`
   - `stat -c '%d %i' /proc/<pid>/root /`
   - `head -c 4 /proc/<pid>/root/system/priv-app/MiuiCamera/MiuiCamera.apk` as root and as 10409
   - same with `ls -la /proc/<pid>/root/system/priv-app/MiuiCamera`
3. Re-run the namespace read **with root switching**:
   - `busybox nsenter -t <pid> -m -r /proc/<pid>/root busybox setuidgid 10409 head -c 4 /system/priv-app/MiuiCamera/MiuiCamera.apk`
   - compare with `busybox nsenter -t <pid> -m` (old, root not set)
4. Compare the mountinfo of the process's root mount (mountpoint `/`) with the mount that serves `/system/priv-app`; check whether the app's root mount, under `__lookup_mnt` in its own namespace, can cross into mounts 2000000110/7720/8315/8317.
5. Look at `/proc/<pid>/status` Dumpable and `/proc/<pid>/mountinfo` root/mountpoint fields.

If `/proc/<pid>/root/...` is ENOENT, H1 is confirmed. Fix directions then are about mount propagation/namespace creation (e.g., ensure the module mounts are present in the mount tree referenced by the app's root, or prevent the ROM's per-app namespace from detaching the root path), not about the APK location.

### H2: Negative dentry cached before the overlay
The process may have looked up the path before the mount stack became visible in its namespace and cached a negative dentry. Fix would require ensuring mounts exist before the app namespace/process is created, or a different mount location.

### H3: Domain-specific kernel/LSM behavior
`u:r:priv_app_36:s0:c512,c768` with MLS categories could interact with an LSM or KernelSU hook in a way that yields ENOENT. Cannot be tested safely without changing enforcing state (forbidden). No AVCs observed so far.

### H4: Freeze artefact / stale namespace
The frozen namespace may not be the final one (F9/F10). Re-test by unfreezing without force-stop and correlating crash PID to the frozen PID, plus verifying namespace ID just before death.

### H5: Overlayfs lower-only + per-app namespace quirk
All stacked overlays are lower-only (no upper/work). Some overlayfs/namespace combinations mishandle lookup of lower directories that are unreachable in a per-app namespace. The duplicate 0:153 layer should be removed to simplify.

---

## 8. Recommended next steps (fast, read-only, no SELinux changes)

1. Repeat the app-namespace test **with root switching** (H1 test above). This is the single most important step; it may collapse the entire contradiction.
2. Capture `/proc/<pid>/root` readability as root and UID 10409 while frozen.
3. Unfreeze one caught process **without** `am force-stop`, wait 5 s, and check whether that exact PID dies with the ENOENT. This validates the freeze methodology.
4. Test the real systemui UID: `busybox nsenter -t 3327 -m -r /proc/3327/root busybox setuidgid 10297 head -c 4 /system/priv-app/MiuiCamera/MiuiCamera.apk`.
5. Remove the duplicate experimental overlay (0:153) in a test cycle, leaving a single deterministic top layer, and re-check mountinfo order.
6. If H1 is confirmed, inspect how the ROM creates per-app mount namespaces (ColorOS sandbox/dual-app mechanism) and whether module mounts are propagated before that namespace is created. Compare with a stock app's namespace (one that boots fine) to see the mount/root invariant.
7. Only if needed and without touching enforcing state: use the existing uprobe capability (`/sys/kernel/tracing/uprobe_events`, `options/event-fork`, `set_event_pid`) on libc `openat` to capture the app's own path resolution and return value.

Useful frozen-process capture script pattern:
```sh
( for i in $(seq 1 2000); do
    p=$(pidof com.android.camera | tr ' ' '\n' | head -1)
    [ -n "$p" ] && kill -STOP "$p" 2>/dev/null && echo "$p" > /data/local/tmp/frozen_pid.txt && break
    sleep 0.01
  done ) &
am start -n com.android.camera/.Camera
# wait for frozen_pid.txt, then inspect with /proc/<pid>/... and nsenter -r
kill -CONT "$(cat /data/local/tmp/frozen_pid.txt)"
```

---

## 9. Hard constraints for whoever continues

- **Never set SELinux permissive or change enforcing.** The user explicitly forbade it (breaks Play Integrity). Enforcing must remain 1.
- Do not flash or reboot while diagnosing; the current on-device mount stack is the evidence.
- Do not `chcon` system files or modify `/system` in place.
- Do not run `pkill -f <scriptname>` over adb (matches the running script itself and kills it).
- Keep changes reversible and recorded.
- The deliverable expected by the user is a working camera, but a precise root cause is acceptable if it identifies the ROM/namespace behavior to fix.

---

## 10. Evidence inventory

On device:
- `/data/local/tmp/ns_capture.txt` — app ns, creds, mounts
- `/data/local/tmp/frozen_pid.txt`, `freeze_out.txt`, `fstype_out.txt` — freeze tests
- `/data/local/tmp/starlight_leica_pfd.log` — module pfd mount rc=0 log
- `/data/local/tmp/catch3.sh`, `freeze_test.sh`, `fsid_test.sh`, `ns_map.sh`, `modsys.sh` — capture scripts
- `/proc/1/mounts`, `/proc/1/mountinfo` — init mount stack
- `/data/adb/modules/starlight_leica64_coloros17/` — module payload and scripts

On host:
- `/home/starlight/Projects/Starlight Ports/roms/coloros/logs/2026-12-03-leica-68-crash-static.md` — static APK diff (not the runtime cause)
- `/home/starlight/Projects/Starlight Ports/roms/coloros/fixes/miuicamera-ksu/` — different/older module, not the device module
- `/tmp/opencode/*.sh` — host copies of device scripts

Key device identifiers:
- Module overlay dev 0:4096; experiment overlays 0:102, 0:142, 0:153; data f2fs 253:53
- APK inode 210748, 206,423,308 bytes, 0644 root:root
- Camera UID 10409, context `u:r:priv_app_36:s0:c512,c768`, zero capabilities
- systemui PID 3327, UID 10297

---

## 11. One-paragraph summary for the AI

On a ColorOS 17 port for sweet under KernelSU-Next, a ported MiuiCamera APK at `/system/priv-app/MiuiCamera/MiuiCamera.apk` returns ENOENT to `com.android.camera` (UID 10409, `priv_app_36`, zero caps) and to systemui moments after boot, even though the APK is present on disk, the overlay stack at `/system/priv-app` contains it, and reads as UID 10409 succeed when tested through `/proc`/`nsenter` from the init namespace. This ROM assigns each app a singleton mount namespace. The tests that "proved" readability used `busybox nsenter -t PID -m` **without `-r`**, so they may have resolved through the caller's root mount rather than the app's `fs->root`. The leading hypothesis is an app mount-namespace/root mismatch: the process's root path resolves against a mount tree that lacks the module overlays, so the path falls through to the stock system, where no `MiuiCamera` directory exists, yielding ENOENT. Decisive next test: freeze the app and read `/proc/PID/root/system/priv-app/MiuiCamera/MiuiCamera.apk` and re-run `nsenter -m -r /proc/PID/root` as UID 10409. Do not test by changing SELinux enforcing state; that is forbidden and breaks integrity.
