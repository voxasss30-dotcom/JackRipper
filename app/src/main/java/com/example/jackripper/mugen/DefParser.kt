package com.example.jackripper.mugen

import com.example.jackripper.manifest.ComponentReport
import com.example.jackripper.manifest.DefMetadata

data class DefParseResult(
    val metadata: DefMetadata?,
    val report: ComponentReport
)

object DefParser {

    fun parse(content: String, defFileName: String): DefParseResult {
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()

        var currentSection = ""
        val info = mutableMapOf<String, String>()
        val files = mutableMapOf<String, String>()

        content.lineSequence().forEach { rawLine ->
            val clean = stripMugenComment(rawLine).trim()
            if (clean.isEmpty()) return@forEach

            if (clean.startsWith("[") && clean.endsWith("]")) {
                currentSection = clean.substring(1, clean.length - 1).trim().lowercase()
            } else {
                val eqIdx = clean.indexOf('=')
                if (eqIdx > 0) {
                    val key = clean.substring(0, eqIdx).trim().lowercase()
                    val value = unquoteMugenString(clean.substring(eqIdx + 1))
                    when (currentSection) {
                        "info" -> info[key] = value
                        "files" -> files[key] = value.replace('\\', '/')
                    }
                }
            }
        }

        val name = info["name"].orEmpty().ifBlank {
            warnings.add("DEF [Info] missing 'name'; falling back to file name.")
            defFileName.substringBeforeLast('.')
        }
        val displayName = info["displayname"].orEmpty().ifBlank { name }
        val author = info["author"].orEmpty().ifBlank { "Unknown" }
        val versionDate = info["versiondate"].orEmpty()
        val mugenVersion = info["mugenversion"].orEmpty().ifBlank { "1.0" }

        val spriteFile = files["sprite"]
        val animFile = files["anim"]
        val cmdFile = files["cmd"]
        val cnsFile = files["cns"]
        val stCommon = files["stcommon"]
        val soundFile = files["sound"]

        val stFiles = buildList {
            files["st"]?.let { add(it) }
            for (i in 0..12) {
                files["st$i"]?.let { add(it) }
            }
        }.distinct()

        val palFiles = buildList {
            for (i in 1..12) {
                files["pal$i"]?.let { add(it) }
            }
        }

        if (spriteFile.isNullOrBlank()) {
            errors.add("DEF [Files] missing required 'sprite' entry.")
        }
        if (animFile.isNullOrBlank()) {
            errors.add("DEF [Files] missing required 'anim' entry.")
        }
        if (cnsFile.isNullOrBlank() && stFiles.isEmpty()) {
            warnings.add("DEF [Files] does not specify 'cns' or 'st' state files.")
        }
        if (cmdFile.isNullOrBlank()) {
            warnings.add("DEF [Files] does not specify 'cmd' input file.")
        }
        if (soundFile.isNullOrBlank()) {
            warnings.add("DEF [Files] does not specify 'sound' audio file.")
        }

        val metadata = DefMetadata(
            name = name,
            displayName = displayName,
            author = author,
            versionDate = versionDate,
            mugenVersion = mugenVersion,
            cmdFile = cmdFile,
            cnsFile = cnsFile,
            stFiles = stFiles,
            stCommon = stCommon,
            spriteFile = spriteFile,
            animFile = animFile,
            soundFile = soundFile,
            palFiles = palFiles
        )

        val summary = "Name: $displayName | Author: $author | MUGEN $mugenVersion"
        return DefParseResult(
            metadata = if (errors.isEmpty()) metadata else metadata,
            report = ComponentReport(
                component = "DEF",
                fileName = defFileName,
                parsed = errors.isEmpty(),
                summary = summary,
                warnings = warnings,
                errors = errors
            )
        )
    }
}
