package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class AnnotatedToolInputTest {
    @Test
    fun `contract annotations drive schema choices defaults and required fields`() {
        val contract = AnnotatedToolInput(Input::class.java)
        val schema = Json.parseToJsonElement(contract.schema).jsonObject
        val properties = schema.getValue("properties").jsonObject
        val action = properties.getValue("action").jsonObject
        assertEquals(setOf("inspect", "list"), contract.choices("action"))
        val choices = action.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(contract.choices("action"), choices.toSet())
        assertEquals(contract.default("action"), action.getValue("default").jsonPrimitive.content)
        assertFalse(properties.containsKey("internal"))
        val count = properties.getValue("count").jsonObject
        assertEquals(listOf("integer", "null"), count.getValue("type").jsonArray.map { it.jsonPrimitive.content })
        assertFalse(count.getValue("default").jsonPrimitive.isString)
        val mode = properties.getValue("mode").jsonObject
        assertEquals(JsonNull, mode.getValue("enum").jsonArray.last())
        assertEquals("", mode.getValue("default").jsonPrimitive.content)
        assertEquals(listOf("name"), schema.getValue("required").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `typed enum values are available in schemas and runtime lookups`() {
        val contract = AnnotatedToolInput(EnumInput::class.java)
        val schema = Json.parseToJsonElement(contract.schema).jsonObject
        val properties = schema.getValue("properties").jsonObject
        val mode = properties.getValue("mode").jsonObject
        assertEquals(setOf("ONE", "TWO"), contract.choices("mode"))
        assertEquals(JsonNull, mode.getValue("enum").jsonArray.last())
        assertEquals("ONE", mode.getValue("default").jsonPrimitive.content)
    }

    private enum class InputMode {
        ONE,
        TWO,
    }

    @ToolInputContract
    private class EnumInput(
        @ToolInputField(nullable = true, defaultValue = "ONE")
        val mode: InputMode?,
    )

    @Test
    fun `a default outside the declared values fails fast`() {
        assertFailsWith<IllegalArgumentException> { AnnotatedToolInput(InvalidInput::class.java) }
    }

    @Test
    fun `a deliberately empty input uses the same object contract`() {
        val schema = Json.parseToJsonElement(AnnotatedToolInput(EmptyInput::class.java).schema).jsonObject
        assertEquals("object", schema.getValue("type").jsonPrimitive.content)
        assertEquals(emptySet(), schema.getValue("properties").jsonObject.keys)
        assertFailsWith<IllegalArgumentException> { AnnotatedToolInput(String::class.java) }
    }

    @ToolInputContract
    private class EmptyInput

    @ToolInputContract
    private class Input(
        @ToolInputField(choices = ["inspect", "list"], defaultValue = "list")
        val action: String?,
        @ToolInputField(nullable = true, defaultValue = "2")
        val count: Int?,
        @ToolInputField(nullable = true, choices = ["", "auto"], defaultValue = "")
        val mode: String?,
        @ToolInputField(required = true)
        val name: String,
        val internal: String,
    )

    @ToolInputContract
    private class InvalidInput(
        @ToolInputField(choices = ["inspect"], defaultValue = "list")
        val action: String?,
    )
}
