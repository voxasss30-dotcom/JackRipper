package com.example.jackripper.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SafEntry(
    val documentId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val uri: Uri
)

data class CharacterFolderFile(
    val relativePath: String,
    val name: String,
    val sizeBytes: Long,
    val uri: Uri
)

data class CharacterFolderHandle(
    val folderName: String,
    val documentId: String,
    val folderUri: Uri,
    val files: List<CharacterFolderFile>
)

sealed interface StorageStatus {
    data object Unconfigured : StorageStatus
    data class PermissionDenied(val reason: String) : StorageStatus
    data class Ready(
        val rootUri: Uri,
        val displayPath: String,
        val jackRipperDocId: String,
        val charDirDocId: String,
        val stagesDirDocId: String,
        val settingsDirDocId: String
    ) : StorageStatus
    data class Error(val message: String) : StorageStatus
}

class JackRipperStorageManager(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    companion object {
        const val ROOT_DIR_NAME = "JackRipper"
        const val CHAR_DIR_NAME = "Char"
        const val STAGES_DIR_NAME = "Stages"
        const val SETTINGS_DIR_NAME = "Settings"
        private const val DIR_MIME = DocumentsContract.Document.MIME_TYPE_DIR
    }

    fun hasPersistedPermission(treeUri: Uri): Boolean {
        return resolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
        }
    }

    suspend fun verifyAndInitializeStructure(treeUri: Uri, takePersistable: Boolean): StorageStatus =
        withContext(Dispatchers.IO) {
            try {
                if (takePersistable) {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    resolver.takePersistableUriPermission(treeUri, flags)
                }

                if (!hasPersistedPermission(treeUri)) {
                    return@withContext StorageStatus.PermissionDenied(
                        "Write permission for the selected folder is missing or was revoked."
                    )
                }

                val rootTreeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootName = queryDisplayName(treeUri, rootTreeDocId)

                val jackRipperDocId = if (rootName.equals(ROOT_DIR_NAME, ignoreCase = true)) {
                    rootTreeDocId
                } else {
                    findOrCreateChildDir(treeUri, rootTreeDocId, ROOT_DIR_NAME)
                        ?: return@withContext StorageStatus.Error(
                            "Failed to create '$ROOT_DIR_NAME' directory in selected shared storage."
                        )
                }

                val charDirId = findOrCreateChildDir(treeUri, jackRipperDocId, CHAR_DIR_NAME)
                    ?: return@withContext StorageStatus.Error(
                        "Failed to create '$ROOT_DIR_NAME/$CHAR_DIR_NAME' directory."
                    )
                val stagesDirId = findOrCreateChildDir(treeUri, jackRipperDocId, STAGES_DIR_NAME)
                    ?: return@withContext StorageStatus.Error(
                        "Failed to create '$ROOT_DIR_NAME/$STAGES_DIR_NAME' directory."
                    )
                val settingsDirId = findOrCreateChildDir(treeUri, jackRipperDocId, SETTINGS_DIR_NAME)
                    ?: return@withContext StorageStatus.Error(
                        "Failed to create '$ROOT_DIR_NAME/$SETTINGS_DIR_NAME' directory."
                    )

                // Verify we can actually list Char directory
                listChildren(treeUri, charDirId)

                val readablePath = formatDisplayPath(treeUri, jackRipperDocId)
                StorageStatus.Ready(
                    rootUri = treeUri,
                    displayPath = readablePath,
                    jackRipperDocId = jackRipperDocId,
                    charDirDocId = charDirId,
                    stagesDirDocId = stagesDirId,
                    settingsDirDocId = settingsDirId
                )
            } catch (sec: SecurityException) {
                StorageStatus.PermissionDenied(
                    "Storage access was revoked (${sec.localizedMessage ?: "SecurityException"})."
                )
            } catch (e: Exception) {
                StorageStatus.Error(
                    "Unable to initialize JackRipper folder: ${e.localizedMessage ?: e::class.java.simpleName}"
                )
            }
        }

    suspend fun scanCharacterFolders(status: StorageStatus.Ready): List<CharacterFolderHandle> =
        withContext(Dispatchers.IO) {
            val topEntries = listChildren(status.rootUri, status.charDirDocId)
                .filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() }

            topEntries.map { folder ->
                val files = mutableListOf<CharacterFolderFile>()
                collectFilesRecursively(
                    treeUri = status.rootUri,
                    parentDocId = folder.documentId,
                    prefix = "",
                    out = files
                )
                CharacterFolderHandle(
                    folderName = folder.name,
                    documentId = folder.documentId,
                    folderUri = folder.uri,
                    files = files
                )
            }
        }

    suspend fun importCharacterFolderFromSaf(
        status: StorageStatus.Ready,
        sourceFolderTreeUri: Uri
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceRootDocId = DocumentsContract.getTreeDocumentId(sourceFolderTreeUri)
            val sourceFolderName = queryDisplayName(sourceFolderTreeUri, sourceRootDocId)
                ?.takeIf { it.isNotBlank() }
                ?: "Character_${System.currentTimeMillis()}"

            val existing = listChildren(status.rootUri, status.charDirDocId)
            val targetName = resolveUniqueFolderName(
                base = sourceFolderName,
                existingNames = existing.map { it.name }.toSet()
            )

            val targetDirId = findOrCreateChildDir(status.rootUri, status.charDirDocId, targetName)
                ?: error("Could not create destination folder '$targetName' inside Char/.")

            copyFolderRecursively(
                srcTreeUri = sourceFolderTreeUri,
                srcDirDocId = sourceRootDocId,
                dstTreeUri = status.rootUri,
                dstDirDocId = targetDirId
            )

            targetName
        }
    }

    suspend fun deleteCharacterFolder(
        status: StorageStatus.Ready,
        folderDocId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val folderUri = DocumentsContract.buildDocumentUriUsingTree(status.rootUri, folderDocId)
            val deleted = DocumentsContract.deleteDocument(resolver, folderUri)
            if (!deleted) {
                error("Storage provider refused to delete folder.")
            }
        }
    }

    suspend fun readBytes(fileUri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        try {
            resolver.openInputStream(fileUri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun writeSettingsSnapshot(status: StorageStatus.Ready, jsonContent: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val fileName = "engine_config.json"
                val existing = listChildren(status.rootUri, status.settingsDirDocId)
                    .firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }

                val targetUri = if (existing != null) {
                    existing.uri
                } else {
                    val parentUri = DocumentsContract.buildDocumentUriUsingTree(
                        status.rootUri,
                        status.settingsDirDocId
                    )
                    DocumentsContract.createDocument(resolver, parentUri, "application/json", fileName)
                        ?: return@withContext false
                }

                resolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(jsonContent.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: return@withContext false
                true
            } catch (_: Exception) {
                false
            }
        }

    private fun copyFolderRecursively(
        srcTreeUri: Uri,
        srcDirDocId: String,
        dstTreeUri: Uri,
        dstDirDocId: String
    ) {
        val children = listChildren(srcTreeUri, srcDirDocId)
        val dstParentUri = DocumentsContract.buildDocumentUriUsingTree(dstTreeUri, dstDirDocId)
        for (child in children) {
            if (child.isDirectory) {
                val subDirId = findOrCreateChildDir(dstTreeUri, dstDirDocId, child.name)
                    ?: error("Failed to create subdirectory '${child.name}'")
                copyFolderRecursively(srcTreeUri, child.documentId, dstTreeUri, subDirId)
            } else {
                val mime = child.mimeType.ifBlank { "application/octet-stream" }
                val createdUri = DocumentsContract.createDocument(
                    resolver,
                    dstParentUri,
                    mime,
                    child.name
                ) ?: error("Failed to create file '${child.name}'")

                resolver.openInputStream(child.uri)?.use { input ->
                    resolver.openOutputStream(createdUri, "w")?.use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    } ?: error("Failed to open output stream for '${child.name}'")
                } ?: error("Failed to open input stream for '${child.name}'")
            }
        }
    }

    private fun collectFilesRecursively(
        treeUri: Uri,
        parentDocId: String,
        prefix: String,
        out: MutableList<CharacterFolderFile>
    ) {
        val children = listChildren(treeUri, parentDocId)
        for (child in children) {
            val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            if (child.isDirectory) {
                collectFilesRecursively(treeUri, child.documentId, rel, out)
            } else {
                out.add(
                    CharacterFolderFile(
                        relativePath = rel,
                        name = child.name,
                        sizeBytes = child.sizeBytes,
                        uri = child.uri
                    )
                )
            }
        }
    }

    private fun findOrCreateChildDir(
        treeUri: Uri,
        parentDocId: String,
        dirName: String
    ): String? {
        val existing = listChildren(treeUri, parentDocId)
            .firstOrNull { it.isDirectory && it.name.equals(dirName, ignoreCase = true) }
        if (existing != null) return existing.documentId

        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdUri = DocumentsContract.createDocument(resolver, parentUri, DIR_MIME, dirName)
            ?: return null
        return DocumentsContract.getDocumentId(createdUri)
    }

    private fun listChildren(treeUri: Uri, parentDocId: String): List<SafEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val result = mutableListOf<SafEntry>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idCol) ?: continue
                val name = cursor.getString(nameCol) ?: continue
                val mime = cursor.getString(mimeCol) ?: "application/octet-stream"
                val size = if (cursor.isNull(sizeCol)) 0L else cursor.getLong(sizeCol)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                result.add(
                    SafEntry(
                        documentId = docId,
                        name = name,
                        mimeType = mime,
                        sizeBytes = size,
                        isDirectory = mime == DIR_MIME,
                        uri = docUri
                    )
                )
            }
        }
        return result
    }

    private fun queryDisplayName(treeUri: Uri, docId: String): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return resolver.query(docUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun resolveUniqueFolderName(base: String, existingNames: Set<String>): String {
        if (existingNames.none { it.equals(base, ignoreCase = true) }) return base
        var idx = 2
        while (existingNames.any { it.equals("${base}_$idx", ignoreCase = true) }) {
            idx++
        }
        return "${base}_$idx"
    }

    private fun formatDisplayPath(treeUri: Uri, jackRipperDocId: String): String {
        val decoded = Uri.decode(jackRipperDocId)
        val afterColon = decoded.substringAfter(':', decoded)
        return if (afterColon.isBlank()) {
            treeUri.lastPathSegment ?: ROOT_DIR_NAME
        } else {
            afterColon
        }
    }
}
