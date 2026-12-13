package com.flowchat.app.data.network

import java.net.URI
import kotlinx.serialization.json.*

/** Render only public URLs. Provider result bodies, HTML and signatures stay out of Markdown. */
internal fun searchLink(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    if (uri.scheme !in setOf("https", "http") || uri.userInfo != null || ':' in host) return null
    return " [$host](<$url>)"
}

internal fun JsonObject.citedOutputText(): String {
    val text = (get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
    val annotations = get("annotations") as? JsonArray ?: return text
    val links = sortedMapOf<Int, MutableSet<String>>()
    for (item in annotations) {
        val citation = item as? JsonObject ?: continue
        if ((citation["type"] as? JsonPrimitive)?.content != "url_citation") continue
        val link = searchLink((citation["url"] as? JsonPrimitive)?.contentOrNull ?: continue) ?: continue
        val end = (citation["end_index"] as? JsonPrimitive)?.intOrNull
        val offset = end?.takeIf { it in 0..text.length }?.let {
            runCatching { text.offsetByCodePoints(0, it) }.getOrNull()
        } ?: text.length
        links.getOrPut(offset) { linkedSetOf() }.add(link)
    }
    return buildString {
        var start = 0
        links.forEach { (end, sources) ->
            append(text, start, end)
            sources.forEach { append(it) }
            start = end
        }
        append(text, start, text.length)
    }
}
