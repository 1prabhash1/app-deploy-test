package com.example.core.agentloop

/**
 * Voice commands executed locally with zero model call.
 * Matches only when the normalized utterance is the entire command.
 */
enum class LocalCommand {
    STOP,
    HOME,
    BACK,
    SCROLL_DOWN,
    SCROLL_UP;

    companion object {
        private val filler = setOf("please", "ok", "okay", "now", "just", "um", "uh")

        fun parse(utterance: String): LocalCommand? = when (normalized(utterance)) {
            "stop", "stop it", "cancel", "cancel it", "cancel that", "never mind", "nevermind" -> STOP
            "home", "go home" -> HOME
            "back", "go back" -> BACK
            "scroll down" -> SCROLL_DOWN
            "scroll up" -> SCROLL_UP
            else -> null
        }

        fun normalized(utterance: String): String {
            val cleaned = utterance.lowercase()
                .replace("'", "")
                .replace("\u2019", "")
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.isNotEmpty() }

            val words = mutableListOf<String>()
            for (word in cleaned) {
                if (word !in filler && word != words.lastOrNull()) {
                    words += word
                }
            }
            return words.joinToString(" ")
        }
    }
}
