# UC-0000077: Cancel Main Agent Response

## Goal

Allow the user to interrupt a foreground main-agent request, including streaming or waiting on a model or tool, and keep any partial response in the conversation history.

## Primary Actor

Desktop user.

## Preconditions

- The conversation panel is visible.
- The Conversation panel has a foreground main-agent request in progress.

## Main Flow

1. The user sends a message to the main agent.
2. The conversation panel creates a [CancellationToken] for the request and starts streaming.
3. While streaming, the send button is replaced by a cancel button.
4. The user clicks **Cancel response** or presses **Escape** while the Conversation message input has focus. Escape works with either composer placement.
5. The UI cancels the active token and sends a cancellation request on the desktop conversation stream.
6. The application cancels the provider subscription even while it is waiting for the first chunk or for more output.
7. The application persists any partial assistant text and a cancellation entry before the desktop reloads the history.
8. The in-flight indicator removes the streaming request.

## Result

The user regains control immediately and the conversation keeps whatever the model had generated so far. The unsent draft and queue remain intact, and independent background todos and sub-agents continue.

## Tool Calls

- None.

## Code Entry Points

- `de.heckenmann.visualagent.agent.CancellationToken`
- `de.heckenmann.visualagent.agent.AgentManager.streamMessage`
- `de.heckenmann.visualagent.agent.conversation.AgentManagerConversationOps.streamMessage`
- `de.heckenmann.visualagent.agent.OllamaClient`
- `de.heckenmann.visualagent.agent.openai.OpenAiClient`
- `de.heckenmann.visualagent.agent.ToolCallingLoop`
- `de.heckenmann.visualagent.ui.conversation.ConversationPanel`
- `de.heckenmann.visualagent.ui.conversation.ConversationInputArea`

## Acceptance Criteria

- A cancel button is visible while the main agent is streaming.
- Clicking it or pressing Escape in the focused message input uses the same foreground cancellation path and clears only that request’s indicator.
- Escape outside the composer, or without an active foreground request, does not cancel work. Held Escape does not cancel subsequent requests.
- The IME, focused modal/menu controls, and a visible composer suggestion retain Escape priority. The shortcut does not modify or send the draft.
- The request stops while waiting for the provider, including before its first response.
- The partial assistant message and cancellation entry remain visible in history.
- `./gradlew ktlintCheck check test` passes.
- `jacocoTestCoverageVerification` (≥ 0.80 LINE) continues to pass.
