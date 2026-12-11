# UC-0000006: Resume Interrupted Conversation

## Goal

Restore visible conversation history after interruption without automatically
contacting a provider or replaying model, tool, or task work.

## Primary Actor

Desktop user.

## Preconditions

- A previous conversation request was interrupted before normal completion.
- The existing local profile contains its persisted conversation data.

## Main Flow

1. The application opens and loads persisted conversation history.
2. The previously saved messages remain visible. Merely opening the app does not
   resume or create a model request.
3. The user can explicitly send a new message asking to continue the previous
   conversation, or leave it unchanged.

## Alternatives

- Issue #452 defines todo recovery separately. Orphaned `IN_PROGRESS` todos
  are cancelled with an interruption explanation, without automatically replaying
  side effects. Pending and terminal todos remain unchanged.

## Result

Interrupted conversation context is retained and the user controls when work resumes.

## Tool Calls

- None on startup; subsequent user requests use normal tool permissions.

## Code Entry Points

- `de.heckenmann.visualagent.agent.AgentManager`
- `de.heckenmann.visualagent.agent.conversation.AgentConversationHistoryOps`

## Acceptance Criteria

- Startup restores persisted messages without contacting the provider to resume work.
- Continued work requires a new user request.
- Clearing history still invalidates late results from a cancelled request.
