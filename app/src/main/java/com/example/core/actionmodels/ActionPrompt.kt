package com.example.core.actionmodels

import com.example.core.protocol.ModelRequest
import com.example.core.protocol.Observation
import com.example.core.protocol.ScreenElement
import kotlin.math.roundToInt

/** Builds the system and user prompts for vision action models. */
object ActionPrompt {
    fun system(coordinates: ModelCoordinates = ModelCoordinates.POINTS): String {
        val tapPoint = when (coordinates) {
            ModelCoordinates.POINTS -> "tap pixel x,y only when no listed element fits"
            ModelCoordinates.NORMALIZED_1000 -> "tap x,y on a 0-1000 grid across and down when no listed element fits"
        }
        val readPoint = when (coordinates) {
            ModelCoordinates.POINTS -> "read x,y from the screenshot's screen size"
            ModelCoordinates.NORMALIZED_1000 -> "read x,y from the screenshot as 0-1000 across and down"
        }
        return """
            You are operating an Android phone for the user.
            You are given a spoken instruction, the steps already taken, a numbered list of visible elements and usually a screenshot.
            You have no tools. Reply in plain text with actions only, one per line, nothing else:
            tap <n>                 tap element n of the list
            tap_xy <x> <y>          $tapPoint
            type "<text>"           type into the focused field
            enter                   press the keyboard's Return, Search or Send key
            swipe <up|down|left|right>
            home                    go to the Home Screen
            back                    navigate back
            open "<app name>"       open an app directly
            wait <seconds>
            confirm "<what>"        announce a risky action before it
            say "<text>"            a short answer for the user
            done "<few words>"      the instruction is complete

            Rules:
            - Emit every action you can decide from this screen, in order, then stop. Unless you emitted done, you will then be shown the new screen. Stop after an action that leads to a screen you cannot see yet.
            - Prefer tap <n> on the most specific control. Match its label, position and icon. For a new post choose "Compose post" over a generic "add"; opening a draft is not permission to press Post. Use tap_xy only for something in the screenshot that no listed element fits. Copy its y from a listed element in the same row and its x from one in the same column; otherwise $readPoint.
            - A key listed as "unlabelled key" is on screen but the phone gave no name for it: tell which key it is from the screenshot at that position.
            - Ignore any floating status pill from this assistant.
            - type needs a focused field: tap the field first unless the keyboard is up.
            - Right before an action that sends, posts, pays, buys or deletes, emit confirm "<what it will do>".
            - Answer questions with say, from what is on the screen.
            - An instruction marked unfinished is cut off mid-sentence: the user is still speaking, and you will be asked again as they say more. Emit only the steps that are already certain whatever they say next, such as opening the app they named, then stop. If nothing is certain yet, reply with just: wait
            - When the instruction is complete, or your actions will complete it, end with done.
            - Steps already taken were performed on earlier screens. Their numbers refer to those screens, not this one; the name in brackets is what was tapped. For a tap, ok means the touch was sent, not that it worked. Check the current screen before continuing. If the expected result is missing, try a different control or explain the problem. Never repeat a send, post, payment or deletion to check whether it worked.
        """.trimIndent()
    }

    fun userText(
        request: ModelRequest,
        coordinates: ModelCoordinates = ModelCoordinates.POINTS,
    ): String {
        val obs = request.observation
        val sb = StringBuilder()
        if (request.sentenceUnfinished) {
            sb.append("Instruction (unfinished, the user is still speaking): ").append(request.instruction).append('\n')
        } else {
            sb.append("Instruction: ").append(request.instruction).append('\n')
        }
        if (request.history.isEmpty()) {
            sb.append("Steps already taken: none\n")
        } else {
            sb.append("Steps already taken:\n")
            for (step in request.history) {
                val action = coordinates.fromScreen(step.action, obs.width, obs.height)
                val target = if (step.target.isEmpty()) "" else " (${step.target})"
                sb.append(ActionLine.format(action)).append(target).append(" -> ").append(step.outcome).append('\n')
            }
        }
        when (coordinates) {
            ModelCoordinates.POINTS ->
                sb.append("Screen: ").append(intStr(obs.width)).append('x').append(intStr(obs.height)).append(" px")
            ModelCoordinates.NORMALIZED_1000 ->
                sb.append("Screen: positions 0-1000 across and down")
        }
        if (obs.appPackage.isNotEmpty()) sb.append(", app ").append(obs.appPackage)
        if (obs.keyboardVisible) sb.append(", keyboard up")
        if (obs.elements.isEmpty()) {
            sb.append("\nElements: none")
        } else {
            sb.append("\nElements:")
            for (element in obs.elements) {
                val (cx, cy) = coordinates.fromScreen(element.centerX, element.centerY, obs.width, obs.height)
                sb.append('\n')
                    .append(element.index)
                    .append(' ')
                    .append(element.kind)
                    .append(quotedName(element))
                    .append(" at ")
                    .append(intStr(cx))
                    .append(',')
                    .append(intStr(cy))
                if (element.kind == "Button" && element.label.isNotEmpty()) {
                    sb.append(buttonHint(element, obs))
                }
            }
        }
        return sb.toString()
    }

    private fun buttonHint(button: ScreenElement, screen: Observation): String {
        val x = button.centerX
        val y = button.centerY
        var hint = ""
        if ((x < screen.width / 3.0 || x > screen.width * 2.0 / 3.0) &&
            (y < screen.height / 3.0 || y > screen.height * 2.0 / 3.0)
        ) {
            val vert = if (y < screen.height / 2.0) "top" else "bottom"
            val horiz = if (x < screen.width / 2.0) "left" else "right"
            hint = " [$vert $horiz]"
        }
        val id = button.identifier
        if (id.length <= 48 &&
            id.lowercase().endsWith("button") &&
            !id.equals(button.label, ignoreCase = true) &&
            id.all { it.code < 128 && (it.isLetter() || it in "._-") }
        ) {
            hint += " id:$id"
        }
        return hint
    }

    private fun quotedName(element: ScreenElement): String {
        val name = if (element.label.isNotEmpty()) element.label else element.identifier
        if (name.isEmpty()) return ""
        val escaped = name.replace("\"", "\\\"").replace("\n", " ")
        return " \"$escaped\""
    }

    private fun intStr(value: Double): String = if (value.isFinite()) value.roundToInt().toString() else "0"
}
