package com.hghubx.studio.platform

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

private val kmpJsonParser = Json {
    isLenient = true
    ignoreUnknownKeys = true
}

/**
 * Pure Kotlin Multiplatform drop-in replacement for org.json.JSONObject,
 * backed by kotlinx.serialization.json so Android, Windows, macOS, and iOS share identical JSON parsing.
 */
class JSONObject {
    private val map = LinkedHashMap<String, Any?>()

    constructor()

    constructor(rawJson: String) {
        val elem = kmpJsonParser.parseToJsonElement(rawJson)
        if (elem !is JsonObject) {
            throw IllegalArgumentException("Expected JSON object")
        }
        elem.forEach { (k, v) ->
            map[k] = fromJsonElement(v)
        }
    }

    internal constructor(obj: JsonObject) {
        obj.forEach { (k, v) ->
            map[k] = fromJsonElement(v)
        }
    }

    fun length(): Int = map.size

    fun has(key: String): Boolean = map.containsKey(key)

    fun isNull(key: String): Boolean {
        if (!map.containsKey(key)) return true
        val v = map[key]
        return v == null || v === NULL
    }

    fun keys(): Iterator<String> = map.keys.iterator()

    fun opt(key: String): Any? {
        val v = map[key]
        return if (v === NULL) null else v
    }

    fun get(key: String): Any {
        if (!map.containsKey(key)) throw NoSuchElementException("No value for $key")
        return map[key] ?: NULL
    }

    fun getString(key: String): String {
        val v = opt(key) ?: throw NoSuchElementException("No value for $key")
        return v.toString()
    }

    fun optString(key: String, fallback: String = ""): String {
        val v = opt(key) ?: return fallback
        return v.toString()
    }

    fun optInt(key: String, fallback: Int = 0): Int {
        return when (val v = opt(key)) {
            is Int -> v
            is Long -> v.toInt()
            is Double -> v.toInt()
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull() ?: v.trim().toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    fun optBoolean(key: String, fallback: Boolean = false): Boolean {
        return when (val v = opt(key)) {
            is Boolean -> v
            is String -> when {
                v.equals("true", ignoreCase = true) -> true
                v.equals("false", ignoreCase = true) -> false
                else -> fallback
            }
            else -> fallback
        }
    }

    fun optJSONObject(key: String): JSONObject? = opt(key) as? JSONObject

    fun optJSONArray(key: String): JSONArray? = opt(key) as? JSONArray

    fun put(key: String, value: Any?): JSONObject {
        if (value == null) {
            map.remove(key)
        } else {
            map[key] = value
        }
        return this
    }

    internal fun toJsonElement(): JsonObject {
        val entries = LinkedHashMap<String, JsonElement>(map.size)
        map.forEach { (k, v) ->
            entries[k] = toJsonElementValue(v)
        }
        return JsonObject(entries)
    }

    override fun toString(): String = toJsonElement().toString()

    companion object {
        val NULL: Any = object {
            override fun toString(): String = "null"
        }
    }
}

/**
 * Pure Kotlin Multiplatform drop-in replacement for org.json.JSONArray.
 */
class JSONArray {
    private val list = ArrayList<Any?>()

    constructor()

    constructor(rawJson: String) {
        val elem = kmpJsonParser.parseToJsonElement(rawJson)
        if (elem !is JsonArray) {
            throw IllegalArgumentException("Expected JSON array")
        }
        elem.forEach { v ->
            list.add(fromJsonElement(v))
        }
    }

    internal constructor(arr: JsonArray) {
        arr.forEach { v ->
            list.add(fromJsonElement(v))
        }
    }

    fun length(): Int = list.size

    fun opt(index: Int): Any? {
        if (index < 0 || index >= list.size) return null
        val v = list[index]
        return if (v === JSONObject.NULL) null else v
    }

    fun get(index: Int): Any {
        if (index < 0 || index >= list.size) throw IndexOutOfBoundsException("Index $index out of range")
        return list[index] ?: JSONObject.NULL
    }

    fun getString(index: Int): String {
        val v = opt(index) ?: throw IllegalArgumentException("Null at index $index")
        return v.toString()
    }

    fun optString(index: Int, fallback: String = ""): String {
        val v = opt(index) ?: return fallback
        return v.toString()
    }

    fun optInt(index: Int, fallback: Int = 0): Int {
        return when (val v = opt(index)) {
            is Int -> v
            is Long -> v.toInt()
            is Double -> v.toInt()
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull() ?: v.trim().toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    fun optJSONObject(index: Int): JSONObject? = opt(index) as? JSONObject

    fun optJSONArray(index: Int): JSONArray? = opt(index) as? JSONArray

    fun put(value: Any?): JSONArray {
        list.add(value ?: JSONObject.NULL)
        return this
    }

    internal fun toJsonElement(): JsonArray {
        return JsonArray(list.map { toJsonElementValue(it) })
    }

    override fun toString(): String = toJsonElement().toString()
}

private fun fromJsonElement(el: JsonElement): Any? = when (el) {
    is JsonNull -> JSONObject.NULL
    is JsonObject -> JSONObject(el)
    is JsonArray -> JSONArray(el)
    is JsonPrimitive -> {
        if (el.isString) {
            el.content
        } else {
            el.booleanOrNull
                ?: el.intOrNull
                ?: el.longOrNull
                ?: el.doubleOrNull
                ?: el.content
        }
    }
}

private fun toJsonElementValue(v: Any?): JsonElement = when (v) {
    null, JSONObject.NULL -> JsonNull
    is JsonElement -> v
    is JSONObject -> v.toJsonElement()
    is JSONArray -> v.toJsonElement()
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is String -> JsonPrimitive(v)
    else -> JsonPrimitive(v.toString())
}
