package com.ai.assistance.operit.api.chat.llmprovider

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class ResponsesRequestCopyTest {
    @Test
    fun reusesMediaStringAndIsolatesMutableRequestContainers() {
        val adapters = listOf(
            OpenAIResponsesPayloadAdapter::toResponsesRequest,
            DeepseekResponsesPayloadAdapter::toResponsesRequest,
        )
        val image = "data:image/png;base64," + "QUJD".repeat(128)
        for (convert in adapters) {
            val required = JSONArray().put("query")
            val parameters = JSONObject().put("type", "object").put("required", required)
            val function = JSONObject().put("name", "lookup").put("parameters", parameters)
            val tools = JSONArray().put(JSONObject().put("type", "function").put("function", function))
            val imagePart = JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", image))
            val messages = JSONArray().put(
                JSONObject().put("role", "user").put("content", JSONArray().put(imagePart)),
            )
            val format = JSONObject().put("type", "json_schema").put("schema", parameters)
            val text = JSONObject().put("verbosity", "low")
            val reasoning = JSONObject().put("summary", "auto")
            val request = JSONObject()
                .put("messages", messages)
                .put("tools", tools)
                .put("response_format", format)
                .put("text", text)
                .put("reasoning_effort", "medium")
                .put("reasoning", reasoning)
            val original = request.toString()

            val converted = convert(request)

            val inputPart = converted.getJSONArray("input").getJSONObject(0)
                .getJSONArray("content").getJSONObject(0)
            assertEquals("input_image", inputPart.getString("type"))
            assertSame(image, inputPart.getString("image_url"))
            assertEquals("medium", converted.getJSONObject("reasoning").getString("effort"))
            assertFalse(converted.has("messages"))
            converted.getJSONObject("text").getJSONObject("format").getJSONObject("schema")
                .getJSONArray("required").put("new_field")
            converted.getJSONArray("tools").getJSONObject(0).getJSONObject("parameters")
                .getJSONArray("required").put("new_parameter")
            converted.getJSONObject("reasoning").put("summary", "detailed")
            assertEquals(original, request.toString())
        }
    }
}
