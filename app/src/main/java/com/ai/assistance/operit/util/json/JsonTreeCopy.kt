package com.ai.assistance.operit.util.json

import org.json.JSONArray
import org.json.JSONObject

/** 递归复制 JSON 容器，复用字符串等不可变标量。 */
internal fun copyJsonObject(source: JSONObject): JSONObject {
    val copy = JSONObject()
    val keys = source.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        copy.put(key, copyJsonValue(source.get(key)))
    }
    return copy
}

private fun copyJsonValue(value: Any): Any = when (value) {
    is JSONObject -> copyJsonObject(value)
    is JSONArray -> JSONArray().also { copy ->
        for (index in 0 until value.length()) {
            copy.put(copyJsonValue(value.opt(index) ?: JSONObject.NULL))
        }
    }
    else -> value
}
