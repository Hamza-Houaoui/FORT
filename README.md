<div align="center">

<img src="docs/images/fort-icon.png" alt="FORT Icon" width="128" height="128" />

# FORT

**Modern Glassmorphism File Explorer, Archive Engine & Power-User Toolkit for Android**

[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3B82F6?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Hamza-Houaoui/FORT)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-0EA5E9?style=for-the-badge)](https://github.com/Hamza-Houaoui/FORT)
[![Tech](https://img.shields.io/badge/Kotlin%202.0-Jetpack%20Compose-7C3AED?style=for-the-badge&logo=kotlin&logoColor=white)](https://github.com/Hamza-Houaoui/FORT)
[![License](https://img.shields.io/badge/License-GPL--3.0-10B981?style=for-the-badge)](LICENSE)

*Built on top of [Banners File Explorer (BFE)](https://github.com/The412Banner/BFE) with a redesigned **FORT** identity, 12 color palettes, 6 animated glassmorphism navigation bar styles, 5 folder icon packs, 16 custom launcher icons, and smart document filtering.*

</div>

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center" width="25%">
      <img src="screenshot/Screenshot_20261203_144407.jpg" alt="FORT Home Dashboard" width="220" /><br/>
      <sub><b>Home Dashboard</b><br/>FORT Shield Wordmark &amp; Spotlight Nav</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshot/Screenshot_20261203_145025.jpg" alt="Folder Icons &amp; Nav Bar Styles" width="220" /><br/>
      <sub><b>Live Customization</b><br/>Folder Packs &amp; Bounce Nav Preview</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshot/Screenshot_20261203_145028.jpg" alt="16 Custom FORT App Icons" width="220" /><br/>
      <sub><b>16 FORT App Icons</b><br/>8 Signature + 8 Editions</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshot/Screenshot_20261203_145052.jpg" alt="Cloud Accounts" width="220" /><br/>
      <sub><b>Cloud &amp; Remote</b><br/>Google Drive, MEGA, OneDrive, Proton…</sub>
    </td>
  </tr>
</table>

<details>
<summary><b>Design Vision / Concept Mockup</b></summary>
<br/>
<img src="screenshot/e71f5d75-9744-40a1-b6b3-e9be4b30afa8.png" alt="FORT Design Concept" width="260" />
</details>
</div>

---

## What's New in FORT

### 1. Dual-Look Theme Engine & 12 Color Palettes
Switch instantly between **Aurora Glass** (real `RenderEffect` frosted glass blur over a living 3-blob backdrop) and **Classic** (clean high-contrast surfaces with palette-colored buttons, outlines, and icons) in **Dark**, **Light**, or **System** mode.

| Core Palettes | New FORT Palettes |
|---|---|
| `Neutral` · Cool slate & blue | `Amethyst` · Royal violet & lavender |
| `Aurora` · Indigo, cyan & magenta | `Gold` · Luxury champagne & obsidian gold |
| `Ocean` · Deep teal & sky blue | `Crimson` · Deep ruby & coral red |
| `Ember` · Warm amber & burnt orange | `Cyber` · Electric neon cyan & mint |
| `Forest` · Emerald & olive green | `Copper` · Burnished bronze & terracotta |
| `Rose` · Berry pink & plum | `Obsidian` · Pure AMOLED black & silver mono |

### 2. Six Animated Glassmorphism Bottom Navigation Bar Styles
Available in **Settings → Appearance → Navigation bar** with a **live tappable preview** right inside Settings. Every style automatically adapts to your active palette color and applies to both **Home** and **File Manager** bottom bars:

1. **Liquid Glass** — Soft frosted droplet that stretches & morphs smoothly across tabs.
2. **Neon Lens** — Glowing translucent neon halo lens with a bright accent border.
3. **Bounce** — Playful elastic bubble that pops above the bar with a glowing anchor dot.
4. **Neon Wave** — The top neon border of the pill bends upward into a smooth wave crest over the active tab.
5. **Spotlight** — A glowing top emitter casts a focused light beam down onto the active tab.
6. **Floating** — An elevated glowing circular button lifts above the bar while the label stays anchored below.

### 3. Five Custom Folder Icon Packs
Switch folder artwork across all listings instantaneously in **Settings → Appearance → Folder icons** (with dedicated emblems for Downloads, Pictures, Music, Movies, Documents, Android, Games, and Backups):
- **Classic Amber** · **Aurora Blue** · **Aurora Slate** · **Titanium** · **Graphite**

### 4. Sixteen Custom FORT Launcher Icons
Full adaptive squircle + Android 13 themed monochrome icons in **Settings → Appearance → App icon**:
- **Signature (8):** `Shield Blue` *(default)*, `Aurora Folder`, `Obsidian Cyan`, `Citadel Gold`, `Cyber Neon`, `Crimson Folder`, `Amethyst Vault`, `Titanium Plate`
- **Editions (8):** `Emerald Vault`, `Ember Forge`, `Arctic Frost`, `Copper Bronze`, `Rose Quartz`, `Midnight Grid`, `Solar Flare`, `Stealth Mono`

### 5. Smart Documents File-Type Filter
The **Documents** category includes a top-bar **Filter** button that dynamically detects every file extension present on your device (`PDF`, `TXT`, `MD`, `DOCX`, `XLSX`, `EPUB`, `CSV`, etc.) with live file counts and filtered size totals, working seamlessly alongside Search and Sort.

---

## Core Capabilities

- **Dual-Pane & Single-Pane File Manager:** List, compact, and grid views, favorites, pinned App Storage (SAF & Root via `libsu`), batch copy/move/rename/delete, and natural sorting.
- **Universal Archive & Repack Engine:** Built-in native `7zz` (7-Zip 24.08), `innoextract`, `unarc` / `bfeext` / `precomp`, `bfecut` (in-place space-saving unpacker), `unace`, `unalz`, `unecm`, `lz4`, `lzx`, `lunzip`, `lzop`, EGG/AZO, and Android OTA `payload.bin` support — plus packing to `.7z`, `.zip`, `.tar.zst`, and `.wcp`.
- **Built-in Media & Document Suite:**
  - **Video & Audio Player:** Hardware-accelerated `libVLC` with Picture-in-Picture, subtitle/audio tracks, color & geometry controls, plus `ffmpeg` video converter.
  - **Photo Viewer:** Zoomable Coil + Telephoto viewer with EXIF details and video frame thumbnails.
  - **Document & Dev Tools:** PDF, DOCX/XLSX/PPTX, ODF, RTF, EPUB, Markdown, syntax-highlighted code viewer & text editor, Hex editor, Font inspector, SVG viewer, HTML viewer, and Script runner.
- **Cloud & Remote Storage (`rclone`):** On-demand SHA-256 verified `rclone` daemon (`127.0.0.1`) supporting Google Drive, OneDrive, Dropbox, Box, pCloud, MEGA, Proton Drive, Yandex Disk, Nextcloud, ownCloud, SMB, FTP, SFTP, and WebDAV.
- **Local Wi-Fi Sharing Server:** Built-in HTTP (web UI + QR code) and FTP file server for instant LAN transfers.
- **App Manager & APK Internals:** Backup/install split APKs (`APKS`/`XAPK`/`APKM`), clone & sign APKs, and inspect/patch AXML, ARSC, DEX/smali, and Java `.class` bytecode.
- **Hardware-Backed Credential Vault:** AES-256-GCM encryption via Android Keystore (StrongBox / TEE) for cloud, server, and signing passwords.

---

## Build & Install

Requires **JDK 17** and **Android SDK Platform 34** (NDK is not needed — prebuilt `arm64-v8a` native binaries are included).

```bash
# Build Debug APK (signed with local keystore)
./gradlew assembleDebug

# Build Release APK
./gradlew --no-daemon --build-cache assembleRelease

# Run JVM Unit Tests
./gradlew --no-daemon --build-cache testDebugUnitTest

# Install on connected USB device (keeps app data)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Credits & License

- **Upstream Foundation:** Based on [Banners File Explorer (BFE)](https://github.com/The412Banner/BFE) by The412Banner.
- **Open-Source Engines:** 7-Zip, innoextract, FreeArc/unarc, precomp, FFmpeg, libVLC, rclone, libsu, Coil, Haze, Telephoto, NanoHTTPD, Apache FtpServer, ARSCLib, smali/baksmali, commonmark-java. Full notices live in [`licenses/`](licenses/).
- **License:** Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
