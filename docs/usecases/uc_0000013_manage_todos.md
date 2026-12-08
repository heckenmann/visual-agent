# UC-0000013: Manage Todos

## Goal

Lifecycle corrections in issues #451 and #457 make persisted snapshots authoritative. Every edit or completion checks its expected execution state in the same serialized database transaction as the write. Failed or stale writes emit no success event; deleted rows cannot be recreated by worker updates. Returned todos and event payloads are detached snapshots.

The worker retains the original claimed snapshot through execution and approval. An edit between claim and worker startup invalidates the old instruction. If a completion conflicts with an edit, the latest still-owned in-progress task returns to pending and is queued again, including individually started tasks. Deleted, cancelled, completed, or reassigned tasks are not restarted by that worker.

Todo-panel mutations, agent lookup, and reordering run off the Compose UI dispatcher. One composition-owned queue serializes actions, coalesces duplicate pending clicks, and reports failures without dismissing an unsuccessful editor. No new dependency is required: existing coroutine dispatchers and mutexes implement this UI boundary, while Spring Data R2DBC implements the persistence guarantee.

Let users create, update, complete, delete, and inspect task todos that are also available to the agent context.

## Primary Actor

Desktop user.

## Preconditions

- Todo persistence is available.
- Todo panel or todo tools are enabled.

## Main Flow

1. The user opens the todo panel.
2. The user creates a todo. New todos are appended at the end of the list.
3. The user sees all todos in their persisted order; the panel does not filter them by status.
4. The user drags a todo by its drag handle to reorder the list. The first pending todo is the next one to process.
5. The user starts all unfinished todos or stops all pending and in-progress todos with the panel actions.
6. The user starts or stops an individual todo from its row. Starting a cancelled todo resets it to `PENDING`; stopping a todo changes it to `CANCELLED`, cancels its worker cooperatively, and immediately releases its assigned agent.
7. The user changes status, assignment, and description from the edit dialog. The
   complete edit is submitted as one atomic todo mutation.
8. For delete actions, the UI shows an internal confirmation modal before removing the todo.
9. The todo manager validates and records the change once; a no-op does not write or
   allocate a new activity sequence.
10. The todo store persists the authoritative state ordered by `position`.
    Reorder events refresh the complete panel list because moving one todo also
    changes the positions of other todos. Ordinary single-todo updates remain
    visible immediately from their event payloads.
11. Agent prompts and tools read current todo summaries from persistence.
12. When an autonomous todo reaches `COMPLETED` or `CANCELLED`, the main agent receives a request-local user instruction to review the persisted status notification.
13. The main agent removes a terminal todo once its history and result are no longer needed, or after its result has been incorporated into the final answer, unless the user requested that it be retained.

## Result

Todos stay synchronized between UI, database, and agent context.

## Tool Calls

- Omitted `action` defaults to `list`. The shared generator derives the schema for actions and inputs from the annotated Todo input contract; Tool Help and the manual share the detailed contract guidance.

- `todos`: manage persisted todo state when the action is initiated by a model call, including the `reorder` action. `add` requires `description` and `assignedAgentId`; a newly created todo is queued for execution. Reusing an existing todo never queues it again.

## Code Entry Points

- `de.heckenmann.visualagent.todo.TodoManager`
- `de.heckenmann.visualagent.ui.todo.TodoPanel`
- `de.heckenmann.visualagent.ui.modal.composeModalHost`
- `de.heckenmann.visualagent.agent.tools.TodosTool`
- `de.heckenmann.visualagent.knowledge.TodoStore`

## Acceptance Criteria

- Todo changes survive restart.
- Main-agent context includes authoritative todo counters.
- UI and tool calls reflect the same persisted state.
- UI delete actions require internal modal confirmation.
- The panel provides start-all and stop-all controls for unfinished todos.
- Each todo row provides start and stop controls with status-appropriate enablement.
- An in-progress todo row expands with an animated one-line LLM response preview. Supported streaming models move newer text in from the right and older text out to the left; providers without streaming support use the complete-response fallback.
- Each streamed response delta is queued and applied in order by one UI collector, so partial text appears before the provider finishes instead of being deferred behind a separate UI task per delta.
- The animated working indicator is vertically centered with the one-line streaming response.
- The streaming response preview is visible only while the todo is `IN_PROGRESS` and disappears when execution reaches a terminal status.
- The one-line preview measures the available text width, keeps the newest response suffix visible at the right edge, and recalculates that suffix when the user resizes the Todo panel.
- Start and stop actions never change or restart todos that are already `COMPLETED`.
- Stopping a todo releases its agent assignment as part of the stop operation; late cleanup from the cancelled processor cannot clear a newer todo assignment.
- Todos can be reordered by dragging the row drag handle. Only the handle shows a move cursor, not the surrounding Todo content.
- A combined edit emits one persisted state transition and one todo change event.
- Terminal review is triggered only after a real non-terminal to terminal transition;
  later metadata edits do not retrigger it.
- The first pending todo is visually highlighted as the next task.
- Tool-created todos are queued automatically and claimed in persisted position order when their assigned agent and a parallel execution slot are available.
- Status is edited in the todo editor through a bounded dropdown choice, not free text.
- The `todos` tool supports a `reorder` action to change which task is next.
- A reorder initiated by either the panel or the `todos` tool updates the full
  displayed order and highlights the first pending todo in the persisted order.
- Sub-agents can read todo state and stored results, but only the main agent and orchestrator can change todo lifecycle state.
- Autonomous terminal-status reviews always end with an explicit user instruction accepted by every configured provider.
- Terminal todos are cleaned up after their history and result are no longer needed or have been incorporated into the final answer, unless they remain useful for follow-up, reporting, or a user-requested record.

### Reactor-native server execution (#375)

The coordinator consumes conflated Reactor pickup signals and owns each execution subscription.
Workers, background-tool continuations, capacity permits, pause gates, decomposition, review,
and retry timers compose `Mono`/`Flux` without a coroutine bridge. Cancellation disposes provider
subscriptions and uses `Mono.usingWhen` for ownership-checked cleanup. Completion and recovery
retain the original conditional H2 snapshot and use native reactive store transitions.

The existing imperative candidate-selection/claim/deletion critical section and synchronous
conversation/agent persistence callbacks form explicit blocking lifecycle boundaries on Reactor's
standard bounded-elastic scheduler. They preserve the lifecycle-to-persistence lock order; provider
calls and R2DBC conditional mutations are not blocked or converted to coroutine publishers.
Compose action queues continue to use coroutines at the presentation boundary.

`verifyAutonomousReactorContracts` rejects coroutine imports, suspend contracts, and blocking
publisher waits in the autonomous execution chain and its worker/scheduler/gate implementations.

Cleanup keeps the old execution token registered across its asynchronous snapshot read.
It rechecks that token under the shared lifecycle lock immediately before releasing or
persisting the agent. A newer claim taking ownership during the read makes the old cleanup
inert. Conditional requeue still uses the captured database snapshot and cannot reset a
newer execution.

## Task-contract integration

Optional persisted task contracts, capability routing, scoped execution and evidence-backed acceptance are specified in [UC-0000149](uc_0000149_execute_task_contracts.md). Legacy description-only tasks retain their existing behavior. Contracted tasks carry the immutable revision through worker/reviewer requests and durable attempt records; editing scope invalidates stale completion. Existing Todo/Conversation details distinguish attempts, unchecked evidence and accepted output. No implicit agent creation or dependency scheduling is added.
