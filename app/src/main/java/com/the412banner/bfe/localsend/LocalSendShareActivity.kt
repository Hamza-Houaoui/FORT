package com.the412banner.bfe.localsend

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import com.the412banner.bfe.MainActivity
import java.io.File
import java.io.FileOutputStream

/**
 * Public Cross-App LocalSend Hub entrypoint for FORT's Windows Phone ecosystem.
 *
 * Any app (including FORT's own Share menu, Android's system Share sheet, or any custom app the user builds)
 * can send files, images, videos, or text/URLs via:
 *  - `com.the412banner.bfe.action.LOCALSEND_SHARE`
 *  - `Intent.ACTION_SEND` / `Intent.ACTION_SEND_MULTIPLE`
 *
 * Resolves `content://` or `file://` URIs into FORT's LocalSend outbox and opens the `localsend` tab immediately.
 */
class LocalSendShareActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        val open = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_TAB, "localsend")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(open)
        finish()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        val outFiles = mutableListOf<File>()
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)

        val singleUri = getParcelableExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)
        if (singleUri != null) {
            resolveUriToFile(singleUri)?.let { outFiles += it }
        }
        val multiUris = getParcelableArrayListExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)
        multiUris?.forEach { uri ->
            resolveUriToFile(uri)?.let { outFiles += it }
        }
        // Also support explicit raw file paths passed by trusted ecosystem apps.
        intent.getStringArrayListExtra(EXTRA_FILE_PATHS)?.forEach { p ->
            val f = File(p)
            if (f.exists() && f.isFile) outFiles += f
        }

        if (outFiles.isNotEmpty() || !text.isNullOrBlank()) {
            LocalSendManager.setOutbox(files = outFiles, text = if (outFiles.isEmpty()) text else null)
            LocalSendManager.scanNow(applicationContext)
        }
    }

    private fun resolveUriToFile(uri: Uri): File? {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        }
        val name = queryDisplayName(uri) ?: "shared_${System.currentTimeMillis()}"
        val safeName = name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        val cacheDir = File(cacheDir, "localsend_outbox").apply { mkdirs() }
        val dest = File(cacheDir, safeName)
        return runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            }
            dest.takeIf { it.exists() && it.length() > 0L }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableExtraCompat(intent: Intent, name: String): T? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(name, T::class.java)
        else intent.getParcelableExtra(name) as? T

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableArrayListExtraCompat(intent: Intent, name: String): ArrayList<T>? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(name, T::class.java)
        else intent.getParcelableArrayListExtra(name)

    companion object {
        const val ACTION_LOCALSEND_SHARE = "com.the412banner.bfe.action.LOCALSEND_SHARE"
        const val EXTRA_FILE_PATHS = "com.the412banner.bfe.extra.FILE_PATHS"
    }
}
