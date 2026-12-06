package com.ai.assistance.operit.core.tools.javascript

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsIpcResultPayloadTest {
    @Test
    fun wrapsDecodedJsonObjectAsValue() {
        val raw = """{"success":true,"data":[1,2]}"""

        val result = JSONObject(buildJsIpcResultPayload(raw))

        assertTrue(result.getBoolean("success"))
        assertEquals(2, result.getJSONObject("value").getJSONArray("data").getInt(1))
    }

    @Test
    fun reportsNonEmptyFailureMessageWithOriginalBooleanCoercion() {
        val raw = """{"success":"FALSE","message":"  denied  ","data":{"details":1}}"""

        val result = JSONObject(buildJsIpcResultPayload(raw))

        assertFalse(result.getBoolean("success"))
        assertEquals("denied", result.getString("message"))
        assertFalse(result.has("data"))
        assertFalse(result.has("value"))
    }

    @Test
    fun failureObjectWithBlankOrAbsentMessageRemainsAValue() {
        val samples = listOf(
            """{"success":false,"message":"  ","data":7}""",
            """{"success":false,"data":7}""",
        )
        for (raw in samples) {
            val result = JSONObject(buildJsIpcResultPayload(raw))

            assertTrue(result.getBoolean("success"))
            assertFalse(result.getJSONObject("value").getBoolean("success"))
            assertEquals(7, result.getJSONObject("value").getInt("data"))
        }
    }

    @Test
    fun preservesJsonPrimitivesArraysAndNull() {
        val array = JSONObject(buildJsIpcResultPayload("[1,2]"))
        assertEquals(2, array.getJSONArray("value").length())
        val number = JSONObject(buildJsIpcResultPayload("7"))
        assertEquals(7, number.getInt("value"))
        val string = JSONObject(buildJsIpcResultPayload("\"text\""))
        assertEquals("text", string.getString("value"))
        for (raw in listOf("  ", "null", null)) {
            val result = JSONObject(buildJsIpcResultPayload(raw))
            assertTrue(result.getBoolean("success"))
            assertTrue(result.has("value"))
            assertTrue(result.isNull("value"))
        }
    }

    @Test
    fun preservesNonStringEngineResultClassification() {
        val native = JSONObject().put("success", false).put("message", "  error  ")
        val failure = JSONObject(buildJsIpcResultPayload(native))
        assertFalse(failure.getBoolean("success"))
        assertEquals("error", failure.getString("message"))

        val success = JSONObject(buildJsIpcResultPayload(true))
        assertTrue(success.getBoolean("success"))
        assertTrue(success.getBoolean("value"))
    }

    @Test
    fun malformedJsonSignalsErrorToTheIpcCaller() {
        assertThrows(JSONException::class.java) { buildJsIpcResultPayload("{") }
    }
}
