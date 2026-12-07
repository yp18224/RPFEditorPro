# RPF Editor Pro — Android source prototype 0.5.2

## What this source includes
- Android file picker for selecting a `.rpf` archive.
- RPF7 Legacy header and table-of-contents parser for unencrypted `NONE` and `OPEN` archives.
- Folder/file listing.
- Streaming extraction for ordinary binary entries, including raw DEFLATE, with a strict check against the uncompressed size declared in the TOC.
- UI to stage a replacement file, add a file into an existing folder path, or mark a file/folder for deletion.
- Rebuild into a new output document using positional I/O and bounded buffers.
- Rebuild refuses RSC7 resources and encrypted entries instead of risking silent corruption.
- Source data is copied in bounded chunks; entire archives are not loaded into RAM.

## Compatibility status — important
This is not a complete universal GTA V RPF editor and is not yet verified as a release APK.
- AES/NG encrypted TOCs and per-entry encrypted data are not implemented.
- RSC7 resource entries are listed but cannot be extracted/rebuilt.
- GTA V Enhanced/Gen9 support is not implemented.
- Only the RPF7 Legacy `NONE`/`OPEN`, ordinary binary-entry subset is targeted.
- RPF7 entry offsets are stored in 23-bit 512-byte blocks. A total file larger than 1 GB can be processed only while every entry offset remains representable; entries beyond the format's ~4 GiB address range cannot be represented.
- Staged replacement/addition files are copied into app cache. Ensure sufficient free storage.
- SAF providers must provide seekable read/write file descriptors for rebuild.
- The rebuild backend has not yet been validated against a suite of real game archives or in-game loading.

## Build
Follow [`ANDROID-STUDIO-BUILD-GUIDE.md`](ANDROID-STUDIO-BUILD-GUIDE.md). This environment has no Android SDK/Gradle installation, so no APK build or device verification is claimed.

## Required validation before release
1. Build with Android Studio and resolve any environment-specific issues.
2. Test against a small legal RPF7 NONE/OPEN sample.
3. Extract a file and compare its SHA-256 with an independent parser.
4. Replace/add/delete and rebuild to a new file.
5. Re-open rebuilt output with an independent RPF tool and compare extracted hashes.
6. Test on an Android device with a >1 GB archive whose entry offsets remain within RPF7 limits.
7. Do not overwrite original game archives.

## References
- RPF7 format and limits: https://blancodagoat.dev/gtav-rage-formats/rpf-archives/
- CodeWalker RPF implementation: https://github.com/dexyfex/CodeWalker/blob/master/CodeWalker.Core/GameFiles/RpfFile.cs
- Independent RPF reader/writer library: https://github.com/VIRUXE/rpf-archive-rs
- Independent writer implementation: https://github.com/VIRUXE/rpf-archive-rs/blob/main/src/writer.rs

Not affiliated with Rockstar Games.
