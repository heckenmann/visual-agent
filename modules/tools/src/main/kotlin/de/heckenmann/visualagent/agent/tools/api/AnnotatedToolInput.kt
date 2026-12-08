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
public annotation class ToolInputContract(
    val additionalProperties: ToolInputAdditionalProperties = ToolInputAdditionalProperties.UNSPECIFIED,
    val anyRequired: Array<ToolInputRequiredGroup> = [],
)

/** Selects whether the schema explicitly allows or forbids undeclared fields. */
public enum class ToolInputAdditionalProperties {
    UNSPECIFIED,
    ALLOW,
    DENY,
}

/** One alternative required-field set for a contract. */
public annotation class ToolInputRequiredGroup(
    vararg val fields: String,
)

/** Marks the fields that form a model-facing input contract. */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
public annotation class ToolInputField(
    val description: String = "",
    val choices: Array<String> = [],
    val defaultValue: String = NO_DEFAULT,
    val required: Boolean = false,
    val nullable: Boolean = false,
    val minimum: String = "",
    val maximum: String = "",
    val minLength: Int = -1,
    val maxLength: Int = -1,
    val minItems: Int = -1,
    val maxItems: Int = -1,
    val itemMinLength: Int = -1,
    val itemMaxLength: Int = -1,
    val format: String = "",
)

/** Renders a portable schema from a tool's annotated input class, without reading field values. */
public class AnnotatedToolInput(
    private val inputClass: Class<*>,
) {
    private val fields = inputClass.inputFields()

    /** Generated provider-neutral object schema shared by discovery and tool help. */
    public val schema: String = objectSchema(inputClass, fields).toString()

    /** Returns the allowed string values declared for a field. */
    public fun choices(field: String): Set<String> {
        val (declaration, metadata) = fields.getValue(field)
        return when {
            declaration.type.isEnum -> enumNames(declaration.type).toSet()
            declaration.type == String::class.java -> metadata.choices.toSet()
            else -> emptySet()
        }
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

private fun objectSchema(
    inputClass: Class<*>,
    fields: Map<String, Pair<Field, ToolInputField>>,
): JsonObject =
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
        val contract = inputClass.getAnnotation(ToolInputContract::class.java)
        when (contract.additionalProperties) {
            ToolInputAdditionalProperties.ALLOW -> put("additionalProperties", JsonPrimitive(true))
            ToolInputAdditionalProperties.DENY -> put("additionalProperties", JsonPrimitive(false))
            ToolInputAdditionalProperties.UNSPECIFIED -> Unit
        }
        if (contract.anyRequired.isNotEmpty()) {
            val alternatives =
                contract.anyRequired.map { group ->
                    require(group.fields.isNotEmpty() && group.fields.all(fields::containsKey))
                    buildJsonObject { put("required", JsonArray(group.fields.map(::JsonPrimitive))) }
                }
            put("anyOf", JsonArray(alternatives))
        }
    }

private fun fieldSchema(
    type: Type,
    metadata: ToolInputField,
): JsonObject =
    buildJsonObject {
        val shape = typeSchema(type, metadata)
        shape.forEach { (key, value) -> put(key, value) }
        val kind = (shape.getValue("type") as JsonPrimitive).content
        if (metadata.nullable) {
            put("type", JsonArray(listOf(JsonPrimitive(kind), JsonPrimitive("null"))))
        }
        if (metadata.description.isNotBlank()) put("description", JsonPrimitive(metadata.description))
        val values =
            if (metadata.choices.isNotEmpty()) {
                require(kind == "string" || kind == "boolean")
                require("enum" !in shape && metadata.choices.distinct().size == metadata.choices.size)
                metadata.choices.map { defaultPrimitive(kind, it) }
            } else {
                shape["enum"] as? JsonArray
            }
        if (values != null) {
            put("enum", JsonArray(if (metadata.nullable) values + JsonNull else values))
        }
        if (metadata.defaultValue != NO_DEFAULT) {
            val value = defaultPrimitive(kind, metadata.defaultValue)
            require(values == null || value in values)
            put("default", value)
        }
        if (metadata.minimum.isNotEmpty() || metadata.maximum.isNotEmpty()) {
            require(kind == "integer" || kind == "number")
            if (metadata.minimum.isNotEmpty()) put("minimum", defaultPrimitive(kind, metadata.minimum))
            if (metadata.maximum.isNotEmpty()) put("maximum", defaultPrimitive(kind, metadata.maximum))
        }
        if (metadata.minLength >= 0 || metadata.maxLength >= 0 || metadata.format.isNotEmpty()) {
            require(kind == "string")
            if (metadata.minLength >= 0) put("minLength", JsonPrimitive(metadata.minLength))
            if (metadata.maxLength >= 0) put("maxLength", JsonPrimitive(metadata.maxLength))
            if (metadata.format.isNotEmpty()) put("format", JsonPrimitive(metadata.format))
        }
        if (metadata.minItems >= 0 || metadata.maxItems >= 0) {
            require(kind == "array")
            if (metadata.minItems >= 0) put("minItems", JsonPrimitive(metadata.minItems))
            if (metadata.maxItems >= 0) put("maxItems", JsonPrimitive(metadata.maxItems))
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

private fun typeSchema(
    type: Type,
    metadata: ToolInputField? = null,
): JsonObject {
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
            is Class<*> ->
                return if (type.isEnum) {
                    buildJsonObject {
                        put("type", JsonPrimitive("string"))
                        val values = enumNames(type).map(::JsonPrimitive)
                        put("enum", JsonArray(values))
                    }
                } else {
                    objectSchema(type, type.inputFields())
                }
            else -> error("Unsupported tool input type: $type")
        }
    return buildJsonObject {
        put("type", JsonPrimitive(kind))
        if (type is ParameterizedType) {
            val item = typeSchema(type.actualTypeArguments.single())
            val minLength = metadata?.itemMinLength ?: -1
            val maxLength = metadata?.itemMaxLength ?: -1
            put(
                "items",
                if (minLength >= 0 || maxLength >= 0) {
                    require(item["type"] == JsonPrimitive("string"))
                    buildJsonObject {
                        item.forEach { (key, value) -> put(key, value) }
                        if (minLength >= 0) put("minLength", JsonPrimitive(minLength))
                        if (maxLength >= 0) put("maxLength", JsonPrimitive(maxLength))
                    }
                } else {
                    item
                },
            )
        }
    }
}

private fun enumNames(type: Class<*>): List<String> = type.enumConstants.map { (it as Enum<*>).name }
