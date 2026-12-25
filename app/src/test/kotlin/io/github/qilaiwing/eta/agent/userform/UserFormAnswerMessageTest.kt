package io.github.qilaiwing.eta.agent.userform

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFormAnswerMessageTest {
    private val spec = UserFormCodec.parseSpec(
        """
        {
          "title": "出行方案",
          "questions": [
            {
              "id": "route",
              "question": "怎么去？",
              "allow_note": true,
              "options": [
                {"id": "walk", "label": "步行", "description": "适合天气好且时间充裕。"},
                {"id": "bus", "label": "公交", "description": "省力但需等车。"}
              ],
              "recommended_option_id": "bus",
              "recommendation_reason": "距离较远，公交更稳妥。"
            },
            {
              "id": "extra",
              "question": "还有什么想补充？",
              "required": false
            }
          ]
        }
        """.trimIndent(),
    )

    @Test
    fun answerMessageIsCompactStructuredJsonWithOptionMappingOtherAndNote() {
        val message = formatUserFormAnswerMessage(
            requestId = "run-1:call-1",
            spec = spec,
            answers = listOf(
                UserFormAnswer(
                    questionId = "route",
                    selected = listOf("bus"),
                    otherText = "靠窗",
                    note = "八点前到",
                ),
            ),
        )
        val json = JSONObject(message)
        assertEquals("user_form_response", json.getString("type"))
        assertEquals("run-1:call-1", json.getString("request_id"))
        val answers = json.getJSONArray("answers")
        assertEquals(2, answers.length())

        val route = answers.getJSONObject(0)
        assertEquals("route", route.getString("question_id"))
        assertEquals(listOf("bus"), route.getJSONArray("selected").let { selected ->
            List(selected.length()) { selected.getString(it) }
        })
        val routeOptions = route.getJSONArray("selected_options")
        assertEquals(1, routeOptions.length())
        val bus = routeOptions.getJSONObject(0)
        assertEquals("bus", bus.getString("id"))
        assertEquals("B", bus.getString("letter"))
        assertEquals("公交", bus.getString("label"))
        assertEquals("靠窗", route.getString("other_text"))
        assertEquals("八点前到", route.getString("note"))

        // 未回答的题目也保留 question_id 与空答案字段，避免模型臆测缺失内容。
        val extra = answers.getJSONObject(1)
        assertEquals("extra", extra.getString("question_id"))
        assertEquals(0, extra.getJSONArray("selected").length())
        assertEquals(0, extra.getJSONArray("selected_options").length())
        assertTrue(extra.has("other_text"))
        assertTrue(extra.isNull("other_text"))
        assertTrue(extra.has("note"))
        assertTrue(extra.isNull("note"))

        // 不再拼接自然语言标题、题干、描述、推荐理由或“我已回复”摘要。
        assertFalse(message.contains("我已填写"))
        assertFalse(message.contains("出行方案"))
        assertFalse(message.contains("怎么去"))
        assertFalse(message.contains("还有什么想补充"))
        assertFalse(message.contains("推荐"))
        assertFalse(message.contains("距离较远"))
        assertFalse(message.contains("\n"))
        assertTrue("expected compact JSON, got ${message.length} chars", message.length < 500)
    }

    @Test
    fun multiSelectAnswersPreserveSelectedOrderAndOptionLetters() {
        val multiSpec = UserFormCodec.parseSpec(
            """
            {
              "questions": [{
                "id": "style",
                "question": "选择风格",
                "multi_select": true,
                "allow_note": true,
                "options": [
                  {"id": "a", "label": "极简"},
                  {"id": "b", "label": "复古"},
                  {"id": "c", "label": "科技"}
                ]
              }]
            }
            """.trimIndent(),
        )
        val message = formatUserFormAnswerMessage(
            requestId = "run-multi:call",
            spec = multiSpec,
            answers = listOf(
                UserFormAnswer(
                    questionId = "style",
                    selected = listOf("c", "a"),
                    otherText = "自定义",
                    note = "补充",
                ),
            ),
        )
        val answer = JSONObject(message).getJSONArray("answers").getJSONObject(0)
        assertEquals(
            listOf("c", "a"),
            answer.getJSONArray("selected").let { selected ->
                List(selected.length()) { selected.getString(it) }
            },
        )
        val options = answer.getJSONArray("selected_options")
        assertEquals(2, options.length())
        assertEquals("c", options.getJSONObject(0).getString("id"))
        assertEquals("C", options.getJSONObject(0).getString("letter"))
        assertEquals("科技", options.getJSONObject(0).getString("label"))
        assertEquals("a", options.getJSONObject(1).getString("id"))
        assertEquals("A", options.getJSONObject(1).getString("letter"))
        assertEquals("极简", options.getJSONObject(1).getString("label"))
        assertEquals("自定义", answer.getString("other_text"))
        assertEquals("补充", answer.getString("note"))
    }

    @Test
    fun fallbackWithoutSpecStillEmitsStructuredSelectedIdsAndNotes() {
        val message = formatUserFormAnswerMessage(
            requestId = "run-fallback:call",
            spec = null,
            answers = listOf(
                UserFormAnswer("q1", selected = listOf("a"), otherText = "其他", note = "备注内容"),
            ),
        )
        val json = JSONObject(message)
        assertEquals("user_form_response", json.getString("type"))
        assertEquals("run-fallback:call", json.getString("request_id"))
        val answer = json.getJSONArray("answers").getJSONObject(0)
        assertEquals("q1", answer.getString("question_id"))
        assertEquals("a", answer.getJSONArray("selected").getString(0))
        val option = answer.getJSONArray("selected_options").getJSONObject(0)
        assertEquals("a", option.getString("id"))
        assertTrue(option.isNull("letter"))
        assertEquals("a", option.getString("label"))
        assertEquals("其他", answer.getString("other_text"))
        assertEquals("备注内容", answer.getString("note"))
    }
}
