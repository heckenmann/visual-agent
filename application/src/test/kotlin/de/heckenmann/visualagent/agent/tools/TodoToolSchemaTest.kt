package de.heckenmann.visualagent.agent.tools

import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Covers the advertised action identities and compatibility of the todo schema. */
class TodoToolSchemaTest {
    @Test
    fun `schema describes every action without changing default list calls`() {
        val schema = Json.parseToJsonElement(TodosTool(mockk()).definition.inputSchema).jsonObject
        val properties = schema.getValue("properties").jsonObject
        val action = properties.getValue("action").jsonObject
        assertEquals("list", action.getValue("default").jsonPrimitive.content)
        assertEquals(
            setOf(
                "list",
                "count",
                "add",
                "update",
                "complete",
                "cancel",
                "start",
                "start-all",
                "stop",
                "stop-all",
                "remove",
                "reorder",
                "get-result",
                "get-contract",
                "get-attempts",
            ),
            action
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet(),
        )
        assertTrue(schema["required"]?.jsonArray.orEmpty().none { it.jsonPrimitive.content == "action" })
        assertTrue(
            properties.keys.containsAll(
                setOf("id", "assignedAgentId", "description", "status", "position", "before", "offset", "contract"),
            ),
        )
    }
}
