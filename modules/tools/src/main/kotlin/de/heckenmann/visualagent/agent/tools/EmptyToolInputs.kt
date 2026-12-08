package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolInputAdditionalProperties
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract

internal val emptyOpenToolInput = AnnotatedToolInput(EmptyOpenToolInput::class.java)
internal val emptyClosedToolInput = AnnotatedToolInput(EmptyClosedToolInput::class.java)

@ToolInputContract(additionalProperties = ToolInputAdditionalProperties.ALLOW)
private class EmptyOpenToolInput

@ToolInputContract(additionalProperties = ToolInputAdditionalProperties.DENY)
private class EmptyClosedToolInput
