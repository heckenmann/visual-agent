package de.heckenmann.visualagent.desktop

/** Prevents a legacy remote selection from being silently replaced by the local workspace. */
internal class DesktopLegacyProfileGate(
    private val bookmarks: DesktopServerBookmarkStore,
) {
    /** Inspects the selected profile without contacting its former server. */
    fun inspect(remoteEndpoint: String?): LegacyProfileDecision {
        if (!remoteEndpoint.isNullOrBlank()) {
            return LegacyProfileDecision.Blocked(
                "The remote endpoint setting is no longer supported. Remove it and restart Visual Agent.",
            )
        }
        return when (val loaded = bookmarks.load()) {
            is DesktopServerBookmarkLoadResult.Loaded ->
                if (loaded.state.lastSelectedVisualAgentServerId == LOCAL_SERVER_ID) {
                    LegacyProfileDecision.Local
                } else {
                    LegacyProfileDecision.ConfirmLocal(loaded.state)
                }
            is DesktopServerBookmarkLoadResult.Invalid -> LegacyProfileDecision.Blocked(loaded.message)
        }
    }

    /** Changes only the selected profile after explicit confirmation; keeps all saved endpoints. */
    fun selectLocal(confirmation: LegacyProfileDecision.ConfirmLocal) {
        val current = bookmarks.load()
        check(current == DesktopServerBookmarkLoadResult.Loaded(confirmation.state)) {
            "Saved server bookmarks changed while confirmation was open"
        }
        bookmarks.save(confirmation.state.copy(lastSelectedVisualAgentServerId = LOCAL_SERVER_ID))
    }
}

/** Outcomes of checking legacy desktop configuration before local runtime startup. */
internal sealed interface LegacyProfileDecision {
    /** The default local workspace may start. */
    data object Local : LegacyProfileDecision

    /** The remote selection is retained until the user expressly chooses the local workspace. */
    data class ConfirmLocal(
        val state: DesktopServerBookmarkState,
    ) : LegacyProfileDecision

    /** The workspace must not start with the current configuration. */
    data class Blocked(
        val message: String,
    ) : LegacyProfileDecision
}
