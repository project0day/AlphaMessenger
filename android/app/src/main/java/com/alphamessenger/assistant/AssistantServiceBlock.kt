package com.alphamessenger.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionNote
import com.alphamessenger.ui.components.OptionSection
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout

/** A one-line question to every model of a service: which ones answer, and how fast. */
object AssistantModelPing {
    private const val TIMEOUT_MS = 20_000L
    private const val PARALLEL = 4
    const val WHY_SILENT = "SILENT"

    /** Alive as soon as the first piece of the answer (or of its reasoning) comes. */
    suspend fun ping(p: AssistantProfile, key: String, model: String): ModelHealth = coroutineScope {
        val t0 = System.currentTimeMillis()
        val first = CompletableDeferred<Long>()
        val call = launch {
            try {
                AssistantClient.chat(p.copy(model = model), key, listOf(ChatTurn("user", "Reply with one word: OK."))) { t, a ->
                    if (t.isNotEmpty() || a.isNotEmpty()) first.complete(System.currentTimeMillis())
                }
                first.complete(System.currentTimeMillis())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                first.completeExceptionally(e)
            }
        }
        try {
            val at = withTimeout(TIMEOUT_MS) { first.await() }
            ModelHealth(true, at - t0, "")
        } catch (e: TimeoutCancellationException) {
            ModelHealth(false, 0, WHY_SILENT)
        } catch (e: AssistantFailure) {
            ModelHealth(false, 0, e.error.kind.name + (e.error.code.takeIf { it > 0 }?.let { ":$it" } ?: ""))
        } catch (e: Exception) {
            ModelHealth(false, 0, AssistantError.Kind.SERVER.name)
        } finally {
            call.cancel()
        }
    }

    suspend fun pingAll(p: AssistantProfile, key: String, models: List<String>, onStart: (String) -> Unit, onDone: (String, ModelHealth) -> Unit) = coroutineScope {
        val gate = Semaphore(PARALLEL)
        models.map { m ->
            async { gate.withPermit { onStart(m); onDone(m, ping(p, key, m)) } }
        }.awaitAll()
    }
}

private enum class ModelFilter { ALIVE, SILENT, ALL }

private val OK_GREEN = Color(0xFF34C759)
private val SLOW_AMBER = Color(0xFFE0C25A)
private const val SHOWN = 8
/** Services with their own protocol or address quirks, one tap to fill in. */
private val PROVIDERS = listOf(
    "Anthropic" to "https://api.anthropic.com/v1",
    "Google Gemini" to "https://generativelanguage.googleapis.com/v1beta/openai",
)

/**
 * The profile's service, open on the page: whether it answers, its address and
 * key, and its models with which of them reply, so a working one is picked at a glance.
 */
@Composable
internal fun AssistantServiceBlock(
    endpoint: String,
    onEndpoint: (String) -> Unit,
    key: String,
    onKey: (String) -> Unit,
    model: String,
    onModel: (String) -> Unit,
    models: List<String>,
    probe: Pair<Boolean, String>?,
    probeMs: Long?,
    probing: Boolean,
    onProbe: () -> Unit,
    profile: () -> AssistantProfile,
    onFullCheck: () -> Unit,
) {
    val cs = AlphaTheme.colorScheme
    val scope = rememberCoroutineScope()
    val address = endpoint.trim()
    var health by remember(address) { mutableStateOf(AssistantStore.modelHealth(address)) }
    var checking by remember { mutableStateOf(emptySet<String>()) }
    var run by remember { mutableStateOf<Job?>(null) }
    var runDone by remember { mutableStateOf(0) }
    DisposableEffect(address) { onDispose { run?.cancel() } }
    val known = models.filter { it in health }
    val alive = known.count { health[it]?.ok == true }
    val silent = known.size - alive

    fun record(m: String, h: ModelHealth) {
        health = health + (m to h)
        checking = checking - m
        AssistantStore.setModelHealth(address, health)
    }
    fun checkAll() {
        if (run?.isActive == true) return
        runDone = 0
        run = scope.launch {
            try {
                AssistantModelPing.pingAll(profile(), key.trim(), models, { m -> checking = checking + m }) { m, h -> record(m, h); runDone++ }
            } finally {
                checking = emptySet()
            }
        }
    }
    fun checkOne(m: String) {
        if (m in checking) return
        checking = checking + m
        scope.launch { record(m, AssistantModelPing.ping(profile(), key.trim(), m)) }
    }

    OptionSection(stringResource(R.string.assistant_service))
    OptionGroup {
        StatusBanner(probe, probeMs, probing, models.size, alive.takeIf { known.isNotEmpty() }, onProbe)
        InlineField(stringResource(R.string.assistant_endpoint_short), endpoint, onEndpoint, "https://api.example.com/v1", KeyboardType.Uri, secret = false)
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PROVIDERS.forEach { (label, url) ->
                FilterChip(label, null, address.trimEnd('/') == url) { onEndpoint(url) }
            }
        }
        HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = cs.alphaBorder)
        InlineField(stringResource(R.string.assistant_key), key, onKey, "sk-…", KeyboardType.Password, secret = true)
    }

    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.assistant_model).uppercase(), color = cs.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp, modifier = Modifier.weight(1f))
        if (models.isNotEmpty()) {
            val active = run?.isActive == true
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (active) cs.bgTertiary else cs.accent)
                    .clickable { if (active) run?.cancel() else checkAll() }.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!active) Icon(AlphaIcons.Filled.Speed, null, tint = Color.White, modifier = Modifier.size(14.dp))
                if (!active) Spacer(Modifier.width(6.dp))
                Text(stringResource(if (active) R.string.assistant_models_stop else R.string.assistant_models_check_all),
                    color = if (active) cs.textPrimary else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    OptionGroup {
        if (run?.isActive == true) {
            val done = runDone.coerceAtMost(models.size)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)) {
                Text(stringResource(R.string.assistant_models_progress, done, models.size), color = cs.textSecondary, fontSize = 12.5.sp)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(cs.alphaBorder)) {
                    Box(Modifier.fillMaxWidth(if (models.isEmpty()) 0f else done.toFloat() / models.size).height(4.dp).background(cs.accent))
                }
            }
        }
        var picked by rememberSaveable { mutableStateOf<ModelFilter?>(null) }
        val filter = picked ?: if (alive > 0) ModelFilter.ALIVE else ModelFilter.ALL
        if (known.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(stringResource(R.string.assistant_models_alive, alive), OK_GREEN, filter == ModelFilter.ALIVE) { picked = ModelFilter.ALIVE }
            FilterChip(stringResource(R.string.assistant_models_silent, silent), cs.danger, filter == ModelFilter.SILENT) { picked = ModelFilter.SILENT }
            FilterChip(stringResource(R.string.assistant_models_all, models.size), null, filter == ModelFilter.ALL) { picked = ModelFilter.ALL }
        }
        var query by rememberSaveable { mutableStateOf("") }
        SearchRow(query) { query = it }

        val q = query.trim()
        val rank = compareBy<String>(
            { health[it]?.let { h -> if (h.ok) 0 else 2 } ?: 1 },
            { health[it]?.takeIf { h -> h.ok }?.ms ?: 0L },
            { it },
        )
        val list = models.asSequence()
            .filter { q.isEmpty() || it.contains(q, ignoreCase = true) }
            .filter {
                when (filter) {
                    ModelFilter.ALL -> true
                    ModelFilter.ALIVE -> health[it]?.ok == true || it in checking
                    ModelFilter.SILENT -> health[it]?.ok == false
                }
            }
            .sortedWith(rank).toList()
            .let { l -> if (model.isNotBlank() && model in l) listOf(model) + (l - model) else l }
        var expanded by rememberSaveable { mutableStateOf(false) }
        val shown = if (expanded || q.isNotEmpty()) list else list.take(SHOWN)

        if (q.isNotEmpty() && models.none { it.equals(q, ignoreCase = true) }) {
            ModelLine(q, null, checking = false, selected = model == q, label = stringResource(R.string.assistant_models_use, q)) { onModel(q) }
        }
        if (models.isEmpty() && model.isNotBlank() && q.isEmpty()) {
            ModelLine(model, null, checking = false, selected = true) {}
        }
        shown.forEach { m ->
            val h = health[m]
            ModelLine(m, h, checking = m in checking, selected = m == model) { if (h?.ok == false) checkOne(m) else onModel(m) }
        }
        if (shown.size < list.size) {
            Text(
                stringResource(R.string.assistant_models_more, list.size - shown.size), color = cs.accent, fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { expanded = true }.padding(vertical = 12.dp),
            )
        }
        if (models.isEmpty()) Text(
            stringResource(R.string.assistant_models_empty), color = cs.textMuted, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    if (models.isNotEmpty()) OptionNote(stringResource(R.string.assistant_models_note))
    Spacer(Modifier.height(10.dp))
    OptionGroup {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onFullCheck).padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AlphaIcons.Outlined.Check, null, tint = cs.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.assistant_check_section), color = cs.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(AlphaIcons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = cs.textMuted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun StatusBanner(probe: Pair<Boolean, String>?, ms: Long?, probing: Boolean, models: Int, alive: Int?, onProbe: () -> Unit) {
    val ok = probe?.first == true
    val failed = probe?.first == false
    val brush = when {
        ok -> Brush.linearGradient(listOf(Color(0xFF1E5A45), Color(0xFF173A3A)))
        failed -> Brush.linearGradient(listOf(Color(0xFF6A2330), Color(0xFF3E1C2C)))
        else -> Brush.linearGradient(listOf(Color(0xFF3A3463), Color(0xFF2A2550)))
    }
    Column(Modifier.fillMaxWidth().background(brush).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dot = when { probing -> Color.White.copy(alpha = 0.6f); ok -> OK_GREEN; failed -> Color(0xFFFF5C5C); else -> Color.White.copy(alpha = 0.4f) }
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(when { probing -> R.string.assistant_probing; ok -> R.string.assistant_svc_connected; failed -> R.string.assistant_svc_failed; else -> R.string.assistant_svc_unchecked }),
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
                if (failed && !probing) Text(probe!!.second, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 2)
            }
            Text(
                stringResource(if (probe == null) R.string.assistant_check_short else R.string.assistant_svc_again),
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f))
                    .clickable(enabled = !probing, onClick = onProbe).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (ok && !probing) Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            Stat(ms?.let { secs(it) } ?: "—", stringResource(R.string.assistant_svc_reply), Modifier.weight(1f))
            Stat(models.toString(), stringResource(R.string.assistant_svc_models), Modifier.weight(1f))
            Stat(alive?.toString() ?: "—", stringResource(R.string.assistant_svc_alive), Modifier.weight(1f))
        }
    }
}

@Composable
private fun secs(ms: Long): String = stringResource(R.string.assistant_seconds, "%.1f".format(ms / 1000.0))

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.72f), fontSize = 11.5.sp)
    }
}

@Composable
private fun InlineField(label: String, value: String, onChange: (String) -> Unit, hint: String, type: KeyboardType, secret: Boolean) {
    val cs = AlphaTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = cs.textMuted, fontSize = 13.sp, modifier = Modifier.width(64.dp))
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            if (value.isEmpty()) Text(hint, color = cs.textMuted, fontSize = 15.sp, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = cs.textPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(cs.accent),
                visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (secret && shown) KeyboardType.Text else type, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (secret) Box(
            Modifier.size(40.dp).clip(CircleShape).clickable { shown = !shown },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (shown) AlphaIcons.Outlined.VisibilityOff else AlphaIcons.Outlined.Visibility,
                stringResource(R.string.assistant_key_show), tint = cs.textMuted, modifier = Modifier.size(20.dp))
        } else Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun SearchRow(query: String, onChange: (String) -> Unit) {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(cs.bgTertiary.copy(alpha = 0.5f)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AlphaIcons.Outlined.Search, null, tint = cs.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.assistant_models_search), color = cs.textMuted, fontSize = 14.5.sp)
            BasicTextField(
                value = query, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = cs.textPrimary, fontSize = 14.5.sp),
                cursorBrush = SolidColor(cs.accent),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FilterChip(label: String, dot: Color?, on: Boolean, onClick: () -> Unit) {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) cs.accent.copy(alpha = 0.22f) else cs.bgTertiary)
            .clickable(onClick = onClick).padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (on) cs.textPrimary else cs.textSecondary, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun ModelLine(model: String, health: ModelHealth?, checking: Boolean, selected: Boolean, label: String? = null, onClick: () -> Unit) {
    val cs = AlphaTheme.colorScheme
    val dead = health?.ok == false && !checking
    Row(
        Modifier.fillMaxWidth().background(if (selected) cs.accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = !checking, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot = when {
            checking -> cs.accent
            health == null -> cs.textMuted.copy(alpha = 0.5f)
            health.ok -> OK_GREEN
            else -> Color(0xFFFF5C5C)
        }
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(12.dp))
        Text(
            label ?: model, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (dead) cs.textMuted else cs.textPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textDecoration = if (dead) TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        when {
            checking -> Text(stringResource(R.string.assistant_models_checking), color = cs.textMuted, fontSize = 12.5.sp)
            health?.ok == true -> Text(secs(health.ms), color = if (health.ms < 3000) OK_GREEN else SLOW_AMBER, fontSize = 12.5.sp)
            health != null -> Text(whyOf(health.why), color = Color(0xFFFF8A8A), fontSize = 12.5.sp, maxLines = 1)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(AlphaIcons.Outlined.Check, null, tint = cs.accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun whyOf(why: String): String {
    val kind = why.substringBefore(':')
    val code = why.substringAfter(':', "")
    val text = stringResource(
        when (kind) {
            AssistantModelPing.WHY_SILENT, AssistantError.Kind.TIMEOUT.name -> R.string.assistant_ping_silent
            AssistantError.Kind.RATE_LIMIT.name -> R.string.assistant_ping_limit
            AssistantError.Kind.BAD_KEY.name -> R.string.assistant_ping_denied
            AssistantError.Kind.NOT_FOUND.name -> R.string.assistant_ping_missing
            else -> R.string.assistant_ping_error
        },
    )
    return if (code.isNotEmpty()) "$text $code" else text
}
