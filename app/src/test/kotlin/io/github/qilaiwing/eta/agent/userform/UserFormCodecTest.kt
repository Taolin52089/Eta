package io.github.qilaiwing.eta.agent.userform

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFormCodecTest {
    @Test
    fun validSpecParsesDefaultsAndNormalizesSelectionBounds() {
        val raw = """
            {
              "title": "  出行偏好  ",
              "description": "帮我选一下",
              "submit_label": "确定",
              "allow_skip": false,
              "future_field": {"ignored": true},
              "questions": [
                {
                  "id": "q1",
                  "header": "交通",
                  "question": "怎么去？",
                  "description": "可选描述",
                  "recommended_option_id": "bus",
                  "recommendation_reason": "距离较远时公交更省力，步行适合顺便活动。",
                  "options": [
                    {"id": "walk", "label": "步行", "description": "近"},
                    {"id": "bus", "label": "公交", "description": "省力，但需等车"}
                  ]
                },
                {
                  "id": "q2",
                  "header": "饮食",
                  "question": "想吃什么？",
                  "multi_select": true,
                  "allow_note": true,
                  "required": false,
                  "min_selections": 1,
                  "max_selections": 2,
                  "options": [
                    {"id": "a", "label": "A"},
                    {"id": "b", "label": "B"},
                    {"id": "c", "label": "C"}
                  ]
                },
                {
                  "id": "q3",
                  "question": "补充说明",
                  "required": false
                }
              ]
            }
        """.trimIndent()

        val spec = UserFormCodec.parseSpec(raw)

        assertEquals("出行偏好", spec.title)
        assertEquals("帮我选一下", spec.description)
        assertEquals("确定", spec.submitLabel)
        assertFalse(spec.allowSkip)
        assertEquals(3, spec.questions.size)

        val first = spec.questions[0]
        assertEquals("交通", first.header)
        assertEquals("可选描述", first.description)
        assertFalse(first.multiSelect)
        assertTrue(first.allowOther)
        assertFalse(first.allowNote)
        assertTrue(first.required)
        assertEquals(0, first.minSelections)
        assertEquals(1, first.maxSelections)
        assertEquals(listOf("步行", "公交"), first.options.map { it.label })
        assertEquals("近", first.options.first().description)
        assertEquals("bus", first.recommendedOptionId)
        assertEquals("距离较远时公交更省力，步行适合顺便活动。", first.recommendationReason)

        val second = spec.questions[1]
        assertTrue(second.multiSelect)
        assertTrue(second.allowNote)
        assertFalse(second.required)
        assertEquals(1, second.minSelections)
        assertEquals(2, second.maxSelections)
        assertNull(second.recommendedOptionId)
        assertEquals("", second.recommendationReason)

        val third = spec.questions[2]
        assertTrue(third.options.isEmpty())
        assertTrue(third.allowOther)
        assertEquals(1, third.maxSelections)
        assertNull(third.recommendedOptionId)

        val encoded = UserFormCodec.encodeSpec(spec)
        assertTrue(encoded.length <= UserFormLimits.MAX_SPEC_CHARS)
        assertEquals(spec, UserFormCodec.decodeSpec(encoded))
    }

    @Test
    fun invalidSpecCasesAreRejectedWithClearReasons() {
        val cases = listOf(
            """{}""" to "缺少 questions",
            """{"questions":[]}""" to "不能为空",
            """{"questions":"bad"}""" to "必须是数组",
            """{"questions":[{"id":"q1","question":"ok"}],"allow_skip":"yes"}""" to "必须是布尔值",
            """{"questions":[${question("q1")},${question("q2")},${question("q3")},${question("q4")},${question("q5")},${question("q6")}]}""" to "最多 5 个",
            """{"questions":[${question("q1")},${question("q1")}]}""" to "id 重复",
            """{"questions":[${question("bad id!")}]}""" to "仅允许",
            """{"questions":[${question("a".repeat(33))}]}""" to "超过",
            """{"questions":[{"id":"q1","header":"${"头".repeat(25)}","question":"题干"}]}""" to "超过 24",
            """{"questions":[{"id":"q1","question":"   "}]}""" to "不能为空",
            """{"questions":[{"id":"q1","question":"${"问".repeat(501)}"}]}""" to "超过 500",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")},${option("o2")},${option("o3")},${option("o4")},${option("o5")},${option("o6")},${option("o7")},${option("o8")},${option("o9")}]}]}""" to "最多 8 个",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")},${option("o1")}]}]}""" to "option id 重复",
            """{"questions":[{"id":"q1","question":"题干","options":[{"id":"o1","label":""}]}]}""" to "不能为空",
            """{"questions":[{"id":"q1","question":"题干","options":[{"id":"o1","label":"${"标".repeat(81)}"}]}]}""" to "超过 80",
            """{"questions":[{"id":"q1","question":"题干","options":[{"id":"o1","label":"A","description":"${"描".repeat(201)}"}]}]}""" to "超过 200",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"max_selections":2}]}""" to "单选 max_selections 必须为 1",
            """{"questions":[{"id":"q1","question":"题干","options":[],"allow_other":false}]}""" to "allow_other=true",
            """{"questions":[{"id":"q1","question":"题干","multi_select":true,"options":[${option("o1")},${option("o2")}],"min_selections":2,"max_selections":1}]}""" to "不能大于",
            """{"questions":[{"id":"q1","question":"题干","multi_select":true,"options":[${option("o1")}],"max_selections":2}]}""" to "0..1",
            """{"questions":[{"id":"q1","question":"题干","min_selections":"2"}]}""" to "必须是整数",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommended_option_id":"missing"}]}""" to "不存在于 options",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommendation_reason":"没有推荐 id"}]}""" to "需要同时设置",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommended_option_id":"o1","recommendation_reason":"${"理".repeat(501)}"}]}""" to "超过 500",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommended_option_id":123}]}""" to "必须是字符串",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommended_option_id":"bad id!"}]}""" to "仅允许",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"recommended_option_id":"${"a".repeat(33)}"}]}""" to "超过 32",
            """{"questions":[{"id":"q1","question":"题干","options":[${option("o1")}],"multi_select":true,"max_selections":0,"recommended_option_id":"o1"}]}""" to "不能设置 recommended_option_id",
        )
        cases.forEach { (raw, expected) ->
            val error = assertThrows(raw, UserFormValidationException::class.java) {
                UserFormCodec.parseSpec(raw)
            }
            assertTrue("$raw -> ${error.message}", error.message.orEmpty().contains(expected))
        }
    }

    @Test
    fun oversizedSpecDefinitionIsRejected() {
        val options = (1..8).joinToString(",") { index ->
            """{"id":"option_$index","label":"${"选项".repeat(38)}","description":"${"说明".repeat(95)}"}"""
        }
        val questions = (1..5).joinToString(",") { index ->
            """{"id":"q$index","header":"标题","question":"${"问题".repeat(200)}","options":[$options]}"""
        }
        val error = assertThrows(UserFormValidationException::class.java) {
            UserFormCodec.parseSpec("""{"questions":[$questions]}""")
        }
        assertTrue(error.message.orEmpty().contains("表单定义过长"))
    }

    @Test
    fun answerValidationNormalizesAndEnforcesConstraints() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "questions": [
                {
                  "id": "single",
                  "question": "单选",
                  "options": [{"id": "a", "label": "A"}, {"id": "b", "label": "B"}]
                },
                {
                  "id": "multi",
                  "question": "多选",
                  "multi_select": true,
                  "allow_note": true,
                  "min_selections": 1,
                  "max_selections": 2,
                  "options": [{"id": "x", "label": "X"}, {"id": "y", "label": "Y"}, {"id": "z", "label": "Z"}]
                },
                {
                  "id": "free",
                  "question": "补充",
                  "required": false
                }
              ]
            }
            """.trimIndent(),
        )

        val valid = UserFormCodec.validateAnswers(
            spec,
            listOf(
                UserFormAnswer(questionId = "single", selected = listOf("a"), otherText = "  "),
                UserFormAnswer(questionId = "multi", selected = listOf("x", "y"), note = "  备注  "),
                UserFormAnswer(questionId = "free", otherText = "  其他内容  "),
            ),
        )
        assertEquals(listOf("a"), valid[0].selected)
        assertEquals("", valid[0].otherText)
        assertEquals(listOf("x", "y"), valid[1].selected)
        assertEquals("备注", valid[1].note)
        assertEquals("其他内容", valid[2].otherText)
        assertTrue(UserFormCodec.encodeAnswers(valid).length <= UserFormLimits.MAX_ANSWERS_JSON_CHARS)

        fun rejects(answers: List<UserFormAnswer>, expected: String, target: UserFormSpec = spec) {
            val error = assertThrows(expected, UserFormValidationException::class.java) {
                UserFormCodec.validateAnswers(target, answers)
            }
            assertTrue("${error.message}", error.message.orEmpty().contains(expected))
        }
        rejects(listOf(UserFormAnswer("multi", listOf("x"))), "必填", spec)
        rejects(listOf(UserFormAnswer("single", listOf("a")), UserFormAnswer("unknown", otherText = "x")), "未知问题", spec)
        rejects(
            listOf(
                UserFormAnswer("single", listOf("a")),
                UserFormAnswer("single", listOf("b")),
            ),
            "问题重复回答",
            spec,
        )
        rejects(
            listOf(
                UserFormAnswer("single", listOf("missing")),
                UserFormAnswer("multi", listOf("x")),
            ),
            "不存在选项",
            spec,
        )
        rejects(listOf(UserFormAnswer("single", listOf("a", "b")), UserFormAnswer("multi", listOf("x"))), "最多选择 1", spec)
        rejects(listOf(UserFormAnswer("single", listOf("a")), UserFormAnswer("multi", listOf("x", "y", "z"))), "最多选择 2", spec)
        rejects(listOf(UserFormAnswer("single", listOf("a")), UserFormAnswer("multi", emptyList())), "至少选择 1", spec)
        rejects(
            listOf(
                UserFormAnswer("single", listOf("a")),
                UserFormAnswer("multi", listOf("x"), otherText = "x".repeat(600), note = "y".repeat(500)),
            ),
            "自由输入超过",
            spec,
        )

        val noOther = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q","question":"没有其他","options":[{"id":"a","label":"A"}],"allow_other":false}]}""",
        )
        rejects(listOf(UserFormAnswer("q", listOf("a"), otherText = "x")), "不允许其他输入", noOther)
        val noNote = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q","question":"没有备注","options":[{"id":"a","label":"A"}],"allow_note":false}]}""",
        )
        rejects(listOf(UserFormAnswer("q", listOf("a"), note = "x")), "不允许备注", noNote)

        val manyFreeQuestions = (1..5).joinToString(",") { index ->
            """{"id":"f$index","question":"自由题$index"}"""
        }
        val totalSpec = UserFormCodec.parseSpec("""{"questions":[$manyFreeQuestions]}""")
        rejects(
            (1..5).map { index -> UserFormAnswer("f$index", otherText = "字".repeat(900)) },
            "总答案超过",
            totalSpec,
        )
    }

    @Test
    fun toolSchemaPublishesStrictBoundsAndDefaults() {
        val schema = AskUserQuestionToolCatalog.schema().getJSONObject("function")
        assertEquals("ask_user_question", schema.getString("name"))
        val parameters = schema.getJSONObject("parameters")
        assertEquals(listOf("questions"), parameters.getJSONArray("required").let { array ->
            (0 until array.length()).map { array.getString(it) }
        })
        val properties = parameters.getJSONObject("properties")
        assertEquals(true, properties.getJSONObject("allow_skip").getBoolean("default"))
        assertEquals(UserFormLimits.MAX_TITLE_CHARS, properties.getJSONObject("title").getInt("maxLength"))
        val questions = properties.getJSONObject("questions")
        assertEquals(1, questions.getInt("minItems"))
        assertEquals(5, questions.getInt("maxItems"))
        val questionProperties = questions.getJSONObject("items").getJSONObject("properties")
        assertEquals(UserFormLimits.MAX_QUESTION_CHARS, questionProperties.getJSONObject("question").getInt("maxLength"))
        assertEquals(UserFormLimits.MAX_HEADER_CHARS, questionProperties.getJSONObject("header").getInt("maxLength"))
        assertEquals(true, questionProperties.getJSONObject("allow_other").getBoolean("default"))
        assertEquals(false, questionProperties.getJSONObject("allow_note").getBoolean("default"))
        assertEquals(true, questionProperties.getJSONObject("required").getBoolean("default"))
        assertEquals(8, questionProperties.getJSONObject("options").getInt("maxItems"))
        val recommendedOptionId = questionProperties.getJSONObject("recommended_option_id")
        assertEquals("string", recommendedOptionId.getString("type"))
        assertEquals(UserFormLimits.ID_REGEX.pattern, recommendedOptionId.getString("pattern"))
        val recommendationReason = questionProperties.getJSONObject("recommendation_reason")
        assertEquals("string", recommendationReason.getString("type"))
        assertEquals(
            UserFormLimits.MAX_RECOMMENDATION_REASON_CHARS,
            recommendationReason.getInt("maxLength"),
        )
        val optionProperties = questionProperties.getJSONObject("options").getJSONObject("items").getJSONObject("properties")
        assertEquals(80, optionProperties.getJSONObject("label").getInt("maxLength"))
        assertEquals(200, optionProperties.getJSONObject("description").getInt("maxLength"))
        assertTrue(schema.getString("description").contains("不要用于敏感授权"))
        assertTrue(schema.getString("description").contains("不要重复追问"))
        assertTrue(schema.getString("description").contains("recommended_option_id"))
        assertTrue(schema.getString("description").contains("A/B/C"))
    }

    @Test
    fun payloadRoundTripToleratesUnknownFieldsAndDegradesSafely() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "标题",
              "questions": [{
                "id": "q1",
                "question": "选一个",
                "options": [{"id": "a", "label": "A"}, {"id": "b", "label": "B"}]
              }]
            }
            """.trimIndent(),
        )
        val pending = UserFormActivityPayload.pending(
            requestId = "run-1:call-1",
            runId = "run-1",
            toolCallId = "call-1",
            spec = spec,
        )
        val encodedPending = pending.encodeBounded()
        val decodedPending = UserFormActivityPayload.decode(encodedPending)
        assertEquals(pending, decodedPending)

        val answered = UserFormActivityPayload.terminal(
            requestId = "run-1:call-1",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer("q1", listOf("a"), otherText = "其他", note = "备注")),
            message = "done",
            runId = "run-1",
            toolCallId = "call-1",
        )
        val encodedAnswered = answered.encodeBounded()
        assertEquals(answered, UserFormActivityPayload.decode(encodedAnswered))

        val withUnknownField = encodedAnswered.dropLast(1) + ",\"futureField\":{\"nested\":[1,2]}}"
        assertEquals(answered, UserFormActivityPayload.decode(withUnknownField))

        assertNull(UserFormActivityPayload.decode(null))
        assertNull(UserFormActivityPayload.decode("not json"))
        assertNull(UserFormActivityPayload.decode("""{"requestId":"r","state":"awaiting_user"}"""))
        assertNull(UserFormActivityPayload.decode("""{"requestId":"r","state":"pending","spec":{"questions":[{"id":"q","question":"x"}]}}"""))
        assertNull(UserFormActivityPayload.decode("""{"requestId":"r","state":"future_state","spec":{"questions":[{"id":"q","question":"x"}]}}"""))
        assertNull(UserFormActivityPayload.decode("""{"requestId":"r","state":"awaiting_user","spec":{"questions":[]}}"""))
        assertNull(UserFormActivityPayload.decode("{" + " ".repeat(UserFormLimits.MAX_DECODE_CHARS + 10)))

        val hugeSpec = spec.copy(
            description = "描".repeat(400),
            questions = (1..5).map { q ->
                UserFormQuestion(
                    id = "q$q",
                    question = "问".repeat(400),
                    description = "说".repeat(250),
                    options = (1..8).map { o ->
                        UserFormOption("o$o", "选".repeat(70), "明".repeat(180))
                    },
                )
            },
        )
        val oversized = UserFormActivityPayload.terminal(
            requestId = "run-huge:call-huge",
            state = UserFormState.ANSWERED,
            spec = hugeSpec,
            answers = (1..5).map { q -> UserFormAnswer("q$q", listOf("o1", "o2"), otherText = "文".repeat(50)) },
        )
        val bounded = oversized.encodeBounded()
        assertTrue("payload length=${bounded.length}", bounded.length <= UserFormLimits.MAX_PAYLOAD_CHARS)
        val decodedBounded = UserFormActivityPayload.decode(bounded)
        assertNotNull(decodedBounded)
        assertEquals(UserFormState.ANSWERED, decodedBounded!!.state) // 降级仍能显示状态与答案
        val sanitized = UserFormActivityPayload.sanitizeForWire(bounded, 1_000)
        assertNotNull(sanitized)
        assertTrue(sanitized!!.length <= 1_000)
        assertNotNull(UserFormActivityPayload.decode(sanitized))
        assertNull(UserFormActivityPayload.sanitizeForWire("not-json", 1_000))

        // 推荐字段计入同一 12k 预算；压缩时丢弃长推荐理由但保留表单与答案主体。
        val hugeRecommendedSpec = spec.copy(
            description = "描".repeat(400),
            questions = (1..5).map { q ->
                UserFormQuestion(
                    id = "q$q",
                    question = "问".repeat(300),
                    description = "说".repeat(250),
                    recommendedOptionId = "o1",
                    recommendationReason = "理".repeat(500),
                    options = (1..8).map { o ->
                        UserFormOption("o$o", "选".repeat(60), "明".repeat(180))
                    },
                )
            },
        )
        val hugeRecommended = UserFormActivityPayload.terminal(
            requestId = "run-huge-rec:call",
            state = UserFormState.ANSWERED,
            spec = hugeRecommendedSpec,
            answers = (1..5).map { q -> UserFormAnswer("q$q", listOf("o1")) },
        )
        val boundedRecommended = hugeRecommended.encodeBounded()
        assertTrue(boundedRecommended.length <= UserFormLimits.MAX_PAYLOAD_CHARS)
        val decodedRecommended = UserFormActivityPayload.decode(boundedRecommended)
        assertNotNull(decodedRecommended)
        assertEquals(UserFormState.ANSWERED, decodedRecommended!!.state)
        assertEquals(5, decodedRecommended.answers.size)
        assertTrue(
            decodedRecommended.spec == null ||
                decodedRecommended.spec!!.questions.all { it.recommendationReason.isEmpty() },
        )
        assertTrue(UserFormActivityPayload.isEncoded(encodedPending))
        assertFalse(UserFormActivityPayload.isEncoded("pm list packages"))
        assertFalse(UserFormActivityPayload.isEncoded("{\"command\":\"ls\"}"))
    }

    @Test
    fun resultProtocolKeepsStructuredStatesAndAnswerFields() {
        val resultSpec = UserFormCodec.parseSpec(
            """
            {
              "questions": [{
                "id": "q1",
                "question": "选一个",
                "options": [
                  {"id": "a", "label": "甲"},
                  {"id": "b", "label": "乙"}
                ],
                "recommended_option_id": "b"
              }]
            }
            """.trimIndent(),
        )
        val answered = JSONObject(
            AskUserQuestionResultCodec.contentJson(
                requestId = "r:c",
                state = UserFormState.ANSWERED,
                answers = listOf(UserFormAnswer("q1", listOf("b"), otherText = "o", note = "n")),
                message = "ok",
                spec = resultSpec,
            ),
        )
        assertTrue(answered.getBoolean("ok"))
        assertEquals("answered", answered.getString("status"))
        assertEquals("r:c", answered.getString("request_id"))
        val answer = answered.getJSONArray("answers").getJSONObject(0)
        assertEquals("q1", answer.getString("question_id"))
        assertEquals(JSONArray(listOf("b")).toString(), answer.getJSONArray("selected").toString())
        val selectedOption = answer.getJSONArray("selected_options").getJSONObject(0)
        assertEquals("b", selectedOption.getString("id"))
        assertEquals("乙", selectedOption.getString("label"))
        assertEquals("B", selectedOption.getString("letter"))
        assertEquals("o", answer.getString("other_text"))
        assertEquals("n", answer.getString("note"))

        val awaiting = JSONObject(
            AskUserQuestionResultCodec.contentJson(
                "r:c",
                UserFormState.PENDING,
                emptyList(),
                "等待用户填写，答案将作为下一条用户消息发送",
            ),
        )
        assertTrue(awaiting.getBoolean("ok"))
        assertEquals("awaiting_user", awaiting.getString("status"))
        assertEquals("r:c", awaiting.getString("request_id"))
        assertEquals(0, awaiting.getJSONArray("answers").length())
        assertEquals(UserFormState.PENDING, UserFormState.fromWireValue("awaiting_user"))
        assertNull(UserFormState.fromWireValue("pending"))

        val skipped = JSONObject(
            AskUserQuestionResultCodec.contentJson("r:c", UserFormState.SKIPPED, emptyList(), "skip"),
        )
        assertTrue(skipped.getBoolean("ok"))
        assertEquals("skipped", skipped.getString("status"))
        assertEquals(0, skipped.getJSONArray("answers").length())

        mapOf(
            UserFormState.CANCELLED to "USER_CANCELLED",
            UserFormState.UNAVAILABLE to "USER_INPUT_UNAVAILABLE",
        ).forEach { (state, code) ->
            val json = JSONObject(
                AskUserQuestionResultCodec.contentJson("r:c", state, emptyList(), "m", code),
            )
            assertFalse(json.getBoolean("ok"))
            assertEquals(state.wireValue, json.getString("status"))
            assertEquals(code, json.getString("code"))
        }
        val invalid = JSONObject(AskUserQuestionResultCodec.invalidArgument("bad"))
        assertFalse(invalid.getBoolean("ok"))
        assertEquals("INVALID_ARGUMENT", invalid.getString("code"))
    }

    @Test
    fun payloadWithoutRecommendationFieldsDefaultsToNoRecommendation() {
        val payloadJson = """
            {
              "version": 1,
              "requestId": "run-1:call-1",
              "state": "awaiting_user",
              "runId": "run-1",
              "toolCallId": "call-1",
              "spec": {
                "title": "无推荐表单",
                "questions": [{
                  "id": "q1",
                  "question": "问题",
                  "options": [
                    {"id": "a", "label": "甲"},
                    {"id": "b", "label": "乙"}
                  ]
                }]
              }
            }
        """.trimIndent()
        val payload = UserFormActivityPayload.decode(payloadJson)
        assertNotNull(payload)
        val question = payload!!.spec?.questions?.single()
        assertNotNull(question)
        assertNull(question!!.recommendedOptionId)
        assertEquals("", question.recommendationReason)
        assertTrue(payload.encodeBounded().length <= UserFormLimits.MAX_PAYLOAD_CHARS)

        val args = """
            {"questions":[{"id":"q1","question":"问题","options":[{"id":"a","label":"甲"}]}]}
        """.trimIndent()
        val spec = UserFormCodec.parseSpec(args)
        assertNull(spec.questions.single().recommendedOptionId)
        assertEquals("", spec.questions.single().recommendationReason)
    }

    @Test
    fun optionLettersMapAToHAndOutOfRangeFallsBackSafely() {
        assertEquals("A", userFormOptionLetter(0))
        assertEquals("C", userFormOptionLetter(2))
        assertEquals("H", userFormOptionLetter(7))
        assertNull(userFormOptionLetter(-1))
        assertNull(userFormOptionLetter(8))
        assertEquals("A · 方案", userFormOptionDisplayLabel(0, "方案"))
        assertEquals("H · 方案", userFormOptionDisplayLabel(7, "方案"))
        assertEquals("方案", userFormOptionDisplayLabel(8, "方案"))
    }

    private fun question(id: String): String =
        """{"id":"$id","question":"题干"}"""

    private fun option(id: String): String =
        """{"id":"$id","label":"选项"}"""
}
