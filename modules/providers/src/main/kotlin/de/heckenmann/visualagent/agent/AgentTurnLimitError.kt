package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.provider.ProviderUserFacingError
import de.heckenmann.visualagent.agent.provider.ProviderUserFacingException

internal fun agentTurnLimitReached(maxTurns: Int): ProviderUserFacingException =
    ProviderUserFacingException(
        ProviderUserFacingError(
            summary = "Agent turn limit reached",
            detail = "The model used all $maxTurns turns. Continue in a new message or raise Maximum agent turns in Conversation settings.",
            retryable = false,
        ),
    )
