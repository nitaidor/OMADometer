package com.omadometer.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.omadometer.app.BuildConfig
import com.omadometer.app.R
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.util.ImageStorageHelper
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupManifest(
    val formatVersion: Int = 1,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val dbVersion: Int = BackupManager.CURRENT_DB_VERSION,
    val createdAtEpochMs: Long
)

sealed interface BackupResult {
    data class Success(val fileName: String) : BackupResult
    data class Error(val message: String) : BackupResult
}

sealed interface RestoreResult {
    data object Success : RestoreResult
    data class Error(val message: String) : RestoreResult
}

sealed interface StageRestoreResult {
    data class Ready(val stagingDirPath: String) : StageRestoreResult
    data class Error(val message: String) : StageRestoreResult
}

class BackupManager(
    private val context: Context,
    private val database: OmadDatabase,
    private val settingsRepository: SettingsRepository
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun runAutoBackup(): BackupResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val config = settingsRepository.getCurrentSettings().backupConfig
            val uriStr = config.folderUri
            if (uriStr.isNullOrBlank()) {
                val msg = ctx.getString(R.string.backup_error_no_folder)
                settingsRepository.recordBackupError(msg)
                return@withContext BackupResult.Error(msg)
            }
            val treeUri = runCatching { Uri.parse(uriStr) }.getOrNull()
            val treeDir = treeUri?.let { runCatching { DocumentFile.fromTreeUri(appContext, it) }.getOrNull() }
            if (treeDir == null || !treeDir.exists() || !treeDir.canWrite()) {
                val msg = ctx.getString(R.string.backup_error_folder_access)
                settingsRepository.recordBackupError(msg)
                return@withContext BackupResult.Error(msg)
            }
            val targetDir = resolveBackupDirectory(treeDir, createIfMissing = true)
            if (targetDir == null || !targetDir.exists() || !targetDir.canWrite()) {
                val msg = ctx.getString(R.string.backup_error_folder_access)
                settingsRepository.recordBackupError(msg)
                return@withContext BackupResult.Error(msg)
            }

            val nowMs = System.currentTimeMillis()
            val fileName = autoBackupFileName(Instant.ofEpochMilli(nowMs))
            val doc = targetDir.createFile(BACKUP_MIME_TYPE, fileName)
            if (doc == null) {
                val msg = ctx.getString(R.string.backup_error_create_file)
                settingsRepository.recordBackupError(msg)
                return@withContext BackupResult.Error(msg)
            }

            val writeOk = runCatching {
                appContext.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    writeBackupZip(out, nowMs)
                } ?: error("Failed to open output stream")
            }
            if (writeOk.isFailure) {
                runCatching { doc.delete() }
                val msg = writeOk.exceptionOrNull()?.localizedMessage
                    ?: ctx.getString(R.string.backup_error_write_failed)
                settingsRepository.recordBackupError(msg)
                return@withContext BackupResult.Error(msg)
            }

            rotateAutoBackups(targetDir, MAX_AUTO_BACKUPS)
            settingsRepository.recordAutoBackupSuccess(nowMs)
            BackupResult.Success(doc.name ?: fileName)
        }
    }

    suspend fun runManualBackupToDocumentUri(targetUri: Uri): BackupResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val nowMs = System.currentTimeMillis()
            val fallbackName = manualBackupFileName(Instant.ofEpochMilli(nowMs))
            val res = runCatching {
                appContext.contentResolver.openOutputStream(targetUri)?.use { out ->
                    writeBackupZip(out, nowMs)
                } ?: error("Failed to open output stream")
            }
            if (res.isFailure) {
                return@withContext BackupResult.Error(
                    res.exceptionOrNull()?.localizedMessage ?: ctx.getString(R.string.backup_error_write_failed)
                )
            }
            settingsRepository.recordManualBackupSuccess(nowMs)
            val savedName = resolveDisplayName(appContext, targetUri) ?: fallbackName
            BackupResult.Success(savedName)
        }
    }

    suspend fun stageAndValidateBackup(sourceUri: Uri): StageRestoreResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val displayName = resolveDisplayName(appContext, sourceUri)
            if (displayName != null && !isValidBackupFileName(displayName)) {
                return@withContext StageRestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
            }
            val stagingDir = File(appContext.filesDir, "pending_restore_${System.currentTimeMillis()}")
            var keepStagingDir = false
            try {
                stagingDir.mkdirs()
                val photosStaging = File(stagingDir, THUMBS_DIR_NAME).apply { mkdirs() }
                var manifestFile: File? = null
                var dbFile: File? = null
                var settingsFile: File? = null

                val openResult = runCatching {
                    appContext.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                        ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                            var entry: ZipEntry? = zis.nextEntry
                            while (entry != null) {
                                val name = entry.name
                                if (!entry.isDirectory && !name.contains("..")) {
                                    val thumbFileName = extractThumbnailZipFileName(name)
                                    when {
                                        name == MANIFEST_ENTRY -> {
                                            val f = File(stagingDir, MANIFEST_ENTRY)
                                            FileOutputStream(f).use { zis.copyTo(it) }
                                            manifestFile = f
                                        }
                                        name == DB_ENTRY -> {
                                            val f = File(stagingDir, DB_ENTRY)
                                            FileOutputStream(f).use { zis.copyTo(it) }
                                            dbFile = f
                                        }
                                        name == SETTINGS_ENTRY -> {
                                            val f = File(stagingDir, SETTINGS_ENTRY)
                                            FileOutputStream(f).use { zis.copyTo(it) }
                                            settingsFile = f
                                        }
                                        thumbFileName != null -> {
                                            val outFile = File(photosStaging, thumbFileName)
                                            FileOutputStream(outFile).use { zis.copyTo(it) }
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    } ?: error("Cannot open backup file")
                }

                val manifestLocal = manifestFile
                val dbLocal = dbFile
                val settingsLocal = settingsFile
                if (openResult.isFailure || manifestLocal == null || dbLocal == null || settingsLocal == null) {
                    return@withContext StageRestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
                }

                val manifest = runCatching {
                    json.decodeFromString<BackupManifest>(manifestLocal.readText())
                }.getOrNull() ?: return@withContext StageRestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))

                if (manifest.dbVersion > CURRENT_DB_VERSION) {
                    return@withContext StageRestoreResult.Error(
                        ctx.getString(R.string.backup_error_newer_version, manifest.appVersionName)
                    )
                }

                // Validate SQLite integrity before touching live database
                val dbValid = runCatching {
                    SQLiteDatabase.openDatabase(
                        dbLocal.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY
                    ).use { sqlDb ->
                        sqlDb.rawQuery("PRAGMA quick_check", null).use { cursor ->
                            cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                        }
                    }
                }.getOrDefault(false)
                if (!dbValid) {
                    return@withContext StageRestoreResult.Error(ctx.getString(R.string.backup_error_corrupt_db))
                }

                // Validate portable settings JSON without mutating live DataStore/widgets
                val settingsValid = runCatching {
                    settingsRepository.validatePortableSettingsJson(settingsLocal.readText())
                }
                if (settingsValid.isFailure) {
                    return@withContext StageRestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
                }

                keepStagingDir = true
                StageRestoreResult.Ready(stagingDir.absolutePath)
            } finally {
                if (!keepStagingDir) {
                    stagingDir.deleteRecursively()
                }
            }
        }
    }

    private fun writeBackupZip(outputStream: OutputStream, createdAtEpochMs: Long) {
        // Flush Room WAL so all committed rows live in the main .db file
        runCatching {
            database.openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(TRUNCATE)")
                .use { it.moveToFirst() }
        }

        val liveDbFile = appContext.getDatabasePath(DB_NAME)
        val settingsJson = kotlinx.coroutines.runBlocking {
            settingsRepository.exportPortableSettingsJson()
        }
        val manifestJson = json.encodeToString(
            BackupManifest(
                formatVersion = 1,
                appVersionName = BuildConfig.VERSION_NAME,
                dbVersion = CURRENT_DB_VERSION,
                createdAtEpochMs = createdAtEpochMs
            )
        )

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(SETTINGS_ENTRY))
            zos.write(settingsJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            if (liveDbFile.exists()) {
                zos.putNextEntry(ZipEntry(DB_ENTRY))
                FileInputStream(liveDbFile).use { it.copyTo(zos) }
                zos.closeEntry()
            }

            val thumbsDir = File(appContext.filesDir, THUMBS_DIR_NAME)
            thumbsDir.listFiles()?.filter { it.isFile }?.forEach { photo ->
                zos.putNextEntry(ZipEntry("$THUMBS_DIR_PREFIX${photo.name}"))
                FileInputStream(photo).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    private fun rotateAutoBackups(treeDir: DocumentFile, keepCount: Int) {
        val docs = treeDir.listFiles()
            .filter { it.isFile && !it.name.isNullOrBlank() }
        val names = docs.mapNotNull { it.name }
        val toDeleteNames = selectAutoBackupsToDelete(names, keepCount).toSet()
        docs.filter { it.name in toDeleteNames }.forEach { doc ->
            runCatching { doc.delete() }
        }
    }

    companion object {
        const val CURRENT_DB_VERSION = OmadDatabase.DATABASE_VERSION
        const val DB_NAME = "omadometer.db"
        const val MAX_AUTO_BACKUPS = 7
        const val BACKUP_MIME_TYPE = "application/octet-stream"
        const val BACKUP_EXTENSION = ".omadometer"
        const val SUBFOLDER_NAME = "OMADometer Backup"
        const val MANIFEST_ENTRY = "manifest.json"
        const val DB_ENTRY = "omadometer.db"
        const val SETTINGS_ENTRY = "settings.json"
        const val THUMBS_DIR_NAME = ImageStorageHelper.THUMBS_DIR_NAME
        const val THUMBS_DIR_PREFIX = "$THUMBS_DIR_NAME/"
        const val AUTO_PREFIX = "auto-"
        const val MANUAL_PREFIX = "manual-"

        fun extractThumbnailZipFileName(entryName: String): String? {
            if (entryName.contains("..")) return null
            if (!entryName.startsWith(THUMBS_DIR_PREFIX)) return null
            val rel = entryName.removePrefix(THUMBS_DIR_PREFIX)
            if (rel.isBlank() || rel.contains("/") || rel.contains("\\")) return null
            return rel
        }

        fun remapThumbnailPath(oldPath: String?, liveThumbsDir: File): String? {
            if (oldPath.isNullOrBlank()) return null
            val fileName = oldPath
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .trim()
            if (fileName.isEmpty() || fileName == "." || fileName == "..") return null
            return File(liveThumbsDir, fileName).absolutePath
        }

        private val FILE_TS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
            .withZone(ZoneId.systemDefault())

        fun autoBackupFileName(instant: Instant = Instant.now()): String =
            "$AUTO_PREFIX${FILE_TS_FORMATTER.format(instant)}$BACKUP_EXTENSION"

        fun manualBackupFileName(instant: Instant = Instant.now()): String =
            "$MANUAL_PREFIX${FILE_TS_FORMATTER.format(instant)}$BACKUP_EXTENSION"

        fun shouldUseDirectoryDirectly(folderName: String?): Boolean =
            folderName?.trim().equals(SUBFOLDER_NAME, ignoreCase = true)

        fun isValidBackupFileName(name: String?): Boolean =
            !name.isNullOrBlank() && name.trim().endsWith(BACKUP_EXTENSION, ignoreCase = true)

        fun formatFolderDisplayName(pickedName: String?): String = when {
            shouldUseDirectoryDirectly(pickedName) -> SUBFOLDER_NAME
            !pickedName.isNullOrBlank() -> "${pickedName.trim()} / $SUBFOLDER_NAME"
            else -> SUBFOLDER_NAME
        }

        fun resolveBackupDirectory(treeDir: DocumentFile, createIfMissing: Boolean = true): DocumentFile? {
            if (shouldUseDirectoryDirectly(treeDir.name)) {
                return treeDir
            }
            val existing = runCatching {
                treeDir.listFiles().firstOrNull {
                    it.isDirectory && it.name?.trim().equals(SUBFOLDER_NAME, ignoreCase = true)
                }
            }.getOrNull()
            if (existing != null) {
                return existing
            }
            return if (createIfMissing) {
                runCatching { treeDir.createDirectory(SUBFOLDER_NAME) }.getOrNull()
            } else {
                null
            }
        }

        fun resolveInitialPickerUri(context: Context, folderUriStr: String?): Uri? {
            if (folderUriStr.isNullOrBlank()) return null
            val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull() ?: return null
            val treeDir = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                ?: return null
            if (!treeDir.exists()) return null
            val target = resolveBackupDirectory(treeDir, createIfMissing = false) ?: treeDir
            return target.uri
        }

        fun resolveDisplayName(context: Context, uri: Uri): String? {
            val fromCursor = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (!fromCursor.isNullOrBlank()) return fromCursor

            val fromDoc = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
            if (!fromDoc.isNullOrBlank()) return fromDoc

            return uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() }
        }

        fun selectAutoBackupsToDelete(fileNames: List<String>, keepCount: Int = MAX_AUTO_BACKUPS): List<String> {
            val autoSorted = fileNames
                .filter { it.startsWith(AUTO_PREFIX) && it.endsWith(BACKUP_EXTENSION, ignoreCase = true) }
                .sorted()
            val excess = autoSorted.size - keepCount.coerceAtLeast(1)
            return if (excess > 0) autoSorted.take(excess) else emptyList()
        }
    }
}
