package com.omadometer.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.omadometer.app.BuildConfig
import com.omadometer.app.R
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.notifications.OmadReminderScheduler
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

            val nowMs = System.currentTimeMillis()
            val fileName = autoBackupFileName(Instant.ofEpochMilli(nowMs))
            val doc = treeDir.createFile(ZIP_MIME_TYPE, fileName)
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

            rotateAutoBackups(treeDir, MAX_AUTO_BACKUPS)
            settingsRepository.recordAutoBackupSuccess(nowMs)
            BackupResult.Success(fileName)
        }
    }

    suspend fun runManualBackupToConfiguredFolder(): BackupResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val config = settingsRepository.getCurrentSettings().backupConfig
            val uriStr = config.folderUri ?: return@withContext BackupResult.Error(
                ctx.getString(R.string.backup_error_no_folder)
            )
            val treeUri = runCatching { Uri.parse(uriStr) }.getOrNull()
            val treeDir = treeUri?.let { runCatching { DocumentFile.fromTreeUri(appContext, it) }.getOrNull() }
            if (treeDir == null || !treeDir.exists() || !treeDir.canWrite()) {
                return@withContext BackupResult.Error(ctx.getString(R.string.backup_error_folder_access))
            }
            val nowMs = System.currentTimeMillis()
            val fileName = manualBackupFileName(Instant.ofEpochMilli(nowMs))
            val doc = treeDir.createFile(ZIP_MIME_TYPE, fileName)
                ?: return@withContext BackupResult.Error(ctx.getString(R.string.backup_error_create_file))

            val res = runCatching {
                appContext.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    writeBackupZip(out, nowMs)
                } ?: error("Failed to open output stream")
            }
            if (res.isFailure) {
                runCatching { doc.delete() }
                return@withContext BackupResult.Error(
                    res.exceptionOrNull()?.localizedMessage ?: ctx.getString(R.string.backup_error_write_failed)
                )
            }
            settingsRepository.recordManualBackupSuccess(nowMs)
            BackupResult.Success(fileName)
        }
    }

    suspend fun runManualBackupToDocumentUri(targetUri: Uri): BackupResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val nowMs = System.currentTimeMillis()
            val fileName = manualBackupFileName(Instant.ofEpochMilli(nowMs))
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
            BackupResult.Success(fileName)
        }
    }

    suspend fun restoreFromZipUri(sourceUri: Uri): RestoreResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = settingsRepository.currentLocalizedContext()
            val stagingDir = File(appContext.cacheDir, "restore_staging_${System.currentTimeMillis()}")
            try {
                stagingDir.mkdirs()
                val photosStaging = File(stagingDir, "meal_photos").apply { mkdirs() }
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
                                    when {
                                        name == MANIFEST_ENTRY -> {
                                            manifestFile = File(stagingDir, MANIFEST_ENTRY)
                                            FileOutputStream(manifestFile!!).use { zis.copyTo(it) }
                                        }
                                        name == DB_ENTRY -> {
                                            dbFile = File(stagingDir, DB_ENTRY)
                                            FileOutputStream(dbFile!!).use { zis.copyTo(it) }
                                        }
                                        name == SETTINGS_ENTRY -> {
                                            settingsFile = File(stagingDir, SETTINGS_ENTRY)
                                            FileOutputStream(settingsFile!!).use { zis.copyTo(it) }
                                        }
                                        name.startsWith(PHOTOS_DIR_PREFIX) -> {
                                            val rel = name.removePrefix(PHOTOS_DIR_PREFIX)
                                            if (rel.isNotEmpty() && !rel.contains("/") && !rel.contains("\\")) {
                                                val outFile = File(photosStaging, rel)
                                                FileOutputStream(outFile).use { zis.copyTo(it) }
                                            }
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    } ?: error("Cannot open backup file")
                }

                if (openResult.isFailure || manifestFile == null || dbFile == null || settingsFile == null) {
                    return@withContext RestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
                }

                val manifest = runCatching {
                    json.decodeFromString<BackupManifest>(manifestFile!!.readText())
                }.getOrNull() ?: return@withContext RestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))

                if (manifest.dbVersion > CURRENT_DB_VERSION) {
                    return@withContext RestoreResult.Error(
                        ctx.getString(R.string.backup_error_newer_version, manifest.appVersionName)
                    )
                }

                // Validate SQLite integrity before touching live database
                val dbValid = runCatching {
                    SQLiteDatabase.openDatabase(
                        dbFile!!.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY
                    ).use { sqlDb ->
                        sqlDb.rawQuery("PRAGMA quick_check", null).use { cursor ->
                            cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                        }
                    }
                }.getOrDefault(false)
                if (!dbValid) {
                    return@withContext RestoreResult.Error(ctx.getString(R.string.backup_error_corrupt_db))
                }

                // Validate and import portable settings JSON first (preserves API keys, OMADometer AI creds, folderUri)
                val settingsRaw = settingsFile!!.readText()
                val settingsImportOk = runCatching {
                    settingsRepository.importPortableSettingsJson(settingsRaw)
                }
                if (settingsImportOk.isFailure) {
                    return@withContext RestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
                }

                // Close Room DB and atomically swap database file + clear WAL/SHM
                database.close()
                val liveDbFile = appContext.getDatabasePath(DB_NAME)
                liveDbFile.parentFile?.mkdirs()
                File("${liveDbFile.absolutePath}-wal").delete()
                File("${liveDbFile.absolutePath}-shm").delete()
                dbFile!!.copyTo(liveDbFile, overwrite = true)

                // Replace meal_photos directory
                val livePhotosDir = File(appContext.filesDir, "meal_photos")
                if (livePhotosDir.exists()) {
                    livePhotosDir.deleteRecursively()
                }
                livePhotosDir.mkdirs()
                photosStaging.listFiles()?.forEach { src ->
                    if (src.isFile) {
                        src.copyTo(File(livePhotosDir, src.name), overwrite = true)
                    }
                }

                // Reschedule reminders using newly restored settings
                val restoredSettings = settingsRepository.getCurrentSettings()
                OmadReminderScheduler(appContext).rescheduleAll(
                    config = restoredSettings.omadSchedule,
                    timeFormat = restoredSettings.timeFormat
                )

                RestoreResult.Success
            } finally {
                stagingDir.deleteRecursively()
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

            val photosDir = File(appContext.filesDir, "meal_photos")
            photosDir.listFiles()?.filter { it.isFile }?.forEach { photo ->
                zos.putNextEntry(ZipEntry("$PHOTOS_DIR_PREFIX${photo.name}"))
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
        const val CURRENT_DB_VERSION = 7
        const val DB_NAME = "omadometer.db"
        const val MAX_AUTO_BACKUPS = 7
        const val ZIP_MIME_TYPE = "application/zip"
        const val MANIFEST_ENTRY = "manifest.json"
        const val DB_ENTRY = "omadometer.db"
        const val SETTINGS_ENTRY = "settings.json"
        const val PHOTOS_DIR_PREFIX = "meal_photos/"
        const val AUTO_PREFIX = "omadometer-auto-"
        const val MANUAL_PREFIX = "omadometer-manual-"

        private val FILE_TS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
            .withZone(ZoneId.systemDefault())

        fun autoBackupFileName(instant: Instant = Instant.now()): String =
            "$AUTO_PREFIX${FILE_TS_FORMATTER.format(instant)}.zip"

        fun manualBackupFileName(instant: Instant = Instant.now()): String =
            "$MANUAL_PREFIX${FILE_TS_FORMATTER.format(instant)}.zip"

        fun selectAutoBackupsToDelete(fileNames: List<String>, keepCount: Int = MAX_AUTO_BACKUPS): List<String> {
            val autoSorted = fileNames
                .filter { it.startsWith(AUTO_PREFIX) && it.endsWith(".zip", ignoreCase = true) }
                .sorted()
            val excess = autoSorted.size - keepCount.coerceAtLeast(1)
            return if (excess > 0) autoSorted.take(excess) else emptyList()
        }
    }
}
