package com.example.util

import com.example.data.remote.ChatPayloadMessage
import org.json.JSONArray
import org.json.JSONException

object AiSuggestedQuestionsHelper {
  fun buildSuggestionMessages(assembledContext: AssembledContext): List<ChatPayloadMessage> =
    listOf(
      ChatPayloadMessage(
        role = "system",
        content = """
          严格依据用户提供的真实健康档案，生成 3～4 条简短、具体、可直接发问的中文建议提问，每条不超过 30 字。
          严禁臆造档案里未出现的疾病、指标或药物。
          档案中没有高血压或血压记录时，不要提血压。没有血糖记录时，不要提血糖。
          仅输出严格的 JSON 字符串数组，例如 ["问题1", "问题2", "问题3"]，不要输出解释或 Markdown 标记。
        """.trimIndent(),
      ),
      ChatPayloadMessage(role = "user", content = assembledContext.markdown.take(12000)),
    )

  fun parseSuggestedQuestions(raw: String): List<String> {
    val start = raw.indexOf('[')
    val end = raw.lastIndexOf(']')
    val array = if (start >= 0 && end > start) {
      try {
        JSONArray(raw.substring(start, end + 1))
      } catch (_: JSONException) {
        null // 格式不完整时，按文本列表读取。
      }
    } else null
    val lines = if (array != null) {
      (0 until array.length()).asSequence().mapNotNull { array.opt(it) as? String }
    } else raw.lineSequence()
    val bullet = Regex("""^(?:\d+[.、．)]|[-*•])\s*""")
    val question = Regex("""[?？]|如何|怎么|是否|哪些|什么|何时|多久|几次|多少|能否|吗$|^请(?:帮|分析|总结|梳理|解释)""")
    return lines
      .map { it.trim().replaceFirst(bullet, "").trim(' ', '"', '“', '”', '\'') }
      .filter { it.length in 3..30 && !it.endsWith('：') && !it.endsWith(':') && question.containsMatchIn(it) }
      .distinct()
      .take(4)
      .toList()
  }
}
