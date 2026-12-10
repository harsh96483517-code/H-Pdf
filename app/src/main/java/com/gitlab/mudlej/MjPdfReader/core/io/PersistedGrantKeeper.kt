// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.io

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PersistedGrantKeeper {

    private const val CAP_PRE_R = 128
    private const val CAP_R_AND_UP = 512

    fun takeReadGrant(context: Context, uri: Uri): Boolean {
        if (uri.scheme != "content") {
            return false
        }
        val resolver = context.contentResolver
        runCatching {
            val cap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) CAP_R_AND_UP else CAP_PRE_R
            val persisted = resolver.persistedUriPermissions
            val grants = persisted.map { GrantInfo(it.uri.toString(), it.persistedTime, it.isWritePermission) }
            grantsToRelease(grants, cap).forEach { grant ->
                runCatching {
                    resolver.releasePersistableUriPermission(
                        Uri.parse(grant.uri),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
        return runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
    }

    suspend fun releaseUnused(context: Context, pdfRepository: PdfRepository, candidates: Collection<String?>) {
        val uris = candidates.filterNotNull().toSet()
        val contentCandidates = uris.filter { it.startsWith("content:") }.toSet()
        val filePaths = uris.filter { it.startsWith("file:") }.mapNotNull { Uri.parse(it).path }.toSet()
        if (contentCandidates.isEmpty() && filePaths.isEmpty()) {
            return
        }
        val resolver = context.contentResolver
        withContext(Dispatchers.IO) {
            val grants = runCatching {
                resolver.persistedUriPermissions.map { GrantInfo(it.uri.toString(), it.persistedTime, it.isWritePermission) }
            }.getOrDefault(emptyList())
            val sameFile = sameFileGrants(grants, filePaths) { uri ->
                runCatching { UriCanonicalizer.pathOf(context, Uri.parse(uri))?.path }.getOrNull()
            }
            val released = contentCandidates + sameFile
            val stillStored = grants.map { it.uri }.filter { it in released && pdfRepository.isUriStored(it) }.toSet()
            unusedGrants(grants, released, stillStored).forEach { grant ->
                runCatching {
                    resolver.releasePersistableUriPermission(Uri.parse(grant.uri), releaseFlags(grant))
                }
            }
        }
    }
}

internal data class GrantInfo(val uri: String, val time: Long, val write: Boolean)

internal fun grantsToRelease(grants: List<GrantInfo>, cap: Int): List<GrantInfo> {
    val excess = grants.size - (cap - CAP_HEADROOM)
    return if (excess >= 0) grants.filter { !it.write }.sortedBy { it.time }.take(excess + 1) else emptyList()
}

internal fun unusedGrants(grants: List<GrantInfo>, candidates: Set<String>, stillStored: Set<String>): List<GrantInfo> =
    grants.filter { it.uri in candidates && it.uri !in stillStored }

internal fun sameFileGrants(grants: List<GrantInfo>, filePaths: Set<String>, canonicalPath: (String) -> String?): Set<String> {
    if (filePaths.isEmpty()) {
        return emptySet()
    }
    return grants.filter { !it.write && it.uri.startsWith("content:") && canonicalPath(it.uri) in filePaths }
        .map { it.uri }
        .toSet()
}

internal fun releaseFlags(grant: GrantInfo): Int =
    if (grant.write) {
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    } else {
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    }

private const val CAP_HEADROOM = 8
