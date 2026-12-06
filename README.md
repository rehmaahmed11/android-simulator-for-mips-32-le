# AliSimulator Android

An **experimental Android port**, not yet a replacement for AliSimulator. It now contains the original AliSimulator C++ MIPS interpreter and a minimal Android machine wrapper. The app can inspect firmware files, and can experimentally execute a **raw flat C3503 maincode binary** loaded at `0x80000200`, with UART output and a limited 720×576 ARGB1555 GMA preview. Select **Run flat C3503 binary** for a raw payload (not an `.abs` flash image or an `ALIFW01` OTA). Use **Stop emulation** to stop; leaving the app also stops the run. Never use this experimental emulator as evidence that firmware is safe on physical hardware.

## Current limitations

This is **not feature parity** with desktop AliSimulator. Flash-image boot, compressed maincode loading, remote/IR, complete GMA/GE graphics, front panel, complete UART, chip-family detection, sidecars, SPI flash, interrupts and peripheral models, USB, tuners and synthetic TS are not yet implemented. The runner uses a fixed C3503 identity and 32 MiB RAM, and most device registers are only memory. Arbitrary raw binaries may fault or run incorrectly. The GMA renderer only supports a single 720×576 ARGB1555 region and ignores positioning, global alpha and other layers.

A host-side test with the referenced project's custom flat firmware reached the display initialization message, then stopped with a CPU fault after the firmware's flash probe failed. No full firmware boot or Android device execution has been verified. The reference desktop HW102 integration test also failed its graphics-operation assertion for both bundled HW102 images in this environment.

The firmware inspector reports SHA-1/SHA-256 and, for candidate ALi flash images, inspects chunk headers and MPEG-2 CRCs. NCRC entries are not checked. Inspection reads up to 32 MiB into memory and is neither authentication nor complete validation. Firmware remains user-supplied; none is included in the Android APK. Vendor-derived images can contain private keys and user data; check rights and remove sensitive data before redistribution.

## Build

Use JDK 17, Android SDK platform 35, Android NDK, CMake 3.22.1, and Gradle 8.9. Run `gradle :app:testDebugUnitTest :app:assembleDebug`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds on pushes and pull requests and can be started manually using **Actions → Build Android APK → Run workflow**. After a successful run, download the **AliSimulator-debug** artifact from the run page; it contains the debug APK and its SHA-256 checksum and is retained for 30 days. The workflow must be pushed to GitHub before it can run. This environment has no Android SDK/JDK, so the APK build and device behavior have not been verified locally.

The native interpreter and minimal machine smoke test can be exercised on a Linux host with g++:

```
g++ -std=c++17 -O2 -fexceptions -Iapp/src/main/cpp native_tests/machine_test.cpp app/src/main/cpp/machine.cpp app/src/main/cpp/alicore/alicore.cpp app/src/main/cpp/alicore/alicore_exec.cpp app/src/main/cpp/alicore/alicore_fpu.cpp -o /tmp/alisim-test
/tmp/alisim-test
```

This checks a synthetic MIPS program, UART transmit and one ARGB1555 pixel, not a firmware boot.

## Source provenance

`app/src/main/cpp/alicore/` is copied unchanged from `alisimulator/cpp/emulator/` at commit `3bfa8a729fce1114bade5699007c4070ca949f6d` in `rizwanahmedsora9-pixel/Hardware-Firmware`, identified by the supplied hardware blueprint. The blueprint's named branch was unavailable. The repository did not advertise a license in GitHub's repository metadata; confirm the applicable source license and permission before redistributing the core or an APK containing it. Performance and hardware-compatibility claims in the blueprint have not been independently verified here.

The original desktop simulator supplied with this repository is preserved in `alisim portable 3.zip` and the reference source copy in `desktop/` (extracted firmware images are not tracked separately); consult `desktop/README.txt` and `desktop/notes/` for its usage and limitations.
