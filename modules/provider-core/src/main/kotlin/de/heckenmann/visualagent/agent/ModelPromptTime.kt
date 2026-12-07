package de.heckenmann.visualagent.agent

import java.time.Clock
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Supplies runtime time as model-only system context, never as part of the stored transcript. */
class ModelPromptTime(
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    /** Capture once before dispatch so retries and follow-up rounds retain the same time. */
    fun capture(request: ChatRequestContext): ChatRequestContext =
        if (request.modelPromptTime == null) request.copy(modelPromptTime = now()) else request

    /** Add the time instruction at the transport boundary, before prompt budgeting. */
    fun messages(request: ChatRequestContext): List<Message> {
        val contextSize = request.messages.takeWhile { it.role == "system" }.size
        // Some transports map the first system message to a dedicated top-level field.
        return request.messages.take(contextSize) +
            Message(role = "system", content = systemInstruction(request)) +
            request.messages.drop(contextSize)
    }

    /** Render the captured time or supply fresh system context for image-only prompts. */
    fun systemInstruction(request: ChatRequestContext? = null): String = instruction(request?.modelPromptTime ?: now())

    private fun now(): OffsetDateTime = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)

    private fun instruction(time: OffsetDateTime): String {
        val formatted = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time)
        val explicitOffset = if (formatted.endsWith('Z')) formatted.dropLast(1) + "+00:00" else formatted
        return "Current date and time: $explicitOffset"
    }
}
