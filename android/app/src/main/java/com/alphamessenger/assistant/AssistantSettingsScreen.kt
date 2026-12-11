package com.alphamessenger.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.data.AlphaCoreRepository
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionDivider
import com.alphamessenger.ui.components.OptionNote
import com.alphamessenger.ui.components.OptionRow
import com.alphamessenger.ui.components.OptionScreen
import com.alphamessenger.ui.components.OptionSection
import com.alphamessenger.ui.components.OptionSwitchRow
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaTheme
import kotlinx.coroutines.launch

/** Settings → Assistant: the profiles, a new one, and the journal. */
@Composable
fun AssistantSettingsScreen(
    repository: AlphaCoreRepository,
    onBack: () -> Unit,
    onEdit: (profileId: String?) -> Unit,
    onNewCouncil: () -> Unit,
    onJournal: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
) {
    val ctx = LocalContext.current
    AssistantStore.init(ctx)
    val profiles by AssistantStore.profiles.collectAsState()
    OptionScreen(title = stringResource(R.string.assistant_title), onBack = onBack) {
        OptionNote(stringResource(R.string.assistant_intro))
        if (profiles.isNotEmpty()) {
            OptionSection(stringResource(R.string.assistant_profiles))
            OptionGroup {
                profiles.forEachIndexed { i, p ->
                    if (i > 0) OptionDivider()
                    OptionRow(
                        title = p.name.ifBlank { p.model },
                        subtitle = if (p.isCouncil) p.members.mapNotNull { id -> profiles.firstOrNull { it.id == id }?.name }.joinToString(", ")
                            else listOf(p.model, hostOf(p.endpoint)).filter { it.isNotBlank() }.joinToString(" · "),
                        icon = AlphaIcons.Outlined.AutoAwesome,
                        onClick = { onEdit(p.id) },
                        trailing = {
                            Text(
                                stringResource(R.string.assistant_open_chat),
                                color = AlphaTheme.colorScheme.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpenChat(p.chatId) }.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OptionGroup {
            OptionRow(title = stringResource(R.string.assistant_add), icon = AlphaIcons.Outlined.Add, onClick = { onEdit(null) })
            OptionDivider()
            val singles = profiles.count { !it.isCouncil }
            OptionRow(
                title = stringResource(R.string.assistant_council_new),
                subtitle = stringResource(if (singles >= 2) R.string.assistant_council_hint else R.string.assistant_council_need),
                icon = AlphaIcons.Outlined.Hub,
                onClick = if (singles >= 2) onNewCouncil else null,
                chevron = singles >= 2,
            )
            OptionDivider()
            OptionRow(title = stringResource(R.string.assistant_journal), subtitle = stringResource(R.string.assistant_journal_hint), icon = AlphaIcons.Outlined.History, onClick = onJournal)
        }
        SearchSources()
        OptionNote(stringResource(R.string.assistant_privacy_note))
        AssistantTransferGroup(repository)
    }
}

/** Search keys and addresses, one list for every assistant; a spent one hands over to the next. */
@Composable
private fun SearchSources() {
    val cs = AlphaTheme.colorScheme
    var sources by remember { mutableStateOf(AssistantStore.searchSources()) }
    var draft by remember { mutableStateOf("") }
    fun store(list: List<String>) { AssistantStore.setSearchKey(list.joinToString("\n")); sources = AssistantStore.searchSources() }
    OptionSection(stringResource(R.string.assistant_search_title))
    OptionGroup {
        sources.forEachIndexed { i, s ->
            if (i > 0) OptionDivider()
            OptionRow(
                title = maskedSource(s),
                subtitle = listOfNotNull(
                    sourceKind(s),
                    if (AssistantWeb.spent(s)) stringResource(R.string.assistant_search_spent) else null,
                ).joinToString(" · "),
                icon = if (s.startsWith("https://")) AlphaIcons.Outlined.Language else AlphaIcons.Outlined.Key,
                trailing = {
                    androidx.compose.material3.IconButton(onClick = { store(sources - s) }) {
                        androidx.compose.material3.Icon(AlphaIcons.Outlined.DeleteOutline, stringResource(R.string.common_delete), tint = cs.textMuted)
                    }
                },
            )
        }
        if (sources.isNotEmpty()) OptionDivider()
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                Field(draft, { draft = it.trim() }, stringResource(R.string.assistant_search_add), "tvly-…", secret = !draft.startsWith("https://"))
            }
            Text(
                stringResource(R.string.common_add),
                color = if (draft.isNotBlank()) cs.accent else cs.textMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = draft.isNotBlank()) { store(sources + draft); draft = "" }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            )
        }
    }
    OptionNote(stringResource(R.string.assistant_search_note))
}

/** Never the whole key on screen: its kind and last characters. */
private fun maskedSource(s: String): String =
    if (s.startsWith("https://")) s.removePrefix("https://").trimEnd('/') else s.take(5) + "…" + s.takeLast(4)

private fun sourceKind(s: String): String = when {
    s.startsWith("https://") -> "SearXNG"
    s.startsWith("tvly-") -> "Tavily"
    else -> "Brave Search"
}

private fun hostOf(endpoint: String): String =
    endpoint.substringAfter("://").substringBefore('/').take(40)

/** One profile: the service, the model, how it may reach it and what it may do. */
@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun AssistantProfileScreen(
    profileId: String?,
    repository: AlphaCoreRepository,
    newCouncil: Boolean = false,
    onBack: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onJournal: () -> Unit,
) {
    val ctx = LocalContext.current
    AssistantStore.init(ctx)
    val cs = AlphaTheme.colorScheme
    val scope = rememberCoroutineScope()
    val existing = remember(profileId) { profileId?.let { AssistantStore.profile(it) } }
    val id = remember(profileId) { existing?.id ?: java.util.UUID.randomUUID().toString().replace("-", "").take(12) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var endpoint by rememberSaveable { mutableStateOf(existing?.endpoint ?: "https://") }
    var key by rememberSaveable { mutableStateOf(existing?.let { AssistantStore.apiKey(it.id) } ?: "") }
    var model by rememberSaveable { mutableStateOf(existing?.model ?: "") }
    var system by rememberSaveable { mutableStateOf(existing?.systemPrompt ?: "") }
    var stt by rememberSaveable { mutableStateOf(existing?.sttModel ?: "") }
    var perms by remember { mutableStateOf(existing?.perms ?: setOf(AssistantPerm.SHARE)) }
    var imageModel by rememberSaveable { mutableStateOf(existing?.imageModel ?: "") }
    var ttsModel by rememberSaveable { mutableStateOf(existing?.ttsModel ?: "") }
    var ttsVoice by rememberSaveable { mutableStateOf(existing?.ttsVoice ?: "alloy") }
    var videoModel by rememberSaveable { mutableStateOf(existing?.videoModel ?: "") }
    val council = newCouncil || existing?.isCouncil == true
    var members by remember { mutableStateOf(existing?.members ?: emptyList()) }
    var eachOwn by rememberSaveable { mutableStateOf(existing?.eachOwn ?: false) }
    var memoryOn by rememberSaveable { mutableStateOf(existing?.memory ?: false) }
    var thinking by rememberSaveable { mutableStateOf(existing?.thinking ?: AssistantThinking.AUTO) }
    var contextK by rememberSaveable { mutableStateOf(existing?.context ?: AssistantProfile.CONTEXT_AUTO) }
    val memory by AssistantStore.memory.collectAsState()
    var clearingMemory by remember { mutableStateOf(false) }
    val allProfiles by AssistantStore.profiles.collectAsState()
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var probe by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var probing by remember { mutableStateOf(false) }
    var probeMs by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val errText = errorTexts()

    fun current() = AssistantProfile(
        id, name.trim(), endpoint.trim(), model.trim(), system.trim(), stt.trim(), perms,
        imageModel = imageModel.trim(), ttsModel = ttsModel.trim(), ttsVoice = ttsVoice.trim().ifBlank { "alloy" }, videoModel = videoModel.trim(),
        members = if (council) members else emptyList(), eachOwn = eachOwn, memory = memoryOn,
        thinking = if (council) AssistantThinking.AUTO else thinking,
        context = contextK,
    )

    var sheet by remember { mutableStateOf<ProfileSheet?>(null) }
    val fill = AssistantStore.contextFill.collectAsState().value[AssistantProfile.CHAT_PREFIX + id]
    fun saveProfile(): AssistantProfile {
        val p = current().let { if (it.name.isBlank()) it.copy(name = ctx.getString(if (council) R.string.assistant_council else R.string.assistant_title)) else it }
        AssistantStore.save(p, key.trim())
        return p
    }
    fun runProbe() {
        if (probing) return
        probing = true
        probe = null
        scope.launch {
            val t0 = System.currentTimeMillis()
            probe = try {
                val list = AssistantClient.models(current(), key.trim())
                models = list
                if (model.isBlank() && list.isNotEmpty()) model = list.first()
                probeMs = System.currentTimeMillis() - t0
                true to ctx.getString(R.string.assistant_probe_ok, list.size, (System.currentTimeMillis() - t0) / 100 / 10.0)
            } catch (e: AssistantFailure) {
                false to (errText[e.error.kind] ?: e.error.kind.name) + (e.error.code.takeIf { it > 0 }?.let { " ($it)" } ?: "")
            } catch (e: Exception) {
                false to (e.message ?: e.javaClass.simpleName)
            }
            probing = false
        }
    }
    // The model list is what the open service block is built on, so it is fetched as the page opens.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!council && key.isNotBlank() && endpoint.trim().length > "https://".length) runProbe()
    }
    val canOpen = !council || members.size >= 2
    fun saveAndOpen() {
        if (!canOpen) {
            android.widget.Toast.makeText(ctx, ctx.getString(R.string.assistant_council_need), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val p = saveProfile()
        scope.launch {
            runCatching { repository.ensureAssistantChat(p.id, p.name) }
            onOpenChat(p.chatId)
        }
    }

    OptionScreen(
        title = "",
        onBack = onBack,
        actions = {
            Text(
                stringResource(R.string.common_done), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 10.dp).clip(RoundedCornerShape(18.dp)).background(cs.accent)
                    .clickable { saveProfile(); onBack() }.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
    ) {
        ProfileHero(
            name = name.ifBlank { stringResource(if (council) R.string.assistant_council else R.string.assistant_new) },
            model = if (council) members.mapNotNull { m -> allProfiles.firstOrNull { it.id == m }?.name }.joinToString(", ") else model,
            probe = probe, probing = probing,
            onRename = { sheet = ProfileSheet.NAME },
        )
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickAction(AlphaIcons.Outlined.Chat, stringResource(R.string.assistant_open_chat), Modifier.weight(1f)) { saveAndOpen() }
            if (!council) QuickAction(AlphaIcons.Outlined.Refresh, stringResource(R.string.assistant_check_short), Modifier.weight(1f)) { runProbe() }
            QuickAction(AlphaIcons.Outlined.History, stringResource(R.string.assistant_journal), Modifier.weight(1f), onJournal)
        }

        if (council) {
            OptionSection(stringResource(R.string.assistant_council_members))
            OptionGroup {
                allProfiles.filter { !it.isCouncil }.forEachIndexed { i, p ->
                    if (i > 0) OptionDivider()
                    OptionSwitchRow(p.name, p.model, p.id in members, { members = if (it) (members + p.id).take(3) else members - p.id })
                }
            }
            OptionNote(stringResource(R.string.assistant_council_members_hint))
            OptionSection(stringResource(R.string.assistant_council_mode))
            OptionGroup {
                com.alphamessenger.ui.components.OptionChoiceRow(stringResource(R.string.assistant_council_common), stringResource(R.string.assistant_council_common_hint), !eachOwn) { eachOwn = false }
                OptionDivider()
                com.alphamessenger.ui.components.OptionChoiceRow(stringResource(R.string.assistant_council_each), stringResource(R.string.assistant_council_each_hint), eachOwn) { eachOwn = true }
            }
        } else {
            AssistantServiceBlock(
                endpoint = endpoint, onEndpoint = { endpoint = it; probe = null },
                key = key, onKey = { key = it; probe = null },
                model = model, onModel = { model = it },
                models = models, probe = probe, probeMs = probeMs, probing = probing,
                onProbe = { runProbe() }, profile = { current() },
                onFullCheck = { sheet = ProfileSheet.CHECK },
            )
        }

        OptionSection(stringResource(R.string.assistant_behaviour))
        OptionGroup {
            TileRow(AlphaIcons.Outlined.Description, TILE_GREEN, stringResource(R.string.assistant_instruction),
                system.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: stringResource(R.string.assistant_instruction_hint)) { sheet = ProfileSheet.INSTRUCTION }
            if (!council) {
                TileDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tile(AlphaIcons.Outlined.AutoAwesome, TILE_PINK)
                        Spacer(Modifier.width(14.dp))
                        Text(stringResource(R.string.assistant_thinking), color = cs.textPrimary, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    val levels = AssistantThinking.entries
                    Segments(levels.map { stringResource(thinkingShort(it)) }, levels.indexOf(thinking), cs) { thinking = levels[it] }
                }
            }
            TileDivider()
            ContextBlock(contextK, fill) { contextK = it }
        }
        OptionNote(stringResource(R.string.assistant_context_note))

        if (!council) {
            OptionSection(stringResource(R.string.assistant_skills))
            OptionGroup {
                val off = stringResource(R.string.assistant_skill_off)
                TileRow(AlphaIcons.Outlined.Image, TILE_ROSE, stringResource(R.string.assistant_image_model), imageModel.ifBlank { off }) { sheet = ProfileSheet.IMAGE }
                TileDivider()
                TileRow(AlphaIcons.Outlined.VolumeUp, TILE_TEAL, stringResource(R.string.assistant_tts_model),
                    if (ttsModel.isBlank()) off else "$ttsModel · ${ttsVoice.ifBlank { "alloy" }}") { sheet = ProfileSheet.SPEECH }
                TileDivider()
                TileRow(AlphaIcons.Outlined.Mic, TILE_INDIGO, stringResource(R.string.assistant_stt), stt.ifBlank { off }) { sheet = ProfileSheet.STT }
                TileDivider()
                TileRow(AlphaIcons.Outlined.Videocam, TILE_GRAY, stringResource(R.string.assistant_video_model),
                    videoModel.ifBlank { stringResource(R.string.assistant_video_later) }) { sheet = ProfileSheet.VIDEO }
            }
            OptionNote(stringResource(R.string.assistant_skills_note))

            OptionSection(stringResource(R.string.assistant_perms))
            OptionGroup {
                @Composable
                fun perm(p: AssistantPerm, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: Int, hint: Int) {
                    TileSwitchRow(icon, color, stringResource(title), stringResource(hint), p in perms) { perms = if (it) perms + p else perms - p }
                }
                perm(AssistantPerm.WEB, AlphaIcons.Outlined.Search, TILE_BLUE, R.string.assistant_perm_web, R.string.assistant_perm_web_hint)
                TileDivider()
                perm(AssistantPerm.CONNECTION, AlphaIcons.Filled.Speed, TILE_GREEN, R.string.assistant_perm_connection, R.string.assistant_perm_connection_hint)
                TileDivider()
                perm(AssistantPerm.THEMES, AlphaIcons.Outlined.Palette, TILE_PINK, R.string.assistant_perm_themes, R.string.assistant_perm_themes_hint)
                TileDivider()
                perm(AssistantPerm.SHARE, AlphaIcons.AutoMirrored.Filled.Forward, TILE_AMBER, R.string.assistant_perm_share, R.string.assistant_perm_share_hint)
                TileDivider()
                TileRow(AlphaIcons.Outlined.Lock, TILE_GRAY, stringResource(R.string.assistant_perm_chats), stringResource(R.string.assistant_perm_chats_hint), onClick = null)
            }
        }

        OptionSection(stringResource(R.string.assistant_memory))
        OptionGroup {
            TileSwitchRow(AlphaIcons.Outlined.Hub, TILE_INDIGO, stringResource(R.string.assistant_memory_on), stringResource(R.string.assistant_memory_hint), memoryOn) { memoryOn = it }
            val facts = memory[id].orEmpty()
            facts.asReversed().forEach { f ->
                TileDivider()
                Row(Modifier.fillMaxWidth().padding(start = 66.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.text, color = cs.textPrimary, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                    androidx.compose.material3.IconButton(onClick = { AssistantStore.forgetAt(id, f.at) }) {
                        androidx.compose.material3.Icon(AlphaIcons.Outlined.Close, stringResource(R.string.common_delete), tint = cs.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (facts.isNotEmpty()) {
                TileDivider()
                Text(
                    stringResource(R.string.assistant_memory_clear), color = cs.danger, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { clearingMemory = true }.padding(start = 66.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
                )
            }
        }
        OptionNote(stringResource(if (memory[id].isNullOrEmpty()) R.string.assistant_memory_empty else R.string.assistant_memory_note))
        if (clearingMemory) AlertDialog(
            onDismissRequest = { clearingMemory = false },
            containerColor = cs.bgSecondary,
            title = { Text(stringResource(R.string.assistant_memory_clear_q), color = cs.textPrimary) },
            confirmButton = {
                TextButton(onClick = {
                    AssistantStore.clearMemory(id)
                    AssistantStore.log(name, JournalEntry.Kind.ACT, "memory_cleared", "")
                    clearingMemory = false
                }) { Text(stringResource(R.string.assistant_memory_clear), color = cs.danger) }
            },
            dismissButton = { TextButton(onClick = { clearingMemory = false }) { Text(stringResource(R.string.common_cancel), color = cs.textMuted) } },
        )

        if (existing != null) {
            Spacer(Modifier.height(22.dp))
            OptionGroup {
                Text(
                    stringResource(R.string.assistant_delete), color = cs.danger, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(vertical = 15.dp),
                )
            }
        }
        OptionNote(stringResource(R.string.assistant_privacy_note))
        Spacer(Modifier.height(24.dp))
    }

    sheet?.let { which ->
        com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = { sheet = null }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 18.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (which) {
                    ProfileSheet.NAME -> {
                        SheetTitle(stringResource(R.string.assistant_name))
                        Field(name, { name = it }, stringResource(R.string.assistant_name), stringResource(if (council) R.string.assistant_council else R.string.assistant_name_hint))
                    }
                    ProfileSheet.CHECK -> {
                        SheetTitle(stringResource(R.string.assistant_check_section))
                        ModelCheck(profile = { current() }, key = { key.trim() })
                    }
                    ProfileSheet.INSTRUCTION -> {
                        SheetTitle(stringResource(R.string.assistant_instruction))
                        Field(system, { system = it }, stringResource(R.string.assistant_instruction), stringResource(R.string.assistant_instruction_hint), singleLine = false)
                    }
                    ProfileSheet.IMAGE -> {
                        SheetTitle(stringResource(R.string.assistant_image_model))
                        Field(imageModel, { imageModel = it }, stringResource(R.string.assistant_image_model), "gpt-image-1")
                    }
                    ProfileSheet.SPEECH -> {
                        SheetTitle(stringResource(R.string.assistant_tts_model))
                        Field(ttsModel, { ttsModel = it }, stringResource(R.string.assistant_tts_model), "tts-1")
                        Field(ttsVoice, { ttsVoice = it }, stringResource(R.string.assistant_tts_voice), "alloy")
                    }
                    ProfileSheet.STT -> {
                        SheetTitle(stringResource(R.string.assistant_stt))
                        Field(stt, { stt = it }, stringResource(R.string.assistant_stt), "whisper-1")
                    }
                    ProfileSheet.VIDEO -> {
                        SheetTitle(stringResource(R.string.assistant_video_model))
                        Field(videoModel, { videoModel = it }, stringResource(R.string.assistant_video_model), stringResource(R.string.assistant_video_later))
                    }
                }
                Text(
                    stringResource(R.string.common_done), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.accent)
                        .clickable { sheet = null }.padding(vertical = 13.dp),
                )
            }
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = cs.bgSecondary,
            title = { Text(stringResource(R.string.assistant_delete_q), color = cs.textPrimary) },
            text = { Text(stringResource(R.string.assistant_delete_text), color = cs.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    AssistantStore.delete(existing.id)
                    scope.launch {
                        runCatching { repository.assistantConversations(existing.id).forEach { repository.deleteChat(it.chatId) } }
                        runCatching { repository.deleteChat(existing.chatId) }
                        onBack()
                    }
                }) { Text(stringResource(R.string.common_delete), color = cs.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel), color = cs.textMuted) } },
        )
    }
}


/** What a row of the profile opens. */
private enum class ProfileSheet { NAME, CHECK, INSTRUCTION, IMAGE, SPEECH, STT, VIDEO }

private val TILE_BLUE = Color(0xFF3B6CF0)
private val TILE_AMBER = Color(0xFFE0A530)
private val TILE_TEAL = Color(0xFF1FA7B5)
private val TILE_GREEN = Color(0xFF2FA572)
private val TILE_PINK = Color(0xFFC2569B)
private val TILE_ROSE = Color(0xFFD9488B)
private val TILE_INDIGO = Color(0xFF6C63D9)
private val TILE_ORANGE = Color(0xFFE0663A)
private val TILE_GRAY = Color(0xFF5E5A7A)

/** The profile's face: avatar, name, model and whether the service answers. */
@Composable
private fun ProfileHero(name: String, model: String, probe: Pair<Boolean, String>?, probing: Boolean, onRename: () -> Unit) {
    val cs = AlphaTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AssistantAvatar(88.dp)
        Row(
            Modifier.padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onRename).padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, color = cs.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            androidx.compose.material3.Icon(AlphaIcons.Outlined.Edit, stringResource(R.string.assistant_name), tint = cs.textMuted, modifier = Modifier.size(18.dp))
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (model.isNotBlank()) Text(
                model, color = cs.textSecondary, fontSize = 13.sp, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(12.dp)).background(cs.bgSecondary).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            when {
                probing -> Text(stringResource(R.string.assistant_probing), color = cs.textMuted, fontSize = 13.sp)
                probe != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (probe.first) Color(0xFF34C759) else cs.danger))
                    Spacer(Modifier.width(5.dp))
                    Text(probe.second, color = if (probe.first) cs.textMuted else cs.danger, fontSize = 13.sp, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = AlphaTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(cs.bgSecondary).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        androidx.compose.material3.Icon(icon, null, tint = cs.accent, modifier = Modifier.size(21.dp))
        Text(label, color = cs.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun Tile(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    androidx.compose.foundation.layout.Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(color),
        contentAlignment = Alignment.Center,
    ) { androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp)) }
}

@Composable
private fun TileDivider() {
    androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 64.dp), thickness = 0.5.dp, color = AlphaTheme.colorScheme.alphaBorder)
}

/** A settings row with a solid coloured icon, as the system settings draw them. */
@Composable
private fun TileRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    title: String,
    subtitle: String?,
    value: String? = null,
    onClick: (() -> Unit)?,
) {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(icon, color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = cs.textPrimary, fontSize = 16.sp)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = cs.textMuted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, color = cs.textMuted, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp))
        }
        if (onClick != null) androidx.compose.material3.Icon(
            AlphaIcons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = cs.textMuted, modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TileSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, onValueChange = onChange, role = androidx.compose.ui.semantics.Role.Switch)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(icon, if (checked) color else TILE_GRAY)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = cs.textPrimary, fontSize = 16.sp)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = cs.textMuted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(8.dp))
        androidx.compose.material3.Switch(
            checked = checked, onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = cs.accent, checkedThumbColor = Color.White,
                uncheckedTrackColor = cs.bgTertiary, uncheckedThumbColor = cs.textMuted, uncheckedBorderColor = cs.alphaBorder,
            ),
        )
    }
}

/** The model's context: a ring of how full it is now, and its size picked from chips. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun ContextBlock(selected: Int, fill: Float?, onPick: (Int) -> Unit) {
    val cs = AlphaTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val shown = if (selected == AssistantProfile.CONTEXT_FULL) null else fill
            val ring = if ((shown ?: 0f) >= 0.85f) cs.danger else TILE_ORANGE
            val track = cs.alphaBorder
            androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
                val w = 4.5.dp.toPx()
                val inset = w / 2
                val arcSize = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                drawArc(track, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                if ((shown ?: 0f) > 0f) drawArc(ring, -90f, 360f * shown!!, false, topLeft, arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.assistant_context), color = cs.textPrimary, fontSize = 16.sp)
                Text(
                    when {
                        selected == AssistantProfile.CONTEXT_FULL -> stringResource(R.string.assistant_context_full_hint)
                        shown != null -> stringResource(R.string.assistant_context_status, (shown * 100).toInt())
                        else -> stringResource(R.string.assistant_context_empty)
                    },
                    color = cs.textMuted, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val choices = listOf(AssistantProfile.CONTEXT_AUTO) + AssistantProfile.CONTEXT_SIZES + AssistantProfile.CONTEXT_FULL
            choices.forEach { k ->
                val label = when (k) {
                    AssistantProfile.CONTEXT_AUTO -> stringResource(R.string.assistant_context_auto, AssistantProfile.AUTO_CONTEXT_K)
                    AssistantProfile.CONTEXT_FULL -> stringResource(R.string.assistant_context_full)
                    else -> if (k >= 1000) "${k / 1000}M" else "${k}K"
                }
                Chip(label, selected == k) { onPick(k) }
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val cs = AlphaTheme.colorScheme
    Text(
        label, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        color = if (on) Color.White else cs.textSecondary,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) cs.accent else cs.bgTertiary)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, color = AlphaTheme.colorScheme.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    type: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    singleLine: Boolean = true,
) {
    val cs = AlphaTheme.colorScheme
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder, color = cs.textMuted) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = !secret && type == KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = cs.textPrimary, unfocusedTextColor = cs.textPrimary,
            focusedBorderColor = cs.accent, unfocusedBorderColor = cs.alphaBorder,
            focusedLabelColor = cs.accent, unfocusedLabelColor = cs.textMuted, cursorColor = cs.accent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun errorTexts(): Map<AssistantError.Kind, String> = mapOf(
    AssistantError.Kind.NO_NETWORK to stringResource(R.string.assistant_err_network),
    AssistantError.Kind.TIMEOUT to stringResource(R.string.assistant_err_timeout),
    AssistantError.Kind.TOR_DOWN to stringResource(R.string.assistant_err_tor),
    AssistantError.Kind.BAD_KEY to stringResource(R.string.assistant_err_key),
    AssistantError.Kind.NOT_FOUND to stringResource(R.string.assistant_err_not_found),
    AssistantError.Kind.RATE_LIMIT to stringResource(R.string.assistant_err_rate),
    AssistantError.Kind.SERVER to stringResource(R.string.assistant_err_server),
    AssistantError.Kind.BAD_ADDRESS to stringResource(R.string.assistant_err_address_text),
    AssistantError.Kind.BAD_REQUEST to stringResource(R.string.assistant_err_bad_request),
)

/** What the assistants did: facts only (never message text), newest first. */
@Composable
fun AssistantJournalScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    AssistantStore.init(ctx)
    val cs = AlphaTheme.colorScheme
    val entries by AssistantStore.journal.collectAsState()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val fmt = remember { java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()) }
    OptionScreen(
        title = stringResource(R.string.assistant_journal),
        onBack = onBack,
        actions = {
            if (entries.isNotEmpty()) Text(
                stringResource(R.string.assistant_journal_clear), color = cs.accent, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { AssistantStore.clearJournal() }.padding(10.dp),
            )
        },
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                null to stringResource(R.string.assistant_journal_all),
                JournalEntry.Kind.ACT.name to stringResource(R.string.assistant_journal_actions),
                JournalEntry.Kind.ERR.name to stringResource(R.string.assistant_journal_errors),
                JournalEntry.Kind.PERM.name to stringResource(R.string.assistant_journal_perms),
            ).forEach { (k, label) ->
                val on = filter == k
                Text(
                    label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (on) Color.White else cs.textSecondary,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) cs.accent else cs.bgSecondary)
                        .clickable { filter = k }.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        val shown = entries.filter { filter == null || it.kind.name == filter }
        if (shown.isEmpty()) {
            OptionNote(stringResource(R.string.assistant_journal_empty))
        } else OptionGroup {
            shown.forEachIndexed { i, e ->
                if (i > 0) OptionDivider(inset = false)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    val dot = when (e.kind) {
                        JournalEntry.Kind.ERR -> Color(0xFFFF6B6E)
                        JournalEntry.Kind.PERM -> Color(0xFFFFC46B)
                        JournalEntry.Kind.WEB -> Color(0xFF9AB7FF)
                        JournalEntry.Kind.ACT -> Color(0xFF6FD3A0)
                    }
                    Text("●", color = dot, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp, end = 10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(journalTitle(e), color = cs.textPrimary, fontSize = 14.5.sp)
                        Text(
                            listOf(fmt.format(java.util.Date(e.at)), e.profile, e.detail).filter { it.isNotBlank() }.joinToString(" · "),
                            color = cs.textMuted, fontSize = 12.5.sp,
                        )
                    }
                }
            }
        }
        OptionNote(stringResource(R.string.assistant_journal_note))
    }
}

@Composable
private fun journalTitle(e: JournalEntry): String = when {
    e.kind == JournalEntry.Kind.PERM -> {
        val perm = when (e.title.substringAfter(':')) {
            AssistantPerm.SHARE.name -> stringResource(R.string.assistant_perm_share)
            AssistantPerm.CONNECTION.name -> stringResource(R.string.assistant_perm_connection)
            AssistantPerm.THEMES.name -> stringResource(R.string.assistant_perm_themes)
            else -> stringResource(R.string.assistant_perm_web)
        }
        stringResource(if (e.title.startsWith("on:")) R.string.assistant_j_perm_on else R.string.assistant_j_perm_off, perm)
    }
    e.kind == JournalEntry.Kind.ERR -> stringResource(R.string.assistant_j_error, errorTexts()[runCatching { AssistantError.Kind.valueOf(e.title) }.getOrNull()] ?: e.title)
    e.title == "reply" -> stringResource(R.string.assistant_j_reply)
    e.title == "stopped" -> stringResource(R.string.assistant_j_stopped)
    e.title == "superseded" -> stringResource(R.string.assistant_j_superseded)
    e.title == "transcribe" -> stringResource(R.string.assistant_j_transcribe)
    e.title == "connection" -> stringResource(R.string.assistant_j_connection)
    e.title == "image" -> stringResource(R.string.assistant_j_image)
    e.title == "speak" -> stringResource(R.string.assistant_j_speak)
    e.title == "theme" -> stringResource(R.string.assistant_j_theme)
    e.title == "wallpaper" -> stringResource(R.string.assistant_j_wallpaper)
    e.title == "search" -> stringResource(R.string.assistant_j_search)
    e.title == "read" -> stringResource(R.string.assistant_j_read)
    e.title == "relays_check" -> stringResource(R.string.assistant_j_relays_check)
    e.title == "remember" -> stringResource(R.string.assistant_j_remember)
    e.title == "no_tools" -> stringResource(R.string.assistant_j_no_tools)
    e.title == "forget" -> stringResource(R.string.assistant_j_forget)
    e.title == "memory_cleared" -> stringResource(R.string.assistant_j_memory_cleared)
    e.title == "relays_plan" -> stringResource(R.string.assistant_j_relays_plan)
    e.title == "relays_applied" -> stringResource(R.string.assistant_j_relays_applied)
    else -> e.title
}
