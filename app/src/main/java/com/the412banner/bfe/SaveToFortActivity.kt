package com.the412banner.bfe

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.the412banner.bfe.ui.theme.BfeTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface ShareItem {
    val defaultName: String
    val sizeBytes: Long

    data class UriItem(
        val uri: Uri,
        override val defaultName: String,
        override val sizeBytes: Long,
    ) : ShareItem

    data class TextItem(
        val text: String,
        override val defaultName: String,
    ) : ShareItem {
        override val sizeBytes: Long get() = text.toByteArray(StandardCharsets.UTF_8).size.toLong()
    }
}

private enum class ConflictAction { REPLACE, RENAME, SKIP }

private data class ConflictPrompt(
    val existingFile: File,
    val suggestedName: String,
    val deferred: CompletableDeferred<Pair<ConflictAction, String>>,
)

/**
 * Appears in Android's Share Sheet ("Save to FORT") for single/multiple files and shared text/URLs.
 * Opens FORT's folder browser so the user can pick or create a destination folder, optionally rename,
 * resolve filename conflicts (Replace / Rename / Skip), and stream-copy with MediaScanner indexing.
 */
class SaveToFortActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchedIntent = intent
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { extractShareItems(launchedIntent) }
            if (items.isEmpty()) {
                Toast.makeText(this@SaveToFortActivity, "Nothing to save", Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            setContent {
                BfeTheme(edgeToEdge = true) {
                    SaveToFortScreen(
                        items = items,
                        resumeTick = resumeTick,
                        onRequestStoragePermission = { openStoragePermissionSettings() },
                        onFinish = { finish() },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE_PERMISSION) resumeTick++
    }

    private fun openStoragePermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    },
                )
            }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        } else {
            runCatching {
                requestPermissions(
                    arrayOf(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                    ),
                    REQ_STORAGE_PERMISSION,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractShareItems(intent: Intent?): List<ShareItem> {
        if (intent == null) return emptyList()
        val uris = LinkedHashSet<Uri>()

        val single = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
        if (single != null) uris += single

        val multiple = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }
        multiple?.let { uris.addAll(it) }

        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris += it }
            }
        }

        val safeUris = uris.filterNot { it.scheme == "file" && isBlockedFilePath(applicationContext, it.path.orEmpty()) }
        if (safeUris.isNotEmpty()) {
            return safeUris.mapIndexed { idx, uri ->
                val meta = queryUriMeta(uri)
                val fallbackExt = runCatching { contentResolver.getType(uri) }.getOrNull()
                    ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                val rawName = meta.first?.takeIf { it.isNotBlank() }
                    ?: "shared_${System.currentTimeMillis()}_${idx + 1}${if (!fallbackExt.isNullOrBlank()) ".$fallbackExt" else ""}"
                ShareItem.UriItem(
                    uri = uri,
                    defaultName = sanitizeFileName(rawName),
                    sizeBytes = meta.second,
                )
            }
        }

        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        if (text.isNotBlank()) {
            val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty().trim()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val base = if (subject.isNotBlank()) sanitizeFileName(subject).take(48) else "shared_note_$stamp"
            val fileName = if (base.endsWith(".txt", ignoreCase = true)) base else "$base.txt"
            return listOf(ShareItem.TextItem(text = text, defaultName = fileName))
        }
        return emptyList()
    }

    private fun queryUriMeta(uri: Uri): Pair<String?, Long> {
        if (uri.scheme == "file") {
            val path = uri.path
            if (path == null || isBlockedFilePath(applicationContext, path)) return null to -1L
            val f = File(path)
            return f.name to f.length()
        }
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else -1L
                    name to size
                } else {
                    null to -1L
                }
            } ?: (null to -1L)
        }.getOrDefault(null to -1L)
    }
}

@Composable
private fun SaveToFortScreen(
    items: List<ShareItem>,
    resumeTick: Int,
    onRequestStoragePermission: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryRoot = remember { Environment.getExternalStorageDirectory() }
    val storageRoots = remember { discoverStorageRoots(context, primaryRoot) }
    var currentDir by remember { mutableStateOf(primaryRoot) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var editableName by remember { mutableStateOf(items.firstOrNull()?.defaultName.orEmpty()) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableFloatStateOf(0f) }
    var saveStatus by remember { mutableStateOf("") }
    var conflict by remember { mutableStateOf<ConflictPrompt?>(null) }
    var conflictRenameInput by remember { mutableStateOf("") }

    val hasStoragePerm = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    var subDirs by remember { mutableStateOf<List<File>>(emptyList()) }
    var fileCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(currentDir, refreshNonce, hasStoragePerm) {
        val (dirs, files) = withContext(Dispatchers.IO) {
            val all = currentDir.listFiles().orEmpty()
            val d = all.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase(Locale.ROOT) }
            val fCount = all.count { it.isFile }
            d to fCount
        }
        subDirs = dirs
        fileCount = files
    }

    val isAtAnyRoot = storageRoots.any { it.second.absolutePath == currentDir.absolutePath }
    BackHandler(enabled = !saving && !isAtAnyRoot) {
        currentDir.parentFile?.let { parent ->
            if (parent.canRead()) currentDir = parent
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    if (!isAtAnyRoot) {
                        currentDir.parentFile?.takeIf { it.canRead() }?.let { currentDir = it }
                    } else if (!saving) {
                        onFinish()
                    }
                }) {
                    Icon(
                        if (isAtAnyRoot) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Save to FORT",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        displayPath(currentDir, primaryRoot),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!hasStoragePerm) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Storage access needed to browse & save files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = onRequestStoragePermission) {
                        Text("Allow")
                    }
                }
            }

            // Quick shortcuts row (Internal, Download, Documents, Pictures, SD Card...)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val quickTargets = remember(storageRoots) {
                    buildList {
                        storageRoots.forEach { add(it) }
                        listOf("Download", "Documents", "Pictures", "Movies").forEach { sub ->
                            val dir = File(primaryRoot, sub)
                            if (dir.exists() && dir.isDirectory) add(sub to dir)
                        }
                    }.distinctBy { it.second.absolutePath }
                }
                quickTargets.forEach { (label, dir) ->
                    FilterChip(
                        selected = currentDir.absolutePath == dir.absolutePath,
                        onClick = { if (!saving) currentDir = dir },
                        label = { Text(label) },
                    )
                }
            }

            // File name editor (single file / text) or multi-file summary
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                if (items.size == 1) {
                    OutlinedTextField(
                        value = editableName,
                        onValueChange = { editableName = it },
                        enabled = !saving,
                        singleLine = true,
                        label = {
                            val sizeLabel = items[0].sizeBytes.takeIf { it > 0 }?.let { " (${formatBytes(it)})" }.orEmpty()
                            Text("File name$sizeLabel")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${items.size} files ready: ${items.take(3).joinToString(", ") { it.defaultName }}${if (items.size > 3) "…" else ""}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider()

            // Folder list
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (!isAtAnyRoot) {
                    item(key = "..") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !saving) {
                                    currentDir.parentFile?.takeIf { it.canRead() }?.let { currentDir = it }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(".. (Up one folder)", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (subDirs.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (fileCount > 0) "No subfolders ($fileCount files in this folder)" else "Empty folder",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(subDirs, key = { it.absolutePath }) { dir ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !saving) { currentDir = dir }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                dir.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Progress bar while saving
            if (saving) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(saveStatus, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    if (saveProgress > 0f) {
                        LinearProgressIndicator(progress = { saveProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            HorizontalDivider()

            // Bottom action buttons: + New folder & Save here
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        newFolderName = ""
                        showNewFolderDialog = true
                    },
                    enabled = !saving && hasStoragePerm,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New folder")
                }
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        saveProgress = 0f
                        scope.launch {
                            val savedPaths = mutableListOf<String>()
                            var skipped = 0
                            var failed = 0
                            try {
                                items.forEachIndexed { idx, item ->
                                    val desiredRaw = if (items.size == 1) editableName.trim().ifBlank { item.defaultName } else item.defaultName
                                    var targetName = sanitizeFileName(desiredRaw)
                                    var dest = File(currentDir, targetName)
                                    if (dest.exists()) {
                                        val suggested = suggestUniqueName(currentDir, targetName)
                                        val deferred = CompletableDeferred<Pair<ConflictAction, String>>()
                                        conflictRenameInput = suggested
                                        conflict = ConflictPrompt(dest, suggested, deferred)
                                        val (action, chosenName) = deferred.await()
                                        conflict = null
                                        when (action) {
                                            ConflictAction.SKIP -> {
                                                skipped++
                                                return@forEachIndexed
                                            }
                                            ConflictAction.RENAME -> {
                                                targetName = sanitizeFileName(chosenName.ifBlank { suggested })
                                                dest = File(currentDir, targetName)
                                                if (dest.exists()) dest = File(currentDir, suggestUniqueName(currentDir, targetName))
                                            }
                                            ConflictAction.REPLACE -> {
                                                if (dest.isDirectory) {
                                                    targetName = suggestUniqueName(currentDir, targetName)
                                                    dest = File(currentDir, targetName)
                                                }
                                            }
                                        }
                                    }

                                    saveStatus = "Saving ${idx + 1}/${items.size}: ${dest.name}"
                                    val ok = withContext(Dispatchers.IO) {
                                        writeShareItem(context, item, dest) { copied, total ->
                                            val fileFrac = if (total > 0L) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                            saveProgress = ((idx + fileFrac) / items.size.toFloat()).coerceIn(0f, 1f)
                                        }
                                    }
                                    if (ok) savedPaths += dest.absolutePath else failed++
                                }
                            } finally {
                                conflict = null
                                saving = false
                            }

                            if (savedPaths.isNotEmpty()) {
                                MediaScannerConnection.scanFile(context, savedPaths.toTypedArray(), null, null)
                            }
                            val msg = when {
                                savedPaths.size == 1 && failed == 0 -> "Saved to ${currentDir.name}/${File(savedPaths[0]).name}"
                                savedPaths.isNotEmpty() && failed == 0 -> "Saved ${savedPaths.size} files to ${currentDir.name}"
                                savedPaths.isNotEmpty() -> "Saved ${savedPaths.size}, failed $failed"
                                skipped > 0 && failed == 0 -> "Cancelled"
                                else -> "Failed to save file"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            if (savedPaths.isNotEmpty() || skipped == items.size) onFinish()
                        }
                    },
                    enabled = !saving && hasStoragePerm,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save here")
                }
            }
        }
    }

    // + New folder dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    singleLine = true,
                    label = { Text("Folder name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = sanitizeFileName(newFolderName.trim())
                    if (clean.isNotEmpty()) {
                        val created = File(currentDir, clean)
                        if (created.exists() || created.mkdirs()) {
                            currentDir = created
                            refreshNonce++
                            showNewFolderDialog = false
                        } else {
                            Toast.makeText(context, "Could not create folder", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            },
        )
    }

    // Conflict resolution dialog: Replace / Rename / Skip
    conflict?.let { prompt ->
        AlertDialog(
            onDismissRequest = { prompt.deferred.complete(ConflictAction.SKIP to "") },
            title = { Text("File already exists") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("\"${prompt.existingFile.name}\" already exists in ${prompt.existingFile.parentFile?.name.orEmpty()}.")
                    OutlinedTextField(
                        value = conflictRenameInput,
                        onValueChange = { conflictRenameInput = it },
                        singleLine = true,
                        label = { Text("New name (for Rename)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { prompt.deferred.complete(ConflictAction.REPLACE to prompt.existingFile.name) }) {
                        Text("Replace")
                    }
                    Button(onClick = { prompt.deferred.complete(ConflictAction.RENAME to conflictRenameInput.trim().ifBlank { prompt.suggestedName }) }) {
                        Text("Rename")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt.deferred.complete(ConflictAction.SKIP to "") }) {
                    Text("Cancel")
                }
            },
        )
    }
}

private fun writeShareItem(
    context: Context,
    item: ShareItem,
    dest: File,
    onProgress: (Long, Long) -> Unit,
): Boolean = runCatching {
    if (item is ShareItem.UriItem && item.uri.scheme == "file" &&
        isBlockedFilePath(context, item.uri.path.orEmpty())
    ) {
        error("Refusing private file path")
    }
    if (dest.isDirectory) error("Destination is a directory")
    dest.parentFile?.mkdirs()
    val tmp = File(dest.parentFile, ".fort_tmp_${System.nanoTime()}")
    try {
        when (item) {
            is ShareItem.TextItem -> {
                val bytes = item.text.toByteArray(StandardCharsets.UTF_8)
                FileOutputStream(tmp).use { it.write(bytes) }
                onProgress(bytes.size.toLong(), bytes.size.toLong())
            }
            is ShareItem.UriItem -> {
                val input = if (item.uri.scheme == "file") {
                    item.uri.path?.let { File(it).inputStream() }
                } else {
                    context.contentResolver.openInputStream(item.uri)
                } ?: return false
                input.use { ins ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            copied += n
                            onProgress(copied, item.sizeBytes)
                        }
                        out.flush()
                    }
                }
            }
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        true
    } catch (t: Throwable) {
        tmp.delete()
        throw t
    }
}.getOrDefault(false)

private const val REQ_STORAGE_PERMISSION = 4101

private fun isBlockedFilePath(context: Context, path: String): Boolean {
    val canonical = runCatching { File(path).canonicalPath }.getOrNull() ?: return true
    val dataDir = runCatching { File(context.applicationInfo.dataDir).canonicalPath }.getOrNull()
        ?: context.applicationInfo.dataDir
    return canonical == "/proc" || canonical.startsWith("/proc/") ||
        canonical == dataDir || canonical.startsWith("$dataDir/")
}

private fun sanitizeFileName(raw: String): String =
    raw.trim()
        .replace(Regex("[/\\\\:*?\"<>|\\u0000-\\u001F]"), "_")
        .trim('.')
        .ifBlank { "shared_${System.currentTimeMillis()}" }

private fun suggestUniqueName(dir: File, name: String): String {
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    var n = 1
    while (n < 10_000) {
        val candidate = "$stem ($n)$ext"
        if (!File(dir, candidate).exists()) return candidate
        n++
    }
    return "${stem}_${System.currentTimeMillis()}$ext"
}

private fun discoverStorageRoots(context: android.content.Context, primary: File): List<Pair<String, File>> {
    val out = mutableListOf("Internal" to primary)
    runCatching {
        context.getExternalFilesDirs(null).orEmpty().forEachIndexed { idx, f ->
            if (idx > 0 && f != null) {
                val path = f.absolutePath
                val androidIdx = path.indexOf("/Android/")
                if (androidIdx > 0) {
                    val root = File(path.substring(0, androidIdx))
                    if (root.exists() && root.canRead() && out.none { it.second.absolutePath == root.absolutePath }) {
                        out += "SD / USB" to root
                    }
                }
            }
        }
    }
    return out
}

private fun displayPath(dir: File, primary: File): String {
    val p = dir.absolutePath
    val root = primary.absolutePath
    return when {
        p == root -> "Internal storage"
        p.startsWith("$root/") -> "Internal/${p.removePrefix("$root/")}"
        else -> p
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
