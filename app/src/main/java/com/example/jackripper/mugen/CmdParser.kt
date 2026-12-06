package com.example.jackripper.mugen

import com.example.jackripper.manifest.CommandDefinition
import com.example.jackripper.manifest.CommandTrigger
import com.example.jackripper.manifest.ComponentReport

data class CmdParseResult(
    val commands: List<CommandDefinition>,
    val triggers: List<CommandTrigger>,
    val report: ComponentReport
)

object CmdParser {

    fun parse(content: String, fileName: String): CmdParseResult {
        val commands = mutableListOf<CommandDefinition>()
        val triggers = mutableListOf<CommandTrigger>()
        val warnings = mutableListOf<String>()

        var currentSection = ""
        var inStatedefMinus1 = false
        var props = mutableMapOf<String, String>()

        fun flushSection() {
            if (currentSection == "command") {
                val name = props["name"]
                val cmd = props["command"]
                if (!name.isNullOrBlank() && !cmd.isNullOrBlank()) {
                    val steps = cmd.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    commands.add(
                        CommandDefinition(
                            name = name,
                            rawCommand = cmd,
                            steps = steps,
                            timeTicks = props["time"]?.toIntOrNull() ?: 15,
                            bufferTime = props["buffer.time"]?.toIntOrNull() ?: 1
                        )
                    )
                }
            } else if (inStatedefMinus1 && currentSection.startsWith("state ")) {
                val type = props["type"]?.lowercase()
                val value = props["value"]?.toIntOrNull()
                if (type == "changestate" && value != null) {
                    val condStr = listOfNotNull(props["triggerall"], props["trigger1"]).joinToString(" && ")
                    val cmdMatch = Regex("""command\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
                        .find(condStr)
                    if (cmdMatch != null) {
                        val cmdName = cmdMatch.groupValues[1]
                        val stMatch = Regex("""statetype\s*=\s*([SCA])""", RegexOption.IGNORE_CASE).find(condStr)
                        val pwrMatch = Regex("""power\s*>=\s*(\d+)""", RegexOption.IGNORE_CASE).find(condStr)
                        val requireCtrl = !condStr.contains("ctrl = 0", ignoreCase = true) &&
                            !condStr.contains("ctrl=0", ignoreCase = true)
                        triggers.add(
                            CommandTrigger(
                                commandName = cmdName,
                                targetState = value,
                                requiredStateType = stMatch?.groupValues?.get(1)?.uppercase(),
                                requireCtrl = requireCtrl,
                                minPower = pwrMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                            )
                        )
                    }
                }
            }
            props = mutableMapOf()
        }

        content.lineSequence().forEach { rawLine ->
            val line = stripMugenComment(rawLine).trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("[") && line.endsWith("]")) {
                flushSection()
                val sec = line.substring(1, line.length - 1).trim().lowercase()
                if (sec.startsWith("statedef")) {
                    inStatedefMinus1 = sec.contains("-1")
                    currentSection = sec
                } else {
                    currentSection = sec
                }
                return@forEach
            }

            val eq = line.indexOf('=')
            if (eq > 0) {
                val key = line.substring(0, eq).trim().lowercase()
                val value = unquoteMugenString(line.substring(eq + 1))
                if (key.startsWith("trigger") && props.containsKey(key)) {
                    props[key] = "${props[key]} && $value"
                } else {
                    props[key] = value
                }
            }
        }
        flushSection()

        if (commands.isEmpty()) {
            warnings.add("No [Command] definitions found in $fileName.")
        }

        return CmdParseResult(
            commands = commands,
            triggers = triggers,
            report = ComponentReport(
                component = "CMD",
                fileName = fileName,
                parsed = true,
                summary = "${commands.size} commands, ${triggers.size} input triggers",
                warnings = warnings,
                errors = emptyList()
            )
        )
    }
}
