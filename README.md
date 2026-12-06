# AliSimulator Android

An **experimental Android port**, not yet a replacement for AliSimulator. Select **Choose firmware and run** to load a raw flat `.bin`, an ALi chunked `.abs`/`.bin` image containing an LZMA maincode chunk, or an `ALIFW01` OTA payload. For flash images with a boot-ROM-style signature, the app now starts the bootloader from emulated C3503 SRAM. Other images use the experimental direct-maincode path at `0x80000200`. Both paths remain incomplete. The choice of filename extension does not determine the format. Stop with **Stop emulation**; leaving the app stops the run. Never use this experimental emulator as evidence that firmware is safe on physical hardware.

## Current limitations

Successful file loading does **not** mean the firmware will run. This is **not feature parity** with desktop AliSimulator: full flash-image boot, remote/IR, complete GMA/GE graphics, front panel, complete UART, chip-family detection, sidecars, complete SPI flash write behavior, interrupts and peripheral models, USB, tuners and synthetic TS remain unimplemented. The runner uses a fixed C3503 identity and 128 MiB RAM, and most device registers are only memory. Raw binaries are assumed to be C3503 maincode linked at `0x80000200`. Other `.abs`/`.bin` layouts and architectures cannot be reliably recognized or run. The GMA renderer only supports a single 720×576 ARGB1555 region.

The HW102 vendor image's maincode was decompressed and checked against the reference SHA-256. A host test of the experimental boot-ROM path, with ready-bit and SPI identification emulation, passed the second-stage bootloader and decompression and reached application code. After four billion guest instructions it was still in an idle loop at `0x801c2588`; no usable screen or successful boot was verified. The interpreter takes billions of instructions for decompression, so this path is currently impractical on a phone. This is **not a working HW102 boot**. Boot-ROM style detection is a heuristic, not chip-family detection; the machine still reports a C3503 identity even for other families. A custom flat firmware previously reached display initialization but also stopped after its flash probe failed. Android device execution has not been verified. The desktop HW102 integration test also failed a graphics-operation assertion in this environment.

Maincode CRCs are checked when present; ALi `NCRC` skips checking. `ALIFW01` header and payload CRCs are checked. Input and decompressed data are bounded to 32 MiB (flash images are further limited to 16 MiB) and the LZMA dictionary memory is limited; these checks are not firmware authentication. No firmware is included in the Android APK. Vendor-derived images can contain private keys and user data; check rights and remove sensitive data before redistribution.

## Build

Use JDK 17, Android SDK platform 35, Android NDK, CMake 3.22.1, and Gradle 8.9. Run `gradle :app:testDebugUnitTest :app:assembleDebug`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds on pushes and pull requests and can be started manually using **Actions → Build Android APK → Run workflow**. After a successful run, download the **AliSimulator-debug** artifact from the run page; it contains the debug APK and its SHA-256 checksum and is retained for 30 days. The workflow must be pushed to GitHub before it can run. This environment has no Android SDK/JDK, so the APK build and device behavior have not been verified locally.

The native interpreter and minimal machine smoke test can be exercised on a Linux host with g++:

```
g++ -std=c++17 -O2 -fexceptions -Iapp/src/main/cpp native_tests/machine_test.cpp app/src/main/cpp/machine.cpp app/src/main/cpp/alicore/alicore.cpp app/src/main/cpp/alicore/alicore_exec.cpp app/src/main/cpp/alicore/alicore_fpu.cpp -o /tmp/alisim-test
/tmp/alisim-test
```

This checks synthetic MIPS programs, UART transmit, an ARGB1555 pixel, flash reads and JEDEC identification, ready bits, watchdog reset detection, and boot-ROM entry, not a firmware boot.

## Source provenance

`app/src/main/cpp/alicore/` is copied unchanged from `alisimulator/cpp/emulator/` at commit `3bfa8a729fce1114bade5699007c4070ca949f6d` in `rizwanahmedsora9-pixel/Hardware-Firmware`, identified by the supplied hardware blueprint. The blueprint's named branch was unavailable. The repository did not advertise a license in GitHub's repository metadata; confirm the applicable source license and permission before redistributing the core or an APK containing it. Performance and hardware-compatibility claims in the blueprint have not been independently verified here.

The original desktop simulator supplied with this repository is preserved in `alisim portable 3.zip` and the reference source copy in `desktop/` (extracted firmware images are not tracked separately); consult `desktop/README.txt` and `desktop/notes/` for its usage and limitations.
