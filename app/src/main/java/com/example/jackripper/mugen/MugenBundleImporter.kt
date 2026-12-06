package com.example.jackripper.mugen

import com.example.jackripper.manifest.CharacterImportReport
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.CharacterStats
import com.example.jackripper.manifest.CompatibilityStatus
import com.example.jackripper.manifest.ComponentReport
import com.example.jackripper.manifest.DefMetadata
import com.example.jackripper.manifest.MappedMoveset
import com.example.jackripper.manifest.SffIndexSummary
import com.example.jackripper.manifest.SndSummary
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.storage.CharacterFolderFile
import com.example.jackripper.storage.CharacterFolderHandle
import com.example.jackripper.storage.JackRipperStorageManager

class MugenBundleImporter(private val storageManager: JackRipperStorageManager) {

    suspend fun importFolder(handle: CharacterFolderHandle): CharacterManifest {
        val reports = mutableListOf<ComponentReport>()
        val unsupported = mutableListOf<String>()

        // Locate .def file (prefer <folderName>.def, else first .def in root)
        val defFile = handle.files
            .filter { it.name.endsWith(".def", ignoreCase = true) }
            .sortedBy { if (it.name.equals("${handle.folderName}.def", ignoreCase = true)) 0 else 1 }
            .firstOrNull()

        if (defFile == null) {
            val missingDef = ComponentReport(
                component = "DEF",
                fileName = null,
                parsed = false,
                summary = "Missing character .def file",
                errors = listOf("No .def configuration file found in '${handle.folderName}'.")
            )
            return buildInvalidManifest(handle, listOf(missingDef))
        }

        val defText = storageManager.readBytes(defFile.uri)?.toString(Charsets.UTF_8)
        if (defText == null) {
            val unreadableDef = ComponentReport(
                component = "DEF",
                fileName = defFile.name,
                parsed = false,
                summary = "Unreadable DEF file",
                errors = listOf("Unable to read '${defFile.name}' from shared storage.")
            )
            return buildInvalidManifest(handle, listOf(unreadableDef))
        }

        val defResult = DefParser.parse(defText, defFile.relativePath)
        reports.add(defResult.report)
        val meta = defResult.metadata!!

        // SFF
        val sffFile = resolveBundleFile(handle.files, meta.spriteFile, ".sff")
        val actFile = meta.palFiles.firstNotNullOfOrNull { resolveBundleFile(handle.files, it, ".act") }
            ?: resolveBundleFile(handle.files, null, ".act")
        var sffSummary = SffIndexSummary(
            version = "Missing",
            spriteCount = 0,
            paletteCount = 0,
            sffUri = sffFile?.uri,
            actUri = actFile?.uri,
            previewBitmap = null,
            unsupportedFormats = emptyList()
        )
        if (sffFile == null) {
            reports.add(
                ComponentReport(
                    component = "SFF",
                    fileName = meta.spriteFile,
                    parsed = false,
                    summary = "Missing sprite archive",
                    errors = listOf("Sprite file '${meta.spriteFile ?: "*.sff"}' not found in folder.")
                )
            )
        } else {
            val sffBytes = storageManager.readBytes(sffFile.uri)
            val actBytes = actFile?.let { storageManager.readBytes(it.uri) }
            if (sffBytes == null) {
                reports.add(
                    ComponentReport(
                        component = "SFF",
                        fileName = sffFile.relativePath,
                        parsed = false,
                        summary = "Failed to read SFF",
                        errors = listOf("Could not read bytes from '${sffFile.relativePath}'.")
                    )
                )
            } else {
                val hdr = SffParser.inspectSff(sffBytes)
                val preview = SffParser.decodePreviewSprite(sffBytes, actBytes)?.bitmap
                sffSummary = SffIndexSummary(
                    version = hdr.version,
                    spriteCount = hdr.spriteCount,
                    paletteCount = hdr.paletteCount,
                    sffUri = sffFile.uri,
                    actUri = actFile?.uri,
                    previewBitmap = preview,
                    unsupportedFormats = hdr.unsupportedFormats
                )
                unsupported.addAll(hdr.unsupportedFormats)
                reports.add(
                    ComponentReport(
                        component = "SFF",
                        fileName = sffFile.relativePath,
                        parsed = hdr.errors.isEmpty(),
                        summary = "SFF v${hdr.version} | ${hdr.spriteCount} sprites | ${hdr.paletteCount} palettes",
                        warnings = hdr.warnings + hdr.unsupportedFormats,
                        errors = hdr.errors
                    )
                )
            }
        }

        // AIR
        val airFile = resolveBundleFile(handle.files, meta.animFile, ".air")
        val airResult = if (airFile != null) {
            val airText = storageManager.readBytes(airFile.uri)?.toString(Charsets.UTF_8)
            if (airText != null) {
                AirParser.parse(airText, airFile.relativePath)
            } else {
                AirParseResult(
                    emptyMap(),
                    ComponentReport("AIR", airFile.relativePath, false, "Unreadable AIR", errors = listOf("Unable to read '${airFile.relativePath}'."))
                )
            }
        } else {
            AirParseResult(
                emptyMap(),
                ComponentReport("AIR", meta.animFile, false, "Missing AIR", errors = listOf("Animation file '${meta.animFile ?: "*.air"}' not found."))
            )
        }
        reports.add(airResult.report)
        unsupported.addAll(airResult.report.warnings)

        // CNS + ST
        val cnsPaths = buildList {
            meta.cnsFile?.let { add(it) }
            addAll(meta.stFiles)
        }.distinct()
        val resolvedCnsFiles = if (cnsPaths.isNotEmpty()) {
            cnsPaths.mapNotNull { path ->
                resolveBundleFile(handle.files, path, null)?.let { file ->
                    val txt = storageManager.readBytes(file.uri)?.toString(Charsets.UTF_8)
                    if (txt != null) file.relativePath to txt else null
                }
            }
        } else {
            handle.files.filter {
                it.name.endsWith(".cns", ignoreCase = true) || it.name.endsWith(".st", ignoreCase = true)
            }.mapNotNull { file ->
                val txt = storageManager.readBytes(file.uri)?.toString(Charsets.UTF_8)
                if (txt != null) file.relativePath to txt else null
            }
        }
        val cnsResult = CnsParser.parse(resolvedCnsFiles)
        reports.add(cnsResult.report)
        unsupported.addAll(cnsResult.report.warnings)

        // CMD
        val cmdFile = resolveBundleFile(handle.files, meta.cmdFile, ".cmd")
        val cmdResult = if (cmdFile != null) {
            val cmdText = storageManager.readBytes(cmdFile.uri)?.toString(Charsets.UTF_8)
            if (cmdText != null) {
                CmdParser.parse(cmdText, cmdFile.relativePath)
            } else {
                CmdParseResult(
                    emptyList(),
                    emptyList(),
                    ComponentReport("CMD", cmdFile.relativePath, false, "Unreadable CMD", warnings = listOf("Unable to read '${cmdFile.relativePath}'."))
                )
            }
        } else {
            CmdParseResult(
                emptyList(),
                emptyList(),
                ComponentReport("CMD", meta.cmdFile, false, "Missing CMD", warnings = listOf("Command file not found; using default attack mapping."))
            )
        }
        reports.add(cmdResult.report)

        // SND (optional for playability, validated if present)
        val sndFile = resolveBundleFile(handle.files, meta.soundFile, ".snd")
        var sndSummary = SndSummary(0, sndFile?.uri, emptyList())
        if (sndFile != null) {
            val sndBytes = storageManager.readBytes(sndFile.uri)
            if (sndBytes != null) {
                val sndRes = SndParser.parse(sndBytes, sndFile.relativePath)
                sndSummary = SndSummary(sndRes.sounds.size, sndFile.uri, sndRes.report.warnings)
                reports.add(sndRes.report)
            } else {
                reports.add(
                    ComponentReport("SND", sndFile.relativePath, false, "Unreadable SND", warnings = listOf("Could not read '${sndFile.relativePath}'."))
                )
            }
        } else {
            reports.add(
                ComponentReport("SND", meta.soundFile, false, "No SND file", warnings = listOf("No character sound bank found."))
            )
        }

        val hasFatalErrors = reports.any { it.component in setOf("DEF", "SFF", "AIR") && !it.parsed }
        val hasWarnings = unsupported.isNotEmpty() || reports.any { it.warnings.isNotEmpty() || !it.parsed }
        val status = when {
            hasFatalErrors -> CompatibilityStatus.INVALID
            hasWarnings -> CompatibilityStatus.PARTIAL
            else -> CompatibilityStatus.VALID
        }

        val moveset = resolveMoveset(cnsResult.states.keys, cmdResult.triggers)

        return CharacterManifest(
            id = handle.folderName.lowercase(),
            folderName = handle.folderName,
            folderDocId = handle.documentId,
            defFileName = defFile.relativePath,
            metadata = meta,
            stats = cnsResult.stats,
            animations = airResult.actions,
            states = cnsResult.states,
            commands = cmdResult.commands,
            commandTriggers = cmdResult.triggers,
            moveset = moveset,
            sffSummary = sffSummary,
            sndSummary = sndSummary,
            importReport = CharacterImportReport(
                status = status,
                components = reports,
                unsupportedFeatures = unsupported.distinct()
            )
        )
    }

    private fun resolveBundleFile(
        files: List<CharacterFolderFile>,
        declaredPath: String?,
        fallbackExtension: String?
    ): CharacterFolderFile? {
        if (!declaredPath.isNullOrBlank()) {
            val normalized = declaredPath.replace('\\', '/').trimStart('/').lowercase()
            files.firstOrNull { it.relativePath.lowercase() == normalized }?.let { return it }
            val fileNameOnly = normalized.substringAfterLast('/')
            files.firstOrNull { it.name.lowercase() == fileNameOnly }?.let { return it }
        }
        if (fallbackExtension != null) {
            return files.firstOrNull { it.name.endsWith(fallbackExtension, ignoreCase = true) }
        }
        return null
    }

    private fun resolveMoveset(
        stateIds: Set<Int>,
        triggers: List<com.example.jackripper.manifest.CommandTrigger>
    ): MappedMoveset {
        fun findTriggerState(keywords: List<String>, excludeAir: Boolean = true): Int? {
            return triggers.firstOrNull { trig ->
                val n = trig.commandName.lowercase()
                (!excludeAir || trig.requiredStateType != "A") &&
                    trig.targetState in stateIds &&
                    keywords.any { n == it || n.contains(it) }
            }?.targetState
        }

        val attackA = findTriggerState(listOf("a", "x", "lp", "light", "punch"))
            ?: listOf(200, 210, 230).firstOrNull { it in stateIds }
        val attackB = findTriggerState(listOf("b", "y", "hp", "heavy", "kick"))
            ?: listOf(210, 220, 240, 250).firstOrNull { it in stateIds && it != attackA }
            ?: attackA
        val attackC = findTriggerState(listOf("c", "z", "qcf", "special", "236", "hadou"))
            ?: stateIds.firstOrNull { it in 1000..1999 }
            ?: listOf(220, 250).firstOrNull { it in stateIds }
            ?: attackB
        val attackD = findTriggerState(listOf("dp", "qcb", "skill", "214", "623", "d"))
            ?: stateIds.firstOrNull { it in 1000..2999 && it != attackC }
            ?: stateIds.firstOrNull { it in 2000..2999 }
            ?: attackC
        val attackUlt = triggers.firstOrNull { it.minPower >= 1000 && it.targetState in stateIds }?.targetState
            ?: findTriggerState(listOf("hyper", "super", "ult", "final", "236236"))
            ?: stateIds.firstOrNull { it >= 3000 }
            ?: attackD
        val crouchAtk = listOf(400, 410, 430, 440).firstOrNull { it in stateIds } ?: attackA
        val airAtk = triggers.firstOrNull { it.requiredStateType == "A" && it.targetState in stateIds }?.targetState
            ?: listOf(600, 610, 630, 640).firstOrNull { it in stateIds }
            ?: attackA

        return MappedMoveset(
            attackA = attackA,
            attackB = attackB,
            attackC = attackC,
            attackD = attackD,
            attackUlt = attackUlt,
            crouchAttack = crouchAtk,
            airAttack = airAtk
        )
    }

    private fun buildInvalidManifest(
        handle: CharacterFolderHandle,
        reports: List<ComponentReport>
    ): CharacterManifest {
        return CharacterManifest(
            id = handle.folderName.lowercase(),
            folderName = handle.folderName,
            folderDocId = handle.documentId,
            defFileName = null,
            metadata = DefMetadata(
                name = handle.folderName,
                displayName = handle.folderName,
                author = "Unknown",
                versionDate = "",
                mugenVersion = "Unknown",
                cmdFile = null,
                cnsFile = null,
                stFiles = emptyList(),
                stCommon = null,
                spriteFile = null,
                animFile = null,
                soundFile = null,
                palFiles = emptyList()
            ),
            stats = CharacterStats(),
            animations = emptyMap(),
            states = emptyMap(),
            commands = emptyList(),
            commandTriggers = emptyList(),
            moveset = MappedMoveset(null, null, null, null, null, null, null),
            sffSummary = SffIndexSummary("Unknown", 0, 0, null, null, null, emptyList()),
            sndSummary = SndSummary(0, null, emptyList()),
            importReport = CharacterImportReport(
                status = CompatibilityStatus.INVALID,
                components = reports,
                unsupportedFeatures = reports.flatMap { it.errors }
            )
        )
    }
}
