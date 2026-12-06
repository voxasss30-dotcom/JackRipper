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
        private const val MAX_SCAN_DEPTH = 3
        private const val MAX_COPY_DEPTH = 4
        private const val MAX_FILES_PER_CHARACTER = 400
        private const val MAX_IMPORT_BYTES = 512L * 1024L * 1024L // 512 MB safety ceiling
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
                val visitedDirs = HashSet<String>()
                collectFilesRecursively(
                    treeUri = status.rootUri,
                    parentDocId = folder.documentId,
                    prefix = "",
                    depth = 0,
                    visitedDirs = visitedDirs,
                    forbiddenDocIds = setOf(
                        status.jackRipperDocId,
                        status.charDirDocId,
                        status.stagesDirDocId,
                        status.settingsDirDocId
                    ),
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

            // Guard 1: Prevent selecting JackRipper, Char, Stages, Settings, or an ancestor of Char/
            val forbiddenIds = setOf(
                status.jackRipperDocId,
                status.charDirDocId,
                status.stagesDirDocId,
                status.settingsDirDocId
            )
            if (sourceRootDocId in forbiddenIds ||
                isDocIdAncestorOrSame(sourceRootDocId, status.charDirDocId) ||
                isDocIdAncestorOrSame(sourceRootDocId, status.jackRipperDocId)
            ) {
                error("Cannot import '${sourceFolderName}' because it contains or is the JackRipper/Char directory. Select a specific character folder instead.")
            }

            // Guard 2: If user selected a folder already inside Char/, do NOT duplicate it!
            if (isDocIdInsideDir(sourceRootDocId, status.charDirDocId)) {
                error("'$sourceFolderName' is already inside JackRipper/Char/. Tap REFRESH instead of importing it again.")
            }

            // Snapshot source children BEFORE creating any destination directory
            val sourceChildren = listChildren(sourceFolderTreeUri, sourceRootDocId)
            val hasDefAtRoot = sourceChildren.any { !it.isDirectory && it.name.endsWith(".def", ignoreCase = true) }

            // If selected folder has no .def at root, check if it's a container holding character subfolders
            if (!hasDefAtRoot) {
                val subDirs = sourceChildren.filter { it.isDirectory && !it.name.startsWith(".") }
                val charSubDirs = subDirs.filter { sub ->
                    sub.documentId !in forbiddenIds &&
                        !sub.name.equals(CHAR_DIR_NAME, ignoreCase = true) &&
                        !sub.name.equals(ROOT_DIR_NAME, ignoreCase = true) &&
                        listChildren(sourceFolderTreeUri, sub.documentId)
                            .any { !it.isDirectory && it.name.endsWith(".def", ignoreCase = true) }
                }
                if (charSubDirs.isEmpty()) {
                    error("Selected folder '$sourceFolderName' does not contain a MUGEN .def file.")
                }
                val importedNames = mutableListOf<String>()
                for (sub in charSubDirs) {
                    val name = copySingleCharacterFolder(
                        status = status,
                        srcTreeUri = sourceFolderTreeUri,
                        srcDirDocId = sub.documentId,
                        preferredName = sub.name,
                        forbiddenIds = forbiddenIds
                    )
                    importedNames.add(name)
                }
                return@runCatching importedNames.joinToString(", ")
            }

            copySingleCharacterFolder(
                status = status,
                srcTreeUri = sourceFolderTreeUri,
                srcDirDocId = sourceRootDocId,
                preferredName = sourceFolderName,
                forbiddenIds = forbiddenIds
            )
        }
    }

    private fun copySingleCharacterFolder(
        status: StorageStatus.Ready,
        srcTreeUri: Uri,
        srcDirDocId: String,
        preferredName: String,
        forbiddenIds: Set<String>
    ): String {
        val existing = listChildren(status.rootUri, status.charDirDocId)
        val targetName = resolveUniqueFolderName(
            base = preferredName,
            existingNames = existing.map { it.name }.toSet()
        )

        // Snapshot source tree completely BEFORE creating destination dir
        val snapshot = snapshotFolderTree(
            treeUri = srcTreeUri,
            dirDocId = srcDirDocId,
            depth = 0,
            forbiddenIds = forbiddenIds + srcDirDocId
        )

        val totalBytes = snapshot.sumOfBytes()
        if (totalBytes > MAX_IMPORT_BYTES) {
            error("Character folder exceeds 512 MB limit (${totalBytes / (1024 * 1024)} MB). Aborted to prevent storage overflow.")
        }

        val targetDirId = findOrCreateChildDir(status.rootUri, status.charDirDocId, targetName)
            ?: error("Could not create destination folder '$targetName' inside Char/.")

        writeSnapshotRecursively(
            srcSnapshot = snapshot,
            dstTreeUri = status.rootUri,
            dstDirDocId = targetDirId
        )
        return targetName
    }

    private data class SnapshotNode(
        val files: List<SafEntry>,
        val subDirs: List<Pair<String, SnapshotNode>>
    ) {
        fun sumOfBytes(): Long = files.sumOf { it.sizeBytes } + subDirs.sumOf { it.second.sumOfBytes() }
    }

    private fun snapshotFolderTree(
        treeUri: Uri,
        dirDocId: String,
        depth: Int,
        forbiddenIds: Set<String>,
        visited: MutableSet<String> = HashSet()
    ): SnapshotNode {
        if (depth > MAX_COPY_DEPTH || !visited.add(dirDocId)) {
            return SnapshotNode(emptyList(), emptyList())
        }
        val entries = listChildren(treeUri, dirDocId)
        val files = entries.filter { !it.isDirectory && !it.name.startsWith(".") }
        val dirs = mutableListOf<Pair<String, SnapshotNode>>()
        for (entry in entries) {
            if (entry.isDirectory &&
                !entry.name.startsWith(".") &&
                entry.documentId !in forbiddenIds &&
                !entry.name.equals(ROOT_DIR_NAME, ignoreCase = true)
            ) {
                dirs.add(
                    entry.name to snapshotFolderTree(
                        treeUri = treeUri,
                        dirDocId = entry.documentId,
                        depth = depth + 1,
                        forbiddenIds = forbiddenIds,
                        visited = visited
                    )
                )
            }
        }
        return SnapshotNode(files, dirs)
    }

    private fun writeSnapshotRecursively(
        srcSnapshot: SnapshotNode,
        dstTreeUri: Uri,
        dstDirDocId: String
    ) {
        val dstParentUri = DocumentsContract.buildDocumentUriUsingTree(dstTreeUri, dstDirDocId)
        for (file in srcSnapshot.files) {
            val mime = file.mimeType.ifBlank { "application/octet-stream" }
            val createdUri = DocumentsContract.createDocument(
                resolver,
                dstParentUri,
                mime,
                file.name
            ) ?: error("Failed to create file '${file.name}'")

            resolver.openInputStream(file.uri)?.use { input ->
                resolver.openOutputStream(createdUri, "w")?.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                } ?: error("Failed to open output stream for '${file.name}'")
            } ?: error("Failed to open input stream for '${file.name}'")
        }

        for ((subName, subNode) in srcSnapshot.subDirs) {
            val subDirId = findOrCreateChildDir(dstTreeUri, dstDirDocId, subName)
                ?: error("Failed to create subdirectory '$subName'")
            writeSnapshotRecursively(subNode, dstTreeUri, subDirId)
        }
    }

    suspend fun deleteCharacterFolder(
        status: StorageStatus.Ready,
        folderDocId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (folderDocId == status.charDirDocId || folderDocId == status.jackRipperDocId) {
                error("Cannot delete root JackRipper or Char directory.")
            }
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

    private fun isDocIdAncestorOrSame(candidateAncestor: String, targetDocId: String): Boolean {
        val a = Uri.decode(candidateAncestor).trimEnd('/')
        val t = Uri.decode(targetDocId).trimEnd('/')
        return a.equals(t, ignoreCase = true) ||
            t.startsWith("$a/", ignoreCase = true) ||
            t.startsWith("$a:", ignoreCase = true)
    }

    private fun isDocIdInsideDir(candidateChild: String, parentDirDocId: String): Boolean {
        val c = Uri.decode(candidateChild).trimEnd('/')
        val p = Uri.decode(parentDirDocId).trimEnd('/')
        return c.equals(p, ignoreCase = true) || c.startsWith("$p/", ignoreCase = true)
    }

    private fun collectFilesRecursively(
        treeUri: Uri,
        parentDocId: String,
        prefix: String,
        depth: Int,
        visitedDirs: MutableSet<String>,
        forbiddenDocIds: Set<String>,
        out: MutableList<CharacterFolderFile>
    ) {
        if (depth > MAX_SCAN_DEPTH ||
            out.size >= MAX_FILES_PER_CHARACTER ||
            parentDocId in forbiddenDocIds ||
            !visitedDirs.add(parentDocId)
        ) {
            return
        }
        val children = listChildren(treeUri, parentDocId)
        for (child in children) {
            if (out.size >= MAX_FILES_PER_CHARACTER) break
            val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            if (child.isDirectory) {
                // Skip nested duplicate Char/JackRipper recursion if present from an older bug
                if (!child.name.equals(CHAR_DIR_NAME, ignoreCase = true) &&
                    !child.name.equals(ROOT_DIR_NAME, ignoreCase = true)
                ) {
                    collectFilesRecursively(
                        treeUri = treeUri,
                        parentDocId = child.documentId,
                        prefix = rel,
                        depth = depth + 1,
                        visitedDirs = visitedDirs,
                        forbiddenDocIds = forbiddenDocIds,
                        out = out
                    )
                }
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
