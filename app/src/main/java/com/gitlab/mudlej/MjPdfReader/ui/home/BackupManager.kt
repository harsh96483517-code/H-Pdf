// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saves and restores the app's own data (bookmarks, highlights, notes, history, settings).
 * It does not copy the PDF files themselves.
 */
object BackupManager {

    private const val DB_DIR = "databases/"
    private const val PREFS_DIR = "shared_prefs/"

    private fun databaseDir(context: Context): File =
        context.getDatabasePath("placeholder.db").parentFile ?: File(context.applicationInfo.dataDir, "databases")

    private fun prefsDir(context: Context): File = File(context.applicationInfo.dataDir, "shared_prefs")

    /** Returns how many files were written. */
    fun backup(context: Context, target: Uri): Int {
        var count = 0
        val output = context.contentResolver.openOutputStream(target) ?: error("Cannot write the backup file")
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.putNextEntry(ZipEntry("backup_info.txt"))
            zip.write("H PDF backup v1\n${System.currentTimeMillis()}\n".toByteArray())
            zip.closeEntry()
            for ((dir, prefix) in listOf(databaseDir(context) to DB_DIR, prefsDir(context) to PREFS_DIR)) {
                dir.listFiles()?.filter { it.isFile }?.forEach { file ->
                    zip.putNextEntry(ZipEntry(prefix + file.name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
        }
        return count
    }

    /** Returns how many files were restored. The app must be restarted afterwards. */
    fun restore(context: Context, source: Uri): Int {
        val staging = File(context.cacheDir, "restore_staging").apply {
            deleteRecursively()
            mkdirs()
        }
        val stagedDb = File(staging, "db").apply { mkdirs() }
        val stagedPrefs = File(staging, "prefs").apply { mkdirs() }
        var valid = false

        val input = context.contentResolver.openInputStream(source) ?: error("Cannot read the backup file")
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "backup_info.txt") valid = true
                val target = when {
                    name.startsWith(DB_DIR) -> stagedDb to name.removePrefix(DB_DIR)
                    name.startsWith(PREFS_DIR) -> stagedPrefs to name.removePrefix(PREFS_DIR)
                    else -> null
                }
                if (target != null && !entry.isDirectory) {
                    val fileName = target.second
                    require(fileName.isNotEmpty() && !fileName.contains('/') && !fileName.contains("..")) {
                        "Unsafe file name in backup"
                    }
                    File(target.first, fileName).outputStream().use { zip.copyTo(it) }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        require(valid) { "This is not an H PDF backup" }

        var count = 0
        for ((staged, live) in listOf(stagedDb to databaseDir(context), stagedPrefs to prefsDir(context))) {
            val files = staged.listFiles()?.filter { it.isFile }.orEmpty()
            if (files.isEmpty()) continue
            live.mkdirs()
            live.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            files.forEach {
                it.copyTo(File(live, it.name), overwrite = true)
                count++
            }
        }
        staging.deleteRecursively()
        return count
    }
}
