package com.example.core.actionmodels

import com.example.core.protocol.Action
import com.example.core.protocol.SwipeDirection
import kotlin.math.roundToInt

/**
 * Parses and formats single action lines in Stardive's plain-text model protocol.
 * Tolerant of Markdown bullets, numbering, backticks, parentheses, and trailing notes.
 */
object ActionLine {
    fun format(action: Action): String = when (action) {
        is Action.Tap -> "tap ${action.element}"
        is Action.TapPoint -> "tap_xy ${fmtCoord(action.x)} ${fmtCoord(action.y)}"
        is Action.Type -> "type \"${escape(action.text)}\""
        Action.Enter -> "enter"
        is Action.Swipe -> "swipe ${action.direction.wire}"
        Action.Home -> "home"
        Action.Back -> "back"
        is Action.Open -> "open \"${escape(action.app)}\""
        is Action.Wait -> "wait ${fmtCoord(action.seconds)}"
        is Action.Confirm -> if (action.what.isEmpty()) "confirm" else "confirm \"${escape(action.what)}\""
        is Action.Say -> "say \"${escape(action.text)}\""
        is Action.Done -> if (action.summary.isEmpty()) "done" else "done \"${escape(action.summary)}\""
    }

    fun parse(line: String): Action? {
        var text = stripDecorations(line)
        val keyword = text.takeWhile { it.code < 128 && (it.isLetter() || it == '_' || it == '-') }
        if (keyword.isEmpty()) return null
        text = text.drop(keyword.length)
        if (text.isNotEmpty() && !text[0].isWhitespace() && text[0] !in listOf(':', '(', '`')) return null

        var arg = text.trimStart()
        if (arg.startsWith(":")) arg = arg.drop(1).trimStart()
        arg = unwrapParens(arg)

        return when (keyword.lowercase()) {
            "tap" -> parseTap(arg)
            "tap_xy", "tap-xy", "tapxy" -> parsePoint(arg)?.let { (x, y) -> Action.TapPoint(x, y) }
            "type" -> parseQuoted(arg)?.let { Action.Type(it) }
            "enter" -> if (isNote(arg)) Action.Enter else null
            "home" -> if (isNote(arg)) Action.Home else null
            "back" -> if (isNote(arg)) Action.Back else null
            "swipe" -> parseSwipe(arg)
            "open" -> parseTextArg(arg)?.takeIf { it.isNotEmpty() }?.let { Action.Open(it) }
            "wait" -> parseWait(arg)
            "confirm" -> parseTextArg(arg)?.let { Action.Confirm(it) }
            "say" -> parseTextArg(arg)?.takeIf { it.isNotEmpty() }?.let { Action.Say(it) }
            "done" -> parseTextArg(arg)?.let { Action.Done(it) }
            else -> null
        }
    }

    private fun parseTap(raw: String): Action? {
        val cleaned = raw.trim().removePrefix("#").removeSurrounding("<", ">").trim()
        val pair = parsePoint(cleaned)
        if (pair != null) return Action.TapPoint(pair.first, pair.second)
        val match = Regex("""^(\d+)(?:\b|$)""").find(cleaned) ?: return null
        val index = match.groupValues[1].toIntOrNull()?.takeIf { it >= 1 } ?: return null
        val rest = cleaned.substring(match.range.last + 1)
        return if (isNote(rest)) Action.Tap(index) else null
    }

    private fun parsePoint(raw: String): Pair<Double, Double>? {
        val match = Regex("""^(-?\d+(?:\.\d+)?)\s*[, ]\s*(-?\d+(?:\.\d+)?)(.*)$""").find(raw.trim())
            ?: return null
        val x = match.groupValues[1].toDoubleOrNull() ?: return null
        val y = match.groupValues[2].toDoubleOrNull() ?: return null
        if (!isNote(match.groupValues[3])) return null
        return x to y
    }

    private fun parseSwipe(raw: String): Action.Swipe? {
        val match = Regex("""^(up|down|left|right)(.*)$""", RegexOption.IGNORE_CASE).find(raw.trim())
            ?: return null
        if (!isNote(match.groupValues[2])) return null
        return SwipeDirection.parse(match.groupValues[1])?.let { Action.Swipe(it) }
    }

    private fun parseWait(raw: String): Action.Wait? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return Action.Wait(1.0)
        val match = Regex("""^(\d+(?:\.\d+)?)\s*(?:s|sec|secs|second|seconds)?(.*)$""", RegexOption.IGNORE_CASE)
            .find(cleaned) ?: return null
        val secs = match.groupValues[1].toDoubleOrNull()?.coerceIn(0.0, 10.0) ?: return null
        return if (isNote(match.groupValues[2])) Action.Wait(secs) else null
    }

    private fun parseQuoted(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val openQuote = trimmed[0]
        val closeQuote = when (openQuote) {
            '"' -> '"'
            '\'' -> '\''
            '\u201C' -> '\u201D'
            '\u2018' -> '\u2019'
            else -> return null
        }
        val sb = StringBuilder()
        var i = 1
        while (i < trimmed.length) {
            val ch = trimmed[i]
            if (ch == '\\' && i + 1 < trimmed.length) {
                sb.append(
                    when (val next = trimmed[i + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        'r' -> '\r'
                        else -> next
                    }
                )
                i += 2
            } else if (ch == closeQuote) {
                val tail = trimmed.substring(i + 1)
                return if (isNote(tail)) sb.toString() else null
            } else {
                sb.append(ch)
                i++
            }
        }
        return null
    }

    private fun parseTextArg(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        parseQuoted(trimmed)?.let { return it }
        return trimmed.trimEnd('.', '!', ';')
    }

    private fun isNote(rest: String): Boolean {
        val t = rest.trim()
        if (t.isEmpty() || t in listOf(".", ",", ";", "!", "`", "*")) return true
        if (t.startsWith("(") || t.startsWith("#") || t.startsWith("//") || t.startsWith("—") || t.startsWith("-")) {
            return true
        }
        if (t.startsWith(",") || t.startsWith(";")) return true
        return false
    }

    private fun stripDecorations(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("""^(?:[-*•]\s+|\d+[.)]\s+)"""), "")
        s = s.trim('`', '*').trim()
        return s
    }

    private fun unwrapParens(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("(") && t.endsWith(")")) t.substring(1, t.length - 1).trim() else t
    }

    private fun fmtCoord(value: Double): String =
        if (value % 1.0 == 0.0) value.roundToInt().toString() else "%.1f".format(value)

    private fun escape(text: String): String =
        text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}

/**
 * Streaming line parser that emits actions as soon as each newline completes.
 */
class ActionLineParser {
    private val pending = StringBuilder()
    private val keywords = listOf("tap", "type", "enter", "swipe", "home", "back", "open", "wait", "confirm", "say", "done")

    fun feed(delta: String): List<Action> {
        pending.append(delta)
        val actions = mutableListOf<Action>()
        while (true) {
            val nl = pending.indexOfFirst { it == '\n' || it == '\r' }
            if (nl < 0) break
            val line = pending.substring(0, nl)
            var removeEnd = nl + 1
            if (removeEnd < pending.length && pending[nl] == '\r' && pending[removeEnd] == '\n') {
                removeEnd++
            }
            pending.delete(0, removeEnd)
            actions += actionsOnLine(line)
        }
        return actions
    }

    fun finish(): List<Action> {
        val line = pending.toString()
        pending.clear()
        return actionsOnLine(line)
    }

    private fun actionsOnLine(line: String): List<Action> {
        val whole = ActionLine.parse(line)
        if (whole != null && carriesText(whole)) return listOf(whole)
        val pieces = split(line)
        if (pieces.size > 1) {
            val parsed = pieces.mapNotNull { ActionLine.parse(it) }
            if (parsed.size == pieces.size) return parsed
        }
        return listOfNotNull(whole)
    }

    private fun split(line: String): List<String> {
        val pieces = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < line.length) {
            var next = i + 1
            if (line[i] == ',' || line[i] == ';') {
                while (next < line.length && line[next].isWhitespace()) next++
            } else if (!line[i].isDigit()) {
                i = next
                continue
            }
            if (next < line.length && startsWithKeyword(line.substring(next))) {
                pieces += line.substring(start, next)
                start = next
            }
            i = next
        }
        pieces += line.substring(start)
        return pieces
    }

    private fun carriesText(action: Action): Boolean = when (action) {
        is Action.Type, is Action.Say, is Action.Open, is Action.Confirm, is Action.Done -> true
        else -> false
    }

    private fun startsWithKeyword(text: String): Boolean {
        val word = text.takeWhile { it.isLetter() }.lowercase()
        return word in keywords
    }
}
