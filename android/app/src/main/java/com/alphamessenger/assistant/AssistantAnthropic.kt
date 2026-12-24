package com.alphamessenger.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * The Anthropic Messages API (/v1/messages, /v1/models), streamed. Chosen by
 * the endpoint's host; everything else stays on the OpenAI-compatible client.
 */
internal object AssistantAnthropic {
    private val JSON = "application/json".toMediaType()
    private const val VERSION = "2023-06-01"
    private const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
    /** Where a reply's own content blocks travel inside [ToolCall.extra]. */
    const val EXTRA_KEY = "anthropic"

    fun handles(endpoint: String): Boolean =
        runCatching { URL(AssistantClient.baseUrl(endpoint)).host.lowercase() }.getOrDefault("").let { it == "anthropic.com" || it.endsWith(".anthropic.com") }

    /** The address up to the version segment, whether or not the user typed "/v1". */
    private fun root(endpoint: String): String = AssistantClient.baseUrl(endpoint).removeSuffix("/v1")

    private fun client(readSeconds: Long): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(readSeconds, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun request(p: AssistantProfile, key: String, path: String): Request.Builder =
        Request.Builder().url(root(p.endpoint) + path)
            .header("x-api-key", key)
            .header("anthropic-version", VERSION)
            .header("User-Agent", "Alpha")

    suspend fun models(p: AssistantProfile, key: String): List<String> = withContext(Dispatchers.IO) {
        val out = ArrayList<String>()
        var after: String? = null
        do {
            val path = "/v1/models?limit=1000" + (after?.let { "&after_id=$it" } ?: "")
            val body = execute(p, request(p, key, path).get().build(), 30)
            val o = runCatching { JSONObject(body) }.getOrNull() ?: break
            val a = o.optJSONArray("data") ?: JSONArray()
            for (i in 0 until a.length()) a.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let(out::add)
            after = o.optString("last_id").takeIf { o.optBoolean("has_more") && it.isNotBlank() && it != "null" }
        } while (after != null)
        out.distinct().sorted()
    }

    private fun execute(p: AssistantProfile, req: Request, readSeconds: Long): String {
        try {
            client(readSeconds).newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw AssistantFailure(AssistantError.ofStatus(r.code, body, r.header("Retry-After")?.toIntOrNull() ?: 0))
                return body
            }
        } catch (e: IOException) {
            throw networkFailure(e)
        }
    }

    suspend fun chat(
        p: AssistantProfile,
        key: String,
        turns: List<ChatTurn>,
        tools: JSONArray?,
        onToolStart: (String) -> Unit,
        onUsage: (TokenUsage) -> Unit,
        onCut: () -> Unit,
        onDelta: (thinking: String, answer: String) -> Unit,
    ): List<ToolCall> = withContext(Dispatchers.IO) {
        val model = ModelTraits.of(p.model)
        val payload = JSONObject().put("model", p.model).put("stream", true).put("max_tokens", model.maxTokens)
        turns.filter { it.role == "system" }.joinToString("\n\n") { it.text }.takeIf { it.isNotBlank() }?.let { payload.put("system", it) }
        payload.put("messages", messages(turns))
        putThinking(payload, model, p.thinking)
        if (model.known) payload.put("cache_control", JSONObject().put("type", "ephemeral"))
        // Forcing a tool is refused by current models; the system prompt steers instead.
        if (tools != null && tools.length() > 0) payload.put("tools", tools(tools, model.known))
        val req = request(p, key, "/v1/messages").header("Accept", "text/event-stream")
        if (model.fallbacks) {
            payload.put("fallbacks", "default")
            req.header("anthropic-beta", FALLBACK_BETA)
        }
        val call = client(300).newCall(req.post(payload.toString().toRequestBody(JSON)).build())
        val cancel = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { call.cancel() }
        try {
            val response = try { call.execute() } catch (e: IOException) { throw networkFailure(e) }
            response.use { r ->
                if (!r.isSuccessful) {
                    throw AssistantFailure(AssistantError.ofStatus(r.code, r.body?.string().orEmpty(), r.header("Retry-After")?.toIntOrNull() ?: 0))
                }
                val source = r.body?.source() ?: throw AssistantFailure(AssistantError(AssistantError.Kind.EMPTY))
                val reply = Reply(onToolStart, onDelta)
                try {
                    while (!reply.done) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val o = runCatching { JSONObject(line.substring(5).trim()) }.getOrNull() ?: continue
                        reply.event(o)
                    }
                } catch (e: IOException) {
                    throw AssistantFailure(AssistantError(AssistantError.Kind.CUT_OFF, detail = e.message.orEmpty().take(120)))
                }
                if (!reply.done) throw AssistantFailure(AssistantError(AssistantError.Kind.CUT_OFF))
                reply.usage.takeIf { !it.isEmpty }?.let(onUsage)
                when (reply.stopReason) {
                    "refusal" -> throw AssistantFailure(AssistantError(AssistantError.Kind.REFUSED))
                    // A tool call cut mid-arguments must not run.
                    "max_tokens" -> if (reply.endsInToolUse()) throw AssistantFailure(AssistantError(AssistantError.Kind.CUT_OFF)) else onCut()
                }
                reply.toolCalls()
            }
        } finally {
            cancel?.dispose()
        }
    }

    /** One streamed reply: its content blocks rebuilt as they arrive. */
    private class Reply(val onToolStart: (String) -> Unit, val onDelta: (String, String) -> Unit) {
        val blocks = java.util.TreeMap<Int, JSONObject>()
        private val partialJson = HashMap<Int, StringBuilder>()
        private val rawArgs = HashMap<Int, String>()
        var stopReason: String? = null
        var usage = TokenUsage()
        var done = false

        fun event(o: JSONObject) {
            when (o.optString("type")) {
                "message_start" -> o.optJSONObject("message")?.optJSONObject("usage")?.let { u ->
                    usage = usage.copy(input = u.optInt("input_tokens") + u.optInt("cache_creation_input_tokens") + u.optInt("cache_read_input_tokens"))
                }
                "content_block_start" -> {
                    val i = o.optInt("index")
                    val b = JSONObject(o.optJSONObject("content_block")?.toString() ?: "{}")
                    blocks[i] = b
                    when (b.optString("type")) {
                        "tool_use" -> { partialJson[i] = StringBuilder(); onToolStart(b.optString("name")) }
                        "text" -> b.optString("text").takeIf { it.isNotEmpty() }?.let { onDelta("", it) }
                    }
                }
                "content_block_delta" -> {
                    val i = o.optInt("index")
                    val b = blocks[i] ?: return
                    val d = o.optJSONObject("delta") ?: return
                    when (d.optString("type")) {
                        "text_delta" -> d.optString("text").let { b.put("text", b.optString("text") + it); onDelta("", it) }
                        "thinking_delta" -> d.optString("thinking").let { b.put("thinking", b.optString("thinking") + it); onDelta(it, "") }
                        "signature_delta" -> b.put("signature", b.optString("signature") + d.optString("signature"))
                        "input_json_delta" -> partialJson[i]?.append(d.optString("partial_json"))
                    }
                }
                "content_block_stop" -> {
                    val i = o.optInt("index")
                    val raw = partialJson.remove(i)?.toString() ?: return
                    rawArgs[i] = raw.ifBlank { "{}" }
                    blocks[i]?.put("input", runCatching { JSONObject(raw.ifBlank { "{}" }) }.getOrElse { JSONObject() })
                }
                "message_delta" -> {
                    o.optJSONObject("delta")?.optString("stop_reason")?.takeIf { it.isNotBlank() && it != "null" }?.let { stopReason = it }
                    o.optJSONObject("usage")?.let { u -> usage = usage.copy(output = u.optInt("output_tokens", usage.output)) }
                }
                "message_stop" -> done = true
                "error" -> {
                    val e = o.optJSONObject("error")
                    val code = if (e?.optString("type") == "overloaded_error") 529 else 500
                    throw AssistantFailure(AssistantError.ofStatus(code, o.toString(), 0))
                }
            }
        }

        fun endsInToolUse(): Boolean = blocks.lastEntry()?.value?.optString("type") == "tool_use"

        /** Calls after the last fallback switch only: calls before it belong to an attempt that was declined. */
        fun toolCalls(): List<ToolCall> {
            val content = JSONArray(blocks.values.map { it })
            val start = blocks.entries.lastOrNull { it.value.optString("type") == "fallback" }?.key ?: -1
            val calls = blocks.filter { (i, b) -> i > start && b.optString("type") == "tool_use" }.map { (i, b) ->
                ToolCall(b.optString("id"), b.optString("name"), rawArgs[i] ?: "{}")
            }
            if (calls.isEmpty()) return calls
            // The reply goes back unchanged next round (thinking signatures included), carried by its first call.
            val extra = JSONObject().put(EXTRA_KEY, content).toString()
            return listOf(calls.first().copy(extra = extra)) + calls.drop(1)
        }
    }

    private fun messages(turns: List<ChatTurn>): JSONArray {
        val out = JSONArray()
        fun add(role: String, blocks: JSONArray) {
            if (blocks.length() == 0) return
            val last = if (out.length() > 0) out.getJSONObject(out.length() - 1) else null
            // Consecutive turns of one side become one message (all tool results in one user turn).
            if (last != null && last.optString("role") == role) {
                val c = last.getJSONArray("content")
                for (i in 0 until blocks.length()) c.put(blocks.get(i))
            } else out.put(JSONObject().put("role", role).put("content", blocks))
        }
        for (t in turns) {
            when {
                t.role == "system" -> Unit
                t.toolCallId != null -> add("user", JSONArray().put(
                    JSONObject().put("type", "tool_result").put("tool_use_id", t.toolCallId).put("content", t.text.ifBlank { "(empty)" }),
                ))
                t.role == "assistant" -> add("assistant", assistantBlocks(t))
                else -> add("user", JSONArray().apply {
                    t.images.forEach { put(imageBlock(it)) }
                    if (t.text.isNotBlank()) put(JSONObject().put("type", "text").put("text", t.text))
                })
            }
        }
        return out
    }

    private fun assistantBlocks(t: ChatTurn): JSONArray {
        val own = t.toolCalls.firstOrNull()?.extra?.let { runCatching { JSONObject(it).optJSONArray(EXTRA_KEY) }.getOrNull() }
        if (own != null) return echo(own)
        return JSONArray().apply {
            if (t.text.isNotBlank()) put(JSONObject().put("type", "text").put("text", t.text))
            t.toolCalls.forEach { c ->
                put(JSONObject().put("type", "tool_use").put("id", c.id).put("name", c.name)
                    .put("input", runCatching { JSONObject(c.arguments) }.getOrElse { JSONObject() }))
            }
        }
    }

    /**
     * A reply sent back as it came. Before the last fallback switch, only its
     * text stays; the switch block keeps its place, as the API requires.
     */
    private fun echo(content: JSONArray): JSONArray {
        val boundary = (0 until content.length()).lastOrNull { content.optJSONObject(it)?.optString("type") == "fallback" } ?: -1
        val dropped = setOf("thinking", "redacted_thinking", "tool_use", "server_tool_use")
        return JSONArray().apply {
            for (i in 0 until content.length()) {
                val b = content.optJSONObject(i) ?: continue
                val type = b.optString("type")
                if (i < boundary && type in dropped) continue
                // An empty text block is refused.
                if (type == "text" && b.optString("text").isEmpty()) continue
                put(b)
            }
        }
    }

    private fun imageBlock(url: String): JSONObject {
        val source = if (url.startsWith("data:")) {
            val media = url.substringAfter("data:").substringBefore(';').ifBlank { "image/jpeg" }
            JSONObject().put("type", "base64").put("media_type", media).put("data", url.substringAfter("base64,"))
        } else JSONObject().put("type", "url").put("url", url)
        return JSONObject().put("type", "image").put("source", source)
    }

    /** The OpenAI-style function list in this API's tool shape. */
    private fun tools(specs: JSONArray, eager: Boolean): JSONArray = JSONArray().apply {
        for (i in 0 until specs.length()) {
            val f = specs.optJSONObject(i)?.optJSONObject("function") ?: continue
            val t = JSONObject().put("name", f.optString("name"))
                .put("input_schema", f.optJSONObject("parameters") ?: JSONObject().put("type", "object"))
            f.optString("description").takeIf { it.isNotBlank() }?.let { t.put("description", it) }
            // Arguments stream as written; the tools check what they get.
            if (eager) t.put("eager_input_streaming", true)
            put(t)
        }
    }

    private fun putThinking(payload: JSONObject, m: ModelTraits, level: AssistantThinking) {
        val effort = when (level) {
            AssistantThinking.LOW -> "low"
            AssistantThinking.MEDIUM -> "medium"
            AssistantThinking.HIGH -> "high"
            else -> null
        }
        val adaptive = JSONObject().put("type", "adaptive").put("display", "summarized")
        when {
            m.adaptive -> when {
                effort != null -> {
                    payload.put("thinking", adaptive)
                    payload.put("output_config", JSONObject().put("effort", effort))
                }
                level == AssistantThinking.AUTO -> payload.put("thinking", adaptive)
                // OFF where reasoning cannot be switched off: the least of it.
                m.alwaysThinks -> {
                    payload.put("thinking", adaptive)
                    payload.put("output_config", JSONObject().put("effort", "low"))
                }
                m.betweenTools -> payload.put("thinking", JSONObject().put("type", "between_tools"))
                else -> payload.put("thinking", JSONObject().put("type", "disabled"))
            }
            m.budgeted && effort != null -> {
                val budget = when (level) { AssistantThinking.LOW -> 2048; AssistantThinking.MEDIUM -> 8192; else -> 16000 }
                payload.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", budget))
            }
        }
    }

    /** What a model id says about the request shape it accepts. */
    private class ModelTraits(val family: String, val version: Double) {
        val known get() = family.isNotEmpty()
        private val frontier get() = family == "fable" || family == "mythos"
        val adaptive get() = frontier || (known && version >= 4.6 && !(family == "haiku" && version < 5))
        val budgeted get() = known && !adaptive && version >= 3.7
        val alwaysThinks get() = frontier || (family == "opus" && version >= 5.5)
        val betweenTools get() = family == "sonnet" && version >= 5.5
        val fallbacks get() = (family == "opus" && version >= 5) || (family == "fable" && version >= 5.1) || (family == "sonnet" && version >= 5.5)
        val maxTokens get() = when {
            adaptive -> 64000
            known && version >= 4 -> 32000
            else -> 4096
        }

        companion object {
            private val ID = Regex("claude-(opus|sonnet|haiku|fable|mythos)-(\\d+)(?:-(\\d)(?!\\d))?")
            fun of(model: String): ModelTraits {
                val m = ID.find(model.lowercase()) ?: return ModelTraits("", 0.0)
                val minor = m.groupValues[3].toIntOrNull() ?: 0
                return ModelTraits(m.groupValues[1], m.groupValues[2].toInt() + minor / 10.0)
            }
        }
    }

    private fun networkFailure(e: IOException): AssistantFailure {
        val kind = if (e is java.net.SocketTimeoutException || e is java.io.InterruptedIOException) AssistantError.Kind.TIMEOUT else AssistantError.Kind.NO_NETWORK
        return AssistantFailure(AssistantError(kind, detail = AssistantError.redact(e.message.orEmpty()).take(160)))
    }
}
