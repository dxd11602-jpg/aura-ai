package com.aura.ai.agent

/**
 * Builds ffmpeg commands for the optional video tool. Everything stays
 * inside ~/zerkso-media in Termux: file names are reduced to a safe base
 * name, so no path can escape the folder, and every command is shown to
 * the user for approval before it runs (the tool is sensitive).
 */
object VideoEdit {
    const val DIR = "~/zerkso-media"

    fun safeName(raw: String): String? {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        if (base.isEmpty() || base.startsWith(".")) return null
        if (!base.matches(Regex("[A-Za-z0-9._\\- ]+"))) return null
        if (".." in base) return null
        return base
    }

    private fun q(name: String) = "'$DIR/$name'"

    private fun seconds(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    /** Returns the shell command, or an "error: ..." explanation. */
    fun command(
        operation: String,
        input: String,
        output: String,
        startSeconds: Double = 0.0,
        durationSeconds: Double = 0.0,
        speed: Double = 1.0,
        secondInput: String = "",
        text: String = "",
    ): String {
        val inputName = safeName(input) ?: return "error: input must be a plain file name inside $DIR"
        val outputName = safeName(output) ?: return "error: output must be a plain file name inside $DIR"
        if (inputName == outputName) return "error: output must differ from input"
        val head = "mkdir -p $DIR && cd $DIR && command -v ffmpeg >/dev/null || " +
            "{ echo 'ffmpeg is not installed in Termux. Run: pkg install ffmpeg'; exit 1; }; "
        val ffmpeg = when (operation) {
            "trim" -> {
                if (durationSeconds <= 0) return "error: trim needs duration_seconds above 0"
                "ffmpeg -y -ss ${seconds(startSeconds)} -i ${q(inputName)} -t ${seconds(durationSeconds)} " +
                    "-c copy ${q(outputName)}"
            }
            "speed" -> {
                if (speed !in 0.5..4.0) return "error: speed must be between 0.5 and 4"
                "ffmpeg -y -i ${q(inputName)} -filter:v \"setpts=${seconds(1.0 / speed)}*PTS\" " +
                    "-filter:a \"atempo=$speed\" ${q(outputName)}"
            }
            "merge" -> {
                val secondName = safeName(secondInput)
                    ?: return "error: second_input must be a plain file name inside $DIR"
                "printf \"file '%s'\\nfile '%s'\\n\" ${q(inputName)} ${q(secondName)} > $DIR/.concat.txt && " +
                    "ffmpeg -y -f concat -safe 0 -i $DIR/.concat.txt -c copy ${q(outputName)}"
            }
            "music" -> {
                val musicName = safeName(secondInput)
                    ?: return "error: second_input (the music file) must be a plain file name inside $DIR"
                "ffmpeg -y -i ${q(inputName)} -i ${q(musicName)} -map 0:v -map 1:a " +
                    "-c:v copy -shortest ${q(outputName)}"
            }
            "text" -> {
                if (text.isBlank() || text.length > 80) return "error: text must be 1-80 characters"
                val escaped = text.replace("\\", "\\\\").replace("'", "\\'").replace(":", "\\:")
                "ffmpeg -y -i ${q(inputName)} -vf \"drawtext=text='$escaped':fontcolor=white:fontsize=42:" +
                    "x=(w-text_w)/2:y=h-text_h-40:box=1:boxcolor=black@0.5\" -c:a copy ${q(outputName)}"
            }
            else -> return "error: operation must be trim, speed, merge, music or text"
        }
        return head + ffmpeg + " && ls -lh ${q(outputName)}"
    }
}
