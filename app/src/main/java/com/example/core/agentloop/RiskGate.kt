package com.example.core.agentloop

import com.example.core.protocol.Action
import com.example.core.protocol.Observation
import com.example.core.protocol.ScreenElement

/**
 * Deterministic safety check outside the model for actions that send, post, pay, buy, or delete.
 */
object RiskGate {
    private const val LONGEST_CONTROL_NAME = 6

    private val committing: List<List<String>> = listOf(
        listOf("send"), listOf("resend"), listOf("post"), listOf("repost"), listOf("reply"),
        listOf("tweet"), listOf("retweet"), listOf("publish"), listOf("submit"),
        listOf("pay"), listOf("buy"), listOf("purchase"), listOf("subscribe"), listOf("donate"),
        listOf("checkout"), listOf("transfer"), listOf("confirm"),
        listOf("place", "order"), listOf("order", "now"), listOf("complete", "order"),
    )

    private val deleting: List<List<String>> = listOf(
        listOf("delete"), listOf("remove"), listOf("erase"), listOf("trash"),
    )

    private val messaging: List<List<String>> = listOf(
        listOf("message"), listOf("sms"), listOf("reply"), listOf("comment"),
        listOf("chat"), listOf("send"), listOf("post"), listOf("tweet"),
    )

    fun risk(of: Action, inObservation: Observation): String? = when (of) {
        is Action.Tap, is Action.TapPoint -> {
            val target = inObservation.targetOf(of) ?: return null
            if (isNeverRisky(target)) return null
            val (px, py) = inObservation.pointOf(of) ?: return null
            val risky = inObservation.elementsAt(px, py).firstOrNull { element ->
                !isNeverRisky(element) && names(element).any { mentions(it, committing) || mentions(it, deleting) }
            } ?: return null
            "Tap ${risky.label.ifEmpty { risky.identifier }}"
        }
        Action.Enter -> if (commitsOnReturn(inObservation)) "Send with the Return key" else null
        else -> null
    }

    private fun isNeverRisky(element: ScreenElement): Boolean =
        element.isKey || element.isTextInput || element.isToggle

    private fun commitsOnReturn(obs: Observation): Boolean = obs.elements.any { element ->
        val vocab = if (element.isTextInput) messaging else committing
        !element.isToggle && names(element).any { mentions(it, vocab) }
    }

    private fun names(element: ScreenElement): List<List<String>> {
        val labelWords = words(element.label)
        val labelIsName = labelWords.size <= LONGEST_CONTROL_NAME || element.isTextInput
        return listOf(if (labelIsName) labelWords else emptyList(), words(element.identifier))
    }

    private fun mentions(words: List<String>, phrases: List<List<String>>): Boolean =
        phrases.any { phrase ->
            if (words.size < phrase.size) return@any false
            (0..(words.size - phrase.size)).any { start ->
                words.subList(start, start + phrase.size) == phrase
            }
        }

    fun words(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var prevLower = false
        for (ch in text) {
            val isWordChar = ch.isLetterOrDigit()
            if (current.isNotEmpty() && (!isWordChar || (ch.isUpperCase() && prevLower))) {
                result += current.toString()
                current.clear()
            }
            if (isWordChar) current.append(ch.lowercaseChar())
            prevLower = ch.isLowerCase()
        }
        if (current.isNotEmpty()) result += current.toString()
        return result
    }
}
