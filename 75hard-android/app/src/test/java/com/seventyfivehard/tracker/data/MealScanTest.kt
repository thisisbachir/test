package com.seventyfivehard.tracker.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MealScanTest {
    @Test fun parsesAReplyWrappedInCodeFences() {
        val reply = """
            Here is the estimate:
            ```json
            {"items":[
              {"name":"Steamed rice (米饭)","grams":200,"kcal":232,"protein_g":5.2,"carbs_g":51.8,"fat_g":0.6},
              {"name":"Kung pao chicken (宫保鸡丁)","grams":"250 g","kcal":"400","protein_g":32,"carbs_g":20,"fat_g":22},
              {"name":"","grams":10,"kcal":5},
              {"name":"Ghost item","grams":0,"kcal":100}
            ],"confidence":0.6,"note":"Oil estimated"}
            ```
        """.trimIndent()
        val r = MealScan.parseReply(reply)
        assertEquals(2, r.items.size)
        assertEquals("Kung pao chicken (宫保鸡丁)", r.items[1].name)
        assertEquals(250.0, r.items[1].grams, 0.0)
        assertEquals(400.0, r.items[1].total.kcal, 0.0) // within 25% of the macros (406), so the stated 400 stays
        assertEquals(0.6, r.confidence!!, 0.0)
        assertEquals("Oil estimated", r.note)
    }

    @Test fun guardFixesCaloriesThatDontMatchMacros() {
        val r = MealScan.parseReply("""{"items":[{"name":"Fried rice","grams":300,"kcal":150,"protein_g":15,"carbs_g":80,"fat_g":20}]}""")
        assertEquals(15 * 4 + 80 * 4 + 20 * 9.0, r.items.single().total.kcal, 0.001)
        assertNull(r.confidence)
    }

    @Test fun garbageIsAClearError() {
        try {
            MealScan.parseReply("Sorry, I can't help with that.")
            fail()
        } catch (e: ScanException) {
            assertTrue(e.message!!.contains("didn't return"))
        }
    }

    @Test fun requestIsOpenAiChatFormatWithAnImage() {
        val body = Json.parseToJsonElement(MealScan.requestBody("google/gemini-2.5-flash", "noodles", byteArrayOf(1, 2, 3))).jsonObject
        assertEquals("google/gemini-2.5-flash", body["model"]!!.jsonPrimitive.content)
        val user = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertTrue(user[0].jsonObject["text"]!!.jsonPrimitive.content.contains("noodles"))
        assertEquals("data:image/jpeg;base64,AQID", user[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        val textOnly = Json.parseToJsonElement(MealScan.requestBody("m", "two eggs", null)).jsonObject
        assertEquals(1, textOnly["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray.size)
    }

    @Test fun httpErrorsArePlain() {
        assertTrue(MealScan.httpError(401, "").startsWith("OpenRouter didn't accept the key"))
        val withDetail = MealScan.httpError(400, """{"error":{"message":"foo/bar is not a valid model ID","code":400}}""")
        assertTrue(withDetail.contains("foo/bar is not a valid model ID"))
    }

    @Test fun noInputIsRejectedBeforeAnyNetwork() {
        try {
            MealScan.scan("key", "m", " ", null)
            fail()
        } catch (e: ScanException) {
            assertTrue(e.message!!.contains("photo"))
        }
    }
}
