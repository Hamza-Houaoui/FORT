# AGENTS.md — Banners File Explorer (BFE / FORT)

> **Purpose:** Complete, token-efficient technical reference for AI assistants working in this repository. Read this file first before scanning the codebase.

---

## 1. Identity, Git Workflow & Tech Stack

- **App Name:** Banners File Explorer (`BFE`) — `@string/app_name` in `app/src/main/res/values/strings.xml`
- **Package / `applicationId` / `namespace`:** `com.the412banner.bfe` (`app/build.gradle`)
- **Current Version:** `1.6.1` (`versionCode 24`)
- **License:** GPL-3.0 (`LICENSE`, `licenses/LICENSE_BFE_GPL-3.0.txt`)
- **Git Remotes & Safety:**
  - `origin`: `https://github.com/Hamza-Houaoui/FORT.git` (Private fork/repo for our modifications)
  - `upstream`: `https://github.com/The412Banner/BFE.git` (Original repo)
  - Baseline tag: `v1.6.1-original` (untouched original commit — always safe to diff/revert against)
  - Workflow: Commit each discrete change cleanly on `origin/main` (or a feature branch) and push so every step is reversible locally and on GitHub.

### Toolchain & SDKs
| Setting | Value | Source |
|---|---|---|
| `minSdk` / `targetSdk` / `compileSdk` | `26` / `28` / `34` | `app/build.gradle` |
| `buildToolsVersion` | `35.0.0` | `app/build.gradle` |
| Gradle / AGP | `8.10.2` / `8.8.0` | `gradle-wrapper.properties`, `app/build.gradle` |
| Kotlin / Compose Plugin | `2.0.21` (JVM 17) | `app/build.gradle` |
| Compose BOM | `2024.02.00` (Compose 1.6.1) | `app/build.gradle` |
| ABI Filter | `arm64-v8a` only | `app/build.gradle` |
| NDK | `29.0.14206865` declared, **not** needed for Gradle builds (`.so` files are prebuilt/stripped) | `app/build.gradle` |
| Minification | `minifyEnabled false` (both debug & release) | `app/build.gradle` |

### Build, Test & Deploy Commands
```bash
# Build Debug APK (signed with release keystore so it installs over release builds)
./gradlew assembleDebug

# Build Release APK (output: app/build/outputs/apk/release/app-release.apk)
./gradlew --no-daemon --build-cache assembleRelease

# Run JVM Unit Tests (14 test suites in app/src/test/java/)
./gradlew --no-daemon --build-cache testDebugUnitTest

# Install on connected USB phone via ADB (keeps app data)
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Verify rotated release signature (CI)
scripts/check-signing.sh app/build/outputs/apk/release/app-release.apk
```

### Signing Configuration (`keystore/`)
- Both `debug` and `release` use `signingConfigs.release` (`v1 + v2 + v3` signing).
- Default local keystore: `keystore/bfe-test.jks` (`alias`/`storePassword`/`keyPassword`: `bfetest`), overridable via `BFE_KEYSTORE`, `BFE_KEYSTORE_PASSWORD`, `BFE_KEY_ALIAS`, `BFE_KEY_PASSWORD`.
- CI key rotation uses `keystore/bfe-lineage.bin` + `scripts/rotate-sign.sh` (v3 on release key, v1/v2 on `bfetest` for Android 8.x).

---

## 2. Top-Level Directory Layout

- `app/` — Single Android application module (`:app` in `settings.gradle`).
- `native/` — Custom native tools & patches compiled via GitHub Actions into `app/src/main/jniLibs/arm64-v8a/`:
  - `native/bfecut/` — Rust CLI (`libbfecut.so`): space-saving archive unpacker (extracts from end & shrinks archive in-place).
  - `native/bfeext/` — C dispatcher (`libbfeext.so`) for FreeArc external compressor layers (invoked by `unarc`).
  - `native/patches/` — Patches for `ecm-tools`, `unace`, `unalz`, `unarc`.
  - `native/precomp/build.sh` & `native/unarc/build.sh` — Build scripts for precomp & unarc.
- `rclone/main.go` — Trimmed Go entrypoint importing only BFE's supported rclone commands/backends (built by `.github/workflows/build-rclone.yml`, downloaded on-demand at runtime).
- `scripts/` — Code/asset generators & signing scripts:
  - `scripts/appicons/` — `icons.json` + `build.py` / `check.py` (generates 21 launcher `<activity-alias>` entries, `AppIconCatalog.kt`, and adaptive icon XMLs).
  - `scripts/icons/` — `generate.py` / `bfe_icons.py` (generates `res/drawable/ic_bfe_*.xml` file/folder icons).
  - `scripts/docfixtures/` — Generates office/doc test fixtures in `app/src/test/resources/docs/`.
  - `scripts/{check-signing.sh,rotate-sign.sh,sigblock.py}` — APK signing verification/rotation.
- `licenses/` — GPL-3.0 + third-party notices; mounted directly as `assets.srcDir '../licenses'` in `app/build.gradle` for Settings → Open-source licenses.
- `fastlane/` — Store/F-Droid metadata (`fastlane/metadata/android/`).
- `.github/workflows/` — `build.yml`, `release.yml`, plus 5 native/tool build workflows (`build-bfecut.yml`, `build-extract-tools.yml`, `build-ffmpeg.yml`, `build-rclone.yml`, `build-repack-tools.yml`).

---

## 3. Architecture & Entry Points (`AndroidManifest.xml`)

- **Application Class:** `com.the412banner.bfe.BfeApp` (`BfeApp.kt`)
  - Initializes Coil `ImageLoaderFactory` (`VideoFrameDecoder` + `RemoteThumbs`), `AppIcons.install()`, `CredentialMigration.start()`, `ScreenRotation.install()`, `RemoteThumbs.install()`.
  - `android:extractNativeLibs="true"`, `android:allowBackup="false"`, `android:networkSecurityConfig="@xml/network_security_config"` (cleartext allowed **only** for `127.0.0.1`/`localhost` for rclone `rcd`).
- **Key Permissions:** `MANAGE_EXTERNAL_STORAGE`, `READ/WRITE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_DELETE_PACKAGES`, `PACKAGE_USAGE_STATS`, `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`.
- **Activities:**
  - `MainActivity` — Exported main host (no `LAUNCHER` intent; accepts `EXTRA_OPEN_PATH`).
  - **21 Launcher `<activity-alias>` entries** (`com.the412banner.bfe.icon.M1`..`M8`, `O01`..`O12`, `Classic`; `M5` enabled by default).
  - `UnpackArchiveActivity` (exported `VIEW`/`SEND` for ~80 archive/disc/installer MIME types + `application/octet-stream`).
  - `QuickExtractActivity` + exported alias `com.the412banner.bfe.QuickExtract` ("Extract to `./<Archive name>/`", mirrors `UnpackArchiveActivity` MIME list).
  - Exported viewers: `HtmlViewerActivity`, `DocumentViewerActivity`, `PhotoViewerActivity` (`AppTheme.Viewer`), `VideoPlayerActivity` (`singleTask`, own `taskAffinity`, PiP enabled, `AppTheme.Player`).
  - Internal tool activities (`exported="false"`): `HexEditorActivity`, `ApkInternalsActivity`, `FontViewerActivity`, `SvgViewerActivity`, `ScriptRunnerActivity`.
  - `cloud.AuthReturnActivity` — Deep link `bfe-auth://done` for rclone OAuth callback.
- **Foreground Services (`foregroundServiceType="dataSync"`, `exported="false"`):**
  - `unpack.UnpackService`, `pack.PackService`, `apk.ApkJobService`, `apk.bundle.BundleInstallService` (+ `BundleInstallReceiver`), `video.ConvertService`, `server.ServerService`, `cloud.CloudTransferService`.
- **Provider:** `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`, `@xml/file_paths`).

---

## 4. Source Code Map (`app/src/main/java/com/the412banner/bfe/`)

All source files are **Kotlin**, except 4 legacy Java utilities in `core/` (`Callback.java`, `FileUtils.java`, `StreamUtils.java`, `StringUtils.java`).

| Subsystem | Package / Key Files | Responsibility |
|---|---|---|
| **Shell & Navigation** | `MainActivity.kt` (`AppRoot`), `ui/AuroraShell.kt`, `ui/screens/home/HomeNavigation.kt` | `AppRoute` (`HOME, FILES, CATEGORY, APPS, CLOUD, REMOTE, SERVER`), `AuroraRouteHost`, keeps `FileManagerScreen` composed underneath to preserve pane state/scroll. |
| **Home Dashboard** | `ui/screens/home/{HomeScreen.kt, HomeAurora.kt, HomeStats.kt, AppStorageTiles.kt, FolderPickerOverlay.kt}` | Storage cards, Library counts, Connect tiles, pinned App Storage tiles. |
| **File Browser** | `ui/screens/{FileManagerScreen.kt, FileManagerAurora.kt, FmMenus.kt, MenuStyle.kt, ArchivePane.kt, RemotePane.kt, OpenWithSheet.kt, OpenWithSheetAurora.kt, OpenAsTools.kt}` | Dual-pane & single-pane browsing (`PaneState`), Classic & Aurora Glass UI, floating bottom chrome, `SelectionPill`, file ops, menus. |
| **Storage Backends** | `core/StorageRoots.kt`, `storage/{StorageBackend.kt, AppStorage.kt, RootBackend.kt, ArchiveBackend.kt, ArchiveListing.kt, RemoteBackend.kt, StorageTransfer.kt, ChildCount.kt, LocSize.kt}` | Unified `Loc` abstraction over local FS, SAF/app storage, root (`libsu`), archives, and rclone remotes. |
| **Library Categories** | `ui/screens/categories/{CategoryScreen.kt, MediaQueries.kt}` | MediaStore queries & views for Images, Audio, Videos, Documents, Downloads, New files. |
| **Cloud & Remote (rclone)** | `cloud/{RcloneManager.kt, RcloneDaemon.kt, RcdProcess.kt, RcClient.kt, RcloneApi.kt, CloudServices.kt, CloudSetup.kt, RemoteHosts.kt, RemoteFiles.kt, RemoteEdit.kt, RemoteThumbs.kt, CloudTransfers.kt, CloudTransferService.kt, RcloneConfigFile.kt, RcloneConfigCrypt.kt, RcloneSecureConfig.kt, AuthReturnActivity.kt}`, `ui/screens/cloud/*` | On-demand rclone binary download/SHA-256 verification, `rclone rcd` daemon on `127.0.0.1`, encrypted `rclone.conf`, OAuth, SMB/FTP/SFTP/WebDAV/Cloud browsing & transfers. |
| **Wi-Fi Sharing Server** | `server/{ServerService.kt, ServerHost.kt, HttpFileServer.kt, HttpPages.kt, FtpFileServer.kt, FtpVirtualFs.kt, VirtualFs.kt, LanAddresses.kt, MimeTypes.kt, ServerSettings.kt, ShareModels.kt}`, `ui/screens/server/{ServerScreen.kt, QrCodeImage.kt}` | Local HTTP (NanoHTTPD) + FTP (Apache FtpServer) file server with QR code & web UI (`app/src/main/resources/com/the412banner/bfe/server/web/{app.css,app.js}`). |
| **Archives (Unpack/Pack)** | `unpack/{UnpackService.kt, SevenZip.kt, Innoextract.kt, Unarc.kt, FreeArcInfo.kt, RepackLayers.kt, ExtraFormats.kt, FastExtract.kt, SpaceSaver.kt, EggArchive.kt, AzoDecoder.kt, OtaPayload.kt, QuickExtract.kt}`, `pack/{PackService.kt, SevenZipPack.kt, TarZstPack.kt}`, `ui/screens/{UnpackArchiveScreen.kt, CompressDialog.kt}` | Extraction via 7zz, innoextract, unarc/bfeext/precomp, bfecut, extra decoders, OTA payloads; packing to 7z/zip/tar.zst/wcp. |
| **Media Viewer / Player / Converter** | `media/*`, `ui/media/{PhotoViewerScreen.kt, PhotoDetails.kt, VideoPlayerScreen.kt, VlcEngine.kt, VideoSurface.kt, PlayerState.kt, PlayerSheet.kt, MediaShare.kt, Glass.kt}`, `video/{Ffmpeg.kt, ConvertService.kt}`, `ui/screens/ConvertDialog.kt` | Zoomable photo viewer (Coil + Telephoto), libVLC video/audio player with PiP & color/geometry controls, ffmpeg video converter. |
| **Document & Dev Tools** | `docs/*` (`DocFormats.kt`, `Docx/Xlsx/Pptx/Odf/Rtf/Epub/MarkdownConverter.kt`), `ui/docs/*` (`DocumentViewerScreen.kt`, `PdfPane.kt`, `WebDocPane.kt`, `TextPane.kt`, `TextEditorPane.kt`, `SyntaxHighlight.kt`), `ui/{hex,font,svg,script}/*` | Office/PDF/EPUB/Markdown/Code viewer & text editor, Hex editor, Font inspector, SVG viewer, Script runner, HTML viewer. |
| **Apps & APK Internals** | `ui/screens/apps/*`, `apk/{ApkJobService.kt, ApkRewriter.kt, ApkSigning.kt, SigningKeys.kt}`, `apk/bundle/*`, `apk/internals/{ApkPatch.kt, Axml.kt, Arsc.kt, Dex.kt, JavaClasses.kt}`, `ui/internals/*` | Installed app manager, APK cloning/signing, split APK/APKS/XAPK bundle installer, AXML/ARSC/DEX/smali/Java `.class` browser & patcher. |
| **Settings, Security & Updater** | `ui/screens/{SettingsScreen.kt, AppIconSetting.kt}`, `appicon/{AppIcons.kt, AppIconCatalog.kt}`, `security/{SecretVault.kt, VaultCodec.kt, CredentialMigration.kt}`, `update/UpdateManager.kt`, `ui/update/UpdateUi.kt`, `util/*` | App settings, dynamic launcher icon switcher, hardware-backed credential vault, GitHub Releases updater, favorites, logs. |

---

## 5. UI, Theme & Styling System

- **100% Jetpack Compose + Material 3** (no XML layouts). `app/src/main/res/values/themes.xml` only provides minimal `Theme.AppCompat.DayNight.NoActionBar` host styles (`AppTheme`, `AppTheme.Viewer`, `AppTheme.Player`).
- **Dual-Look System (`ui/theme/BfeTheme.kt`):**
  - Controlled by `ThemeSettings` singleton (backed by default `SharedPreferences`, exposed as Compose `mutableStateOf`):
    - `mode`: `SYSTEM | LIGHT | DARK` (`theme_mode`)
    - `style`: `UiStyle.AURORA` (default) vs `UiStyle.CLASSIC` (`ui_look`) — read via `LocalUiStyle` / `isAurora`
    - `palette`: `BfePalette` enum — `NEUTRAL` (default), `AURORA`, `OCEAN`, `EMBER`, `FOREST`, `ROSE` (`theme_palette`)
    - `dynamicColor`: Material You on Android 12+ (`theme_dynamic_color`)
  - **Aurora Glass Look:**
    - `ui/theme/AuroraPalettes.kt`: Full Dark/Light color tables for all 6 palettes + `withDynamic(context)` + `auroraColorScheme()` + `glassTokens()`.
    - `ui/theme/AuroraTheme.kt`: `AuroraLook`, `AuroraShapes` (8/12/16/20/24 dp), `rememberAuroraLook(dark)`.
    - `ui/theme/AuroraBackdrop.kt`: Shared animated 3-blob gradient backdrop behind glass screens.
    - `ui/theme/Glass.kt`: `LocalGlass`, `LocalHazeState`, `GlassLevel` (`Panel, Raised, Floating, Overlay`), procedural `Grain` texture, `Modifier.glass(...)` powered by `dev.chrisbanes.haze:haze:0.7.0` (real `RenderEffect` blur on API 32+, denser translucent fill fallback on API 26–31).
    - `ui/theme/GlassWindow.kt`: Window blur-behind for dialogs, sheets, and menus on Android 12+.
    - `ui/theme/LookTransition.kt` & `Motion.kt`: Animated look-switch overlay (`LookTransitionOverlay`) and `BfeMotion` / `LocalReducedMotion`.
  - **Classic Look:** Navy + blue Material 3 `DarkColors`/`LightColors` in `ui/theme/BfeTheme.kt`.
- **Shared Chrome & Components:**
  - `ui/components/{AuroraControls.kt, AuroraScreens.kt, BfeDropdownMenu.kt, BrandWordmark.kt, CollapsibleRail.kt, PalettePicker.kt}`
  - Floating bottom pill toolbar & `SelectionPill` in `ui/screens/FileManagerAurora.kt`.
  - Global progress pills (`UnpackProgressPill`, `PackProgressPill`, `ApkJobPill`, `ConvertProgressPill`, `FilesTransferPill`) pinned at the bottom of `MainActivity.kt`.

---

## 6. Icons & Visual Assets (`app/src/main/res/`)

- **Launcher Icons (21 variants):** `res/mipmap-anydpi-v26/ic_appicon_*.xml` + `res/drawable/ic_appicon_*_art.xml` + `*_mono.xml` (Android 13 themed icons). Default: `M5` (`ic_appicon_m5`).
  - **Always edit via** `scripts/appicons/icons.json` and regenerate with `scripts/appicons/build.py` (never hand-edit manifest aliases).
- **Custom File & Folder Icons (25 base + extensible folder packs):**
  - Base folders (`ic_bfe_folder*.xml`): generic, open, android, backups, documents, download, games, movies, music, pictures.
  - Extra folder packs (`ic_bfe_folder_<pack>*.xml`, e.g. `aurora_blue`): defined in `EXTRA_FOLDER_PACKS` in `scripts/icons/bfe_icons.py` and generated by `scripts/icons/generate.py`.
  - Selectable packs & live state: `ui/icons/FolderIconPack.kt` (`FolderIconPack` enum + `FolderIconSettings`, persisted in `folder_icon_pack` pref) + `ui/components/FolderIconPicker.kt` in Settings → Appearance.
  - Files (`ic_bfe_file*.xml`): generic, apk, archive, audio, code, disc, document, exe, image, package, payload, presentation, spreadsheet, text, video.
- **File-Type Icon Mapping:** Centralized in `ui/icons/FileIcons.kt` (`FileIcons.forName()`, `fileIconRes()`, `fileIconPainter()`, `BfeIcon()`).
  - **Rule:** Render `ic_bfe_*` drawables with `Image` (preserves multicolor vector fills), **never** `Icon` (which tints them monochrome).
- **Live Thumbnails:** Coil + `VideoFrameDecoder` (images/videos), `core/ApkIconLoader.kt` (APKs), `core/PeIconExtractor.kt` (Windows `.exe`), `cloud/RemoteThumbs.kt` (cloud/remote files).
- **UI Icons:** `androidx.compose.material:material-icons-extended` (`Icons.Filled/Rounded/Outlined.*`), plus PiP icons (`ic_pip_*.xml`) and server notification icon (`ic_stat_server.xml`).
- **Fonts / Assets:** No custom fonts; only `../licenses` is mapped as Android assets.

---

## 7. Native Binaries & External Integrations

### Bundled Native Executables (`app/src/main/jniLibs/arm64-v8a/`)
Packaged as `lib*.so` with `useLegacyPackaging = true` and `android:extractNativeLibs="true"` so Android extracts them into `applicationInfo.nativeLibraryDir`, where Kotlin executes them via `ProcessBuilder`:
- `lib7zz.so` (7-Zip 24.08) — `unpack/SevenZip.kt`, `pack/SevenZipPack.kt`
- `libinnoextract.so` (+ `libboost_*.so`, `libiconv.so`, `liblzma.so`, `libbz2.so`, `libz.so`) — `unpack/Innoextract.kt`
- `libunarc.so`, `libunarcx.so`, `libbfeext.so`, `libprecomp044.so`..`048.so` — `unpack/Unarc.kt`
- `libbfecut.so` (Rust, `native/bfecut/`) — `unpack/SpaceSaver.kt`
- `libffmpeg.so` — `video/Ffmpeg.kt`
- `liblunzip.so`, `liblz4.so`, `liblzop.so`, `liblzx.so`, `libunace.so`, `libunalz.so`, `libunecm.so` — `unpack/ExtraFormats.kt`
- `libc++_shared.so` (NDK r28, wins via `pickFirsts` over libVLC's copy)

### AAR Native Libraries
- `org.videolan.android:libvlc-all:3.6.5` — Hardware-accelerated media playback
- `com.github.luben:zstd-jni:1.5.2-3@aar` — `.tzst` / `.wcp` compression

### On-Demand Binary (`rclone`)
- Built from `rclone/main.go` via `.github/workflows/build-rclone.yml` (not bundled in APK to save ~15 MB).
- `cloud/RcloneManager.kt` downloads `rclone-v1.75.2-android-arm64.gz` from GitHub Releases (or local `Download/`), verifies pinned `GZ_SHA256` & `BIN_SHA256`, and unpacks to `filesDir/bin/rclone`.
- `RcdProcess.kt` / `RcloneDaemon.kt` launches `rclone rcd` on `127.0.0.1` with a random port and random auth password.

---

## 8. Dependencies & Data Persistence

### Key Libraries (`app/build.gradle`)
- **UI:** Compose BOM `2024.02.00` (M3, `material-icons-extended`), `navigation-compose:2.7.6`, `lifecycle-*-compose:2.7.0`, `activity-compose:1.8.2`, `dev.chrisbanes.haze:haze:0.7.0`
- **Media:** `coil-{compose,video,gif}:2.6.0`, `telephoto:zoomable-image-coil:0.8.0`, `exifinterface:1.3.7`, `libvlc-all:3.6.5`
- **Docs/Web:** `androidx.webkit:webkit:1.10.0`, `commonmark:0.21.0` (+ gfm-tables, strikethrough, task-list, autolink)
- **Root/Archives:** `topjohnwu.libsu:{core,io,nio}:6.0.0`, `commons-compress:1.20`, `zstd-jni:1.5.2-3@aar`, `xz:1.9`
- **APK/DEX/Class:** `reandroid:ARSCLib:1.4.0`, `apksig:8.8.0`, `bcpkix-jdk18on:1.78.1`, `smali-{dexlib2,baksmali,smali}:3.0.10`, `ow2.asm:{asm,asm-util}:9.9.1`
- **Server/QR:** `nanohttpd:2.3.1`, `ftpserver-core:1.2.1`, `qrcodegen:1.8.0`

### Persistence (No Room / SQLite)
- **Default `SharedPreferences`:** Theme (`ThemeSettings`), Home prefs (`HomePrefs`), File Manager view/sort/options, pinned App Storage tiles (`AppStorage`), remote host metadata, updater state, rotation, log toggles.
- **Encrypted Vault (`bfe_vault` in `security/SecretVault.kt`):** Hardware-backed AES-256-GCM (Android Keystore StrongBox/TEE, alias `bfe.vault.v1`, AAD-bound via `VaultCodec`) for rclone config password, Wi-Fi server password, and signing key passwords.
- **Dedicated `SharedPreferences`:** `file_manager_prefs` (`FavoritesStore`), `apk/SigningKeys.kt`, `appicon/AppIcons.kt`, `media/MediaPrefs.kt` (playback resume), `server/ServerSettings.kt`, `ui/docs/DocChrome.kt`, `util/DefaultApps.kt`.
- **App-Private Files (`filesDir`):** `bin/rclone` (+ `.sha256`), encrypted `rclone.conf`, Coil disk cache, error/unpack logs.

---

## 9. Critical Gotchas & Invariants

1. **Do NOT bump `targetSdkVersion 28`:** Android 10+ (API 29+) W^X enforcement blocks executing `filesDir/bin/rclone` from app-private storage. `targetSdk 28` is intentional and required for rclone.
2. **Pinned library versions:** `telephoto:0.8.0`, `haze:0.7.0`, and `commonmark:0.21.0` are pinned for Compose 1.6.1 (`BOM 2024.02.00`) and `minSdk 26` / Java 8 bytecode compatibility.
3. **Signing key continuity:** Do not replace `keystore/bfe-test.jks` or break `keystore/bfe-lineage.bin`, or upgrades/in-app updates will fail signature checks.
4. **Native packaging flags:** Keep `useLegacyPackaging = true`, `extractNativeLibs="true"`, `keepDebugSymbols += ['**/*.so']`, and `pickFirsts += ['**/libc++_shared.so']`.
5. **Launcher aliases:** Never rename existing `com.the412banner.bfe.icon.*` `<activity-alias>` entries; use `scripts/appicons/build.py`.
6. **`QuickExtract` MIME parity:** Any MIME filter change in `UnpackArchiveActivity` must be mirrored in the `QuickExtract` alias in `AndroidManifest.xml`.
7. **Dual-Look UI parity:** Both Aurora Glass (`isAurora == true`, default) and Classic (`isAurora == false`) are active. Check both `*Aurora.kt` and base `*Screen.kt` files when modifying Home, File Manager, or Open-With UI.
8. **`gradle/libs.versions.toml`:** Barely used (only `agp` plugin alias in root `build.gradle`); dependencies are declared directly in `app/build.gradle`.

---

## 10. Quick "Where to Edit" Cheat Sheet

| Task | Files to Edit |
|---|---|
| Edit Aurora palettes, glass blur, or shapes | `ui/theme/AuroraPalettes.kt`, `ui/theme/Glass.kt`, `ui/theme/AuroraTheme.kt` |
| Edit Classic colors or theme preferences | `ui/theme/BfeTheme.kt` |
| Change file/folder icon mapping or add folder pack | `ui/icons/{FileIcons.kt, FolderIconPack.kt}`, `scripts/icons/{bfe_icons.py, generate.py}`, `ui/components/FolderIconPicker.kt` |
| Add/edit launcher app icons | `scripts/appicons/icons.json` → run `scripts/appicons/build.py` |
| Modify Home dashboard cards/layout/stats | `ui/screens/home/{HomeAurora.kt, HomeScreen.kt, HomeStats.kt, AppStorageTiles.kt}` |
| Modify File Manager panes, toolbars, or actions | `ui/screens/{FileManagerAurora.kt, FileManagerScreen.kt, FmMenus.kt}` |
| Add archive extraction format | `unpack/{ExtraFormats.kt, SevenZip.kt}` + `AndroidManifest.xml` (`UnpackArchiveActivity` & `QuickExtract`) + `ui/icons/FileIcons.kt` |
| Add cloud/remote rclone backend | `rclone/main.go` + `cloud/{RcloneManager.kt, CloudServices.kt, RemoteHosts.kt}` |
| Edit Document/Code viewer or editor | `docs/DocFormats.kt`, `docs/*Converter.kt`, `ui/docs/DocumentViewerScreen.kt` |
| Edit Photo viewer or Video/Audio player | `ui/media/{PhotoViewerScreen.kt, VideoPlayerScreen.kt, VlcEngine.kt}`, `media/*` |
| Edit Wi-Fi HTTP/FTP sharing server | `server/{HttpFileServer.kt, FtpFileServer.kt, ServerService.kt}`, `app/src/main/resources/.../server/web/` |
| Add/change Settings options | `ui/screens/SettingsScreen.kt` |
| Change in-app updater | `update/UpdateManager.kt`, `ui/update/UpdateUi.kt`, `.github/workflows/release.yml` |
