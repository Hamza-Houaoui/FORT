# FORT LocalSend Bridge — Ecosystem Integration Guide

> **Give this file to any AI assistant when building another app in your Windows Phone Android ecosystem.**
> Your other apps do **NOT** need to implement LocalSend, UDP multicast, or HTTP servers. They simply hand files, images, videos, or text/URLs to **FORT (`com.the412banner.bfe`)**, which acts as the single LocalSend v2.1 hub on the device.

---

## 1. Contract (Intent API)

| Field | Value |
|---|---|
| **Target Package** | `com.the412banner.bfe` |
| **Target Activity** | `com.the412banner.bfe.localsend.LocalSendShareActivity` |
| **Custom Action** | `com.the412banner.bfe.action.LOCALSEND_SHARE` |
| **Standard Actions** | `android.intent.action.SEND`, `android.intent.action.SEND_MULTIPLE` |
| **Extras Supported** | `Intent.EXTRA_TEXT` (String), `Intent.EXTRA_STREAM` (`Uri` or `ArrayList<Uri>`), `com.the412banner.bfe.extra.FILE_PATHS` (`ArrayList<String>`) |

### Android 11+ `<queries>` declaration (Required in calling app's `AndroidManifest.xml`)
```xml
<queries>
    <package android:name="com.the412banner.bfe" />
</queries>
```

---

## 2. Drop-In Kotlin Helper (Copy into any new app)

```kotlin
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.File

object FortLocalSend {
    private const val FORT_PKG = "com.the412banner.bfe"
    private const val SHARE_ACTIVITY = "com.the412banner.bfe.localsend.LocalSendShareActivity"
    private const val ACTION_LOCALSEND = "com.the412banner.bfe.action.LOCALSEND_SHARE"
    private const val EXTRA_FILE_PATHS = "com.the412banner.bfe.extra.FILE_PATHS"

    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(FORT_PKG, 0)
        true
    }.getOrDefault(false)

    /** Send plain text or a URL through FORT's LocalSend hub. */
    fun sendText(context: Context, text: String) {
        val intent = Intent(ACTION_LOCALSEND).apply {
            component = ComponentName(FORT_PKG, SHARE_ACTIVITY)
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launch(context, intent)
    }

    /** Send a single content:// URI (e.g. from FileProvider or MediaStore). */
    fun sendUri(context: Context, uri: Uri, mimeType: String = "*/*") {
        val intent = Intent(ACTION_LOCALSEND).apply {
            component = ComponentName(FORT_PKG, SHARE_ACTIVITY)
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launch(context, intent)
    }

    /** Send multiple content:// URIs at once. */
    fun sendUris(context: Context, uris: List<Uri>, mimeType: String = "*/*") {
        val intent = Intent(ACTION_LOCALSEND).apply {
            component = ComponentName(FORT_PKG, SHARE_ACTIVITY)
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launch(context, intent)
    }

    /** Send raw File paths directly (when both apps have shared storage access). */
    fun sendFiles(context: Context, files: List<File>) {
        val intent = Intent(ACTION_LOCALSEND).apply {
            component = ComponentName(FORT_PKG, SHARE_ACTIVITY)
            putStringArrayListExtra(EXTRA_FILE_PATHS, ArrayList(files.map { it.absolutePath }))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launch(context, intent)
    }

    private fun launch(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Install FORT to send via LocalSend", Toast.LENGTH_SHORT).show()
        }
    }
}
```

---

## 3. Ready-to-Use Prompt for Future AI Sessions

> "In this Android app, whenever the user taps **Share / Send via LocalSend**, do NOT implement LocalSend networking in this app. Instead, follow `LOCALSEND_BRIDGE.md`: add `<package android:name=\"com.the412banner.bfe\" />` to `<queries>` in `AndroidManifest.xml`, include `FortLocalSend`, and call `FortLocalSend.sendUri(...)` / `FortLocalSend.sendText(...)` so FORT handles device discovery and transfer."
