package de.heckenmann.visualagent.agent.tools.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.lang.reflect.Field
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type

private const val NO_DEFAULT = "\u0000"

/** Marks a typed model-facing object, including a deliberately empty input object. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
public annotation class ToolInputContract

/** Marks the fields that form a model-facing input contract. */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
public annotation class ToolInputField(
    val description: String = "",
    val choices: Array<String> = [],
    val defaultValue: String = NO_DEFAULT,
    val required: Boolean = false,
    val nullable: Boolean = false,
)

/** Renders a portable schema from a tool's annotated input class, without reading field values. */
public class AnnotatedToolInput(
    inputClass: Class<*>,
) {
    private val fields = inputClass.inputFields()

    /** Generated provider-neutral object schema shared by discovery and tool help. */
    public val schema: String = objectSchema(fields).toString()

    /** Returns the allowed string values declared for a field. */
    public fun choices(field: String): Set<String> {
        val metadata = fields.getValue(field).second
        return metadata.choices.toSet()
    }

    /** Returns the declared default so the handler can use the same value as the schema. */
    public fun default(field: String): String {
        val value = fields.getValue(field).second.defaultValue
        require(value != NO_DEFAULT) { "Missing default for $field." }
        return value
    }
}

private fun Class<*>.inputFields(): Map<String, Pair<Field, ToolInputField>> {
    require(isAnnotationPresent(ToolInputContract::class.java)) { "Missing @ToolInputContract on $name." }
    return declaredFields
        .mapNotNull { field -> field.getAnnotation(ToolInputField::class.java)?.let { field.name to (field to it) } }
        .toMap()
        .toSortedMap()
}

private fun objectSchema(fields: Map<String, Pair<Field, ToolInputField>>): JsonObject =
    buildJsonObject {
        put("type", JsonPrimitive("object"))
        put(
            "properties",
            buildJsonObject {
                fields.forEach { (name, entry) -> put(name, fieldSchema(entry.first.genericType, entry.second)) }
            },
        )
        val required = fields.filterValues { it.second.required }.keys
        if (required.isNotEmpty()) {
            put("required", JsonArray(required.map(::JsonPrimitive)))
        }
    }

private fun fieldSchema(
    type: Type,
    metadata: ToolInputField,
): JsonObject =
    buildJsonObject {
        val shape = typeSchema(type)
        shape.forEach { (key, value) -> put(key, value) }
        val kind = (shape.getValue("type") as JsonPrimitive).content
        if (metadata.nullable) {
            put("type", JsonArray(listOf(JsonPrimitive(kind), JsonPrimitive("null"))))
        }
        if (metadata.description.isNotBlank()) put("description", JsonPrimitive(metadata.description))
        if (metadata.choices.isNotEmpty()) {
            require(kind == "string" && metadata.choices.distinct().size == metadata.choices.size)
            val values = metadata.choices.map(::JsonPrimitive)
            put("enum", JsonArray(if (metadata.nullable) values + JsonNull else values))
        }
        if (metadata.defaultValue != NO_DEFAULT) {
            require(metadata.choices.isEmpty() || metadata.defaultValue in metadata.choices)
            put("default", defaultPrimitive(kind, metadata.defaultValue))
        }
    }

private fun defaultPrimitive(
    kind: String,
    value: String,
): JsonPrimitive =
    when (kind) {
        "string" -> JsonPrimitive(value)
        "integer" -> JsonPrimitive(value.toLong())
        "number" -> JsonPrimitive(value.toDouble().also { require(it.isFinite()) })
        "boolean" -> JsonPrimitive(value.toBooleanStrict())
        else -> error("Unsupported schema default type: $kind")
    }

private fun typeSchema(type: Type): JsonObject {
    val kind =
        when (type) {
            String::class.java -> "string"
            Int::class.javaObjectType,
            Int::class.javaPrimitiveType,
            Long::class.javaObjectType,
            Long::class.javaPrimitiveType,
            -> "integer"
            Double::class.javaObjectType,
            Double::class.javaPrimitiveType,
            Float::class.javaObjectType,
            Float::class.javaPrimitiveType,
            -> "number"
            Boolean::class.javaObjectType, Boolean::class.javaPrimitiveType -> "boolean"
            JsonObject::class.java -> "object"
            is ParameterizedType -> {
                require(type.rawType == List::class.java) { "Unsupported tool input type: $type" }
                "array"
            }
            is Class<*> -> return objectSchema(type.inputFields())
            else -> error("Unsupported tool input type: $type")
        }
    return buildJsonObject {
        put("type", JsonPrimitive(kind))
        if (type is ParameterizedType) put("items", typeSchema(type.actualTypeArguments.single()))
    }
}
