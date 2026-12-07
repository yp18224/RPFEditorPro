# Test report — RPF Editor Pro 0.5.2

Date: 2026-12-07

## Passed in this environment
- Kotlin core compile-check: `RpfHeader.kt`, `Rpf7Archive.kt`, and `Rpf7Writer.kt` compile with `kotlinc` against minimal Android API stubs for `ParcelFileDescriptor` and `Os`.
- Header reader audit: changed header reads to positional `Os.pread`, avoiding ownership/closure of the caller's file descriptor.
- Android project metadata inspected: manifest and Gradle Kotlin DSL files are present; app version metadata is aligned to 0.5.2 (versionCode 7).
- Source ZIP integrity check: passed with `unzip -t`.

## Blocked / not run
- Full Android Gradle build and APK generation: no `gradle` executable, Gradle wrapper, Android SDK, or `android.jar` is installed in this environment.
- Installation and launch on an Android device/emulator.
- Functional RPF read/write round-trip against real GTA V archives, including archives larger than 1 GB.
- In-game validation.

## Important limitations
- Current parser/writer supports only RPF7 with NONE/OPEN TOC and ordinary binary entries.
- AES/NG encryption, RSC7 resource entries, RPF8/Enhanced/Gen9 formats, and archives requiring offsets beyond the RPF7 23-bit block address range are not supported.
- The UI limits the visible list to 1,500 entries; archive metadata parsing has a separate safety cap.
- Do not use this prototype on original game archives without a separate backup.

A successful core Kotlin compile-check is not equivalent to a complete Android build or a verified archive round-trip.
