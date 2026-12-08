package de.heckenmann.visualagent.model

import kotlinx.serialization.Serializable

/** Provider-neutral model features used for explicit, independently configurable agent work. */
@Serializable
enum class ModelCapability {
    CHAT,
    VISION,
    AUDIO_INPUT,
    AUDIO_OUTPUT,
    IMAGE_GENERATION,
    EMBEDDING,
    TOOLS,
    ;

    companion object {
        /** Normalizes provider-reported capability strings without dropping unknown metadata. */
        fun fromProviderValue(raw: String): ModelCapability? = entries.firstOrNull { it.name.lowercase() == capabilityKey(raw) }
    }
}
