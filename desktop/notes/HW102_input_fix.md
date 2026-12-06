# C3503-family remote input — portable bundle notes

## Verified HW102 maincode

The bundle contains two 4 MB images detected as C3503C (`chip_variant == 0xC000`):

| Image | SHA-1 | Maincode |
|---|---|---|
| `dumps/HW102.02.999-V-5079-By-www.receiveroption.com.abs` | `b1572174fac6da422591b6e9049a9696049af0cd` | 9,773,336 bytes |
| `dumps/dump202611220911.abs` | `abca1371e892857ccb5dfca478a464a37dc1c9d1` | Byte-for-byte identical to the first image's decompressed maincode |

The files differ outside maincode. The program recognizes the validated build-5079 maincode fingerprint, so another container with the same code can use the same firmware-specific profile without adding its outer-image hash.

## Automatic behavior

For the verified HW102 maincode, the firmware reads a 16-byte OTP record at offset `0x1C0`, compares it with its computed value, and clears its input gate only on a match. The included sidecars provide that record through the C3503 OTP controller; firmware then clears its own gate. The normal path does not patch guest RAM. If a matching copy is browsed from elsewhere without adjacent JSON, the GUI loads the bundled profile and reports **bundled emulator-only OTP sidecar** in its status line.

For other C3503C/D firmware, if no sidecar or filename supplies IR coding, Auto tries `ext00` and uses the generic firmware key-table scanner. This is best-effort only: a different maincode can have another table format or an OTP gate. **The HW102 OTP record and gate bypass are never applied to a different maincode.** Other C3503 builds may still need firmware-specific validation.

**Important:** the `0x1C0` record is experimental emulator-only test provisioning derived from this firmware's comparison. It is not a physical OTP dump. Hardware identity and physical provisioning remain unverified.

For the verified HW102 build, one RIGHT selects the firmware's active `0x4040` IR profile; the next RIGHT visibly moves the menu. IR frames were tested in emulation, not with a physical remote.

The C3503 model preserves bit 0 of layer 0's GMA enable register `0xB8006300` only for chip ID `0x3503`; C3507 is excluded. End-to-end navigation tests cover the two containers of the same C3503C maincode only.

The GUI's **HW102 gate fallback (manual)** checkbox is enabled only for the verified HW102 maincode and remains unchecked by default. It is a legacy guest-RAM bypass, not the normal fix.

## Validation in this bundle

- `python tests\test_hw102_workaround.py` — 9 image/profile, wrapper-identity, sidecar, and fallback tests.
- `python tests\test_c3503_auto_ir.py` — 2 tests for C3503 Auto coding and explicit-sidecar override.
- `python tests\test_c3503_gma.py` — 3 chip-ID scope, write, and lifecycle tests.
- `python tests\test_hw102_input_fix.py` — end-to-end test for both known containers without manual RAM gate clearing or a test-only GMA hook. Checks OTP record, natural firmware gate clear, layer-0 enable bit, profile selection, IR FIFO drain, GE activity, and visible RIGHT navigation.
- GUI smoke tests under Xvfb confirmed external copies load their bundled HW102 profile and sidecarless C3503C firmware gets the `ext00` best-effort default.
- `hw102_input_fix_capture\metrics.json` records the captured run on the first image: gate `00000000`, GMA bytes `01000400`, GE operations 7 to 10, and 142,362 changed pixels. `before.png` and `after_right.png` are the matching screenshots.

These checks establish emulator behavior only; no physical hardware, OTP, or remote was tested.
