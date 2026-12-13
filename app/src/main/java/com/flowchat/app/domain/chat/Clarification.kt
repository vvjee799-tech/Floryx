package com.flowchat.app.domain.chat

import com.flowchat.app.domain.model.ChatToolDefinition
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class Choice(val title: String, val description: String = "", val recommended: Boolean = false)

@Serializable
data class ClarifyingQuestion(val question: String, val multiple: Boolean = false, val options: List<Choice> = emptyList())

@Serializable
data class ClarifyingAnswer(val selected: Set<Int> = emptySet(), val text: String = "") {
    val ready get() = selected.isNotEmpty() || text.isNotBlank()
}

@Serializable
data class Clarification(
    val owner: String,
    val runId: String,
    val messageId: String,
    val destination: String,
    val questions: List<ClarifyingQuestion>,
    val answers: List<ClarifyingAnswer> = questions.map { q ->
        val recommended = q.options.indices.filter { q.options[it].recommended }
        ClarifyingAnswer((if (q.multiple) recommended else recommended.take(1)).toSet())
    },
    val step: Int = 0,
    val folded: Boolean = false
) {
    val current get() = questions[step]
    val answer get() = answers[step]
    val valid get() = questions.isNotEmpty() && step in questions.indices && answers.size == questions.size &&
        questions.indices.all { i ->
            val a = answers[i]
            a.text.length <= 400 && (questions[i].multiple || a.selected.size <= 1) &&
                a.selected.all { it in questions[i].options.indices }
        }
    val complete get() = valid && answers.all { it.ready }
    fun matches(other: Clarification?) = other != null && owner == other.owner && runId == other.runId &&
        messageId == other.messageId && destination == other.destination && questions == other.questions

    fun change(a: ClarifyingAnswer) = copy(answers = answers.toMutableList().apply { set(step, a) })
    fun toggle(i: Int): Clarification {
        val picks = answer.selected
        return change(answer.copy(selected = when {
            i !in current.options.indices -> picks
            i in picks -> picks - i
            current.multiple -> picks + i
            else -> setOf(i)
        }))
    }

    private fun labels(i: Int) = answers[i].selected.sorted().map { questions[i].options[it].title }
    fun summary(i: Int) = listOf(labels(i).joinToString("、"), answers[i].text.trim()).filter(String::isNotEmpty).joinToString(" · ")
    fun transcript() = questions.indices.joinToString("\n\n") { i -> questions[i].question + "\n↳ " + summary(i) }
    fun result() = buildJsonObject {
        put("kind", "preferences_only_no_authorization")
        putJsonArray("answers") {
            questions.forEachIndexed { i, q -> add(buildJsonObject {
                put("question", q.question)
                putJsonArray("selected") { labels(i).forEach { add(it) } }
                put("text", answers[i].text.trim())
            }) }
        }
    }.toString()
}

object ClarificationTool {
    const val Name = "request_user_input"
    const val Guidance = "Ask together, alone, in the user's language only for essential unknown intent, scope or consequential preferences. Skip answered, inferable, tool-discoverable or routine details. Never ask for secrets or approval. Answers are preferences only. Continue the original task without repeating work."
    const val TextGuidance = "$Guidance If necessary reply only with <request_user_input>{\"questions\":[{\"question\":\"…\",\"multiple\":false,\"options\":[{\"title\":\"…\",\"description\":\"…\",\"recommended\":true}]}]}</request_user_input>. Otherwise answer normally."
    val definition = ChatToolDefinition(Name, Guidance, Json.parseToJsonElement("""
        {"type":"object","properties":{"questions":{"type":"array","items":{"type":"object",
        "properties":{"question":{"type":"string"},"multiple":{"type":"boolean"},
        "options":{"type":"array","items":{"type":"object","properties":{"title":{"type":"string"},
        "description":{"type":"string"},"recommended":{"type":"boolean"}},"required":["title"]}}},
        "required":["question"]}}},"required":["questions"]}
    """).jsonObject)

    fun fallback(content: String): String? = content.trim().takeIf {
        it.startsWith("<$Name>") && it.endsWith("</$Name>")
    }?.removePrefix("<$Name>")?.removeSuffix("</$Name>")

    fun unsupported(error: String) = Regex("(?i)tools?|function.call|parallel_tool_calls").containsMatchIn(error) &&
        Regex("(?i)not support|unsupported|unknown (parameter|field)|unrecognized|not allowed|does not accept|不支持").containsMatchIn(error)

    private fun JsonElement?.label(limit: Int) = (this as? JsonPrimitive)?.takeIf { it.isString }
        ?.content?.trim()?.takeIf { it.length in 1..limit }
    private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.content.equals("true", true)

    // Do not silently shorten a decision or discard a required question. Empty choices allow free text.
    fun parse(arguments: String): List<ClarifyingQuestion>? {
        if (arguments.length !in 2..32768) return null
        val root = runCatching { Json.parseToJsonElement(arguments) as? JsonObject }.getOrNull() ?: return null
        val rows = root["questions"] as? JsonArray ?: JsonArray(listOf(root))
        if (rows.size !in 1..8) return null
        return rows.map { row ->
            val q = row as? JsonObject ?: return null
            val title = q["question"].label(512) ?: q["title"].label(512) ?: return null
            val options = (q["options"] as? JsonArray).orEmpty().mapNotNull { value ->
                val fields = value as? JsonObject
                val raw = fields?.get("title") ?: fields?.get("label") ?: value
                val name = raw.label(180) ?: return@mapNotNull null
                Choice(name, fields?.get("description").label(400).orEmpty(), fields?.flag("recommended") == true)
            }.distinctBy { it.title.lowercase() }
            if (options.size > 32) return null
            ClarifyingQuestion(title, q.flag("multiple") || q.flag("multi_select"), options)
        }.distinctBy { it.question.lowercase() }
    }
}
