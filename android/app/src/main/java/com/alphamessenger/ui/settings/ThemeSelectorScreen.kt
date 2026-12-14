package com.alphamessenger.ui.settings

import com.alphamessenger.ui.theme.themeBackground
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.CustomTheme
import com.alphamessenger.ui.components.isDarkSurface
import com.alphamessenger.ui.components.seasonalDecor
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.alphamessenger.ui.theme.customWallpaperBackground
import androidx.compose.runtime.setValue
import androidx.compose.foundation.combinedClickable
import com.alphamessenger.calls.ui.callBackdrop
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.alphamessenger.ui.theme.readableOn
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.AlphaTheme
import com.alphamessenger.ui.theme.AlphaThemeVariant
import com.alphamessenger.ui.theme.ChatWallpaper
import com.alphamessenger.ui.theme.FontSize
import com.alphamessenger.ui.theme.ThemeViewModel
import com.alphamessenger.ui.theme.WALLPAPER_PRESETS
import com.alphamessenger.ui.theme.WALLPAPER_SOLID_PRESETS
import com.alphamessenger.ui.theme.azureColorScheme
import com.alphamessenger.ui.theme.carbonColorScheme
import com.alphamessenger.ui.theme.amoledColorScheme
import com.alphamessenger.ui.theme.cosmosColorScheme
import com.alphamessenger.ui.theme.daylightColorScheme
import com.alphamessenger.ui.theme.emeraldColorScheme
import com.alphamessenger.ui.theme.greyColorScheme
import com.alphamessenger.ui.theme.lilacColorScheme
import com.alphamessenger.ui.theme.midnightColorScheme
import com.alphamessenger.ui.theme.sandColorScheme
import com.alphamessenger.ui.theme.skyColorScheme
import com.alphamessenger.ui.theme.violetColorScheme
import java.io.File
import com.alphamessenger.R
import androidx.compose.ui.res.stringResource

/**
 * Appearance: a live chat preview that stays in view, and the settings under it
 * in pages (theme, chat, background, panels, effects), so every change shows at once.
 * Every choice persists via [ThemeViewModel] and applies live.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ThemeSelectorScreen(
    onBack: () -> Unit,
    themeViewModel: ThemeViewModel = hiltViewModel(),
) {
    val colors = AlphaTheme.colorScheme
    val ctx = LocalContext.current
    // Held above the editors that replace this screen for a while, so each page reopens where it was left.
    val pageScroll = remember { AppearancePage.entries.associateWith { androidx.compose.foundation.ScrollState(0) } }
    // Above the previews and editors too: closing one comes back to the page it was opened from.
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AppearancePage.MAIN) }
    androidx.activity.compose.BackHandler(enabled = page != AppearancePage.MAIN) { page = AppearancePage.MAIN }

    val currentVariant by themeViewModel.themeVariant.collectAsState()
    val msgScale by themeViewModel.messageFontScale.collectAsState()
    val bubbleRadius by themeViewModel.bubbleRadius.collectAsState()
    val wallpaper by themeViewModel.chatWallpaper.collectAsState()

    val activeCustom by themeViewModel.activeCustom.collectAsState()
    val customThemes by themeViewModel.customThemes.collectAsState()
    // Resolve color scheme for the preview (animated)
    val previewScheme = remember(currentVariant, activeCustom) { activeCustom?.scheme() ?: schemeFor(currentVariant) }

    // A photo is tuned (dim, blur) before it goes on: (photo, picked just now).
    var photoEdit by remember { mutableStateOf<Pair<ChatWallpaper.Gallery, Boolean>?>(null) }
    val pickScope = rememberCoroutineScope()
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) pickScope.launch {
            val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { copyWallpaperToInternal(ctx, uri) }
            if (path != null) photoEdit = ChatWallpaper.Gallery(id = "gallery:$path", uri = "file://$path") to true
        }
    }
    photoEdit?.let { (photo, fresh) ->
        WallpaperPhotoEditor(
            photo = photo, scheme = previewScheme,
            onCancel = {
                if (fresh) File(photo.uri.removePrefix("file://")).delete()
                photoEdit = null
            },
            onApply = { tuned -> themeViewModel.setChatWallpaper(tuned); photoEdit = null },
        )
        return
    }

    // "Your background" (colour or gradient) opens over Appearance.
    var making by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<Boolean?>(null) }
    making?.let { gradient ->
        androidx.activity.compose.BackHandler { making = null }
        CustomWallpaperScreen(
            startWithGradient = gradient,
            onBack = { making = null },
            onSave = { w -> themeViewModel.saveCustomWallpaper(w); making = null },
        )
        return
    }
    // A pattern (one of Alpha's, or a kept one to adjust) opens over Appearance too.
    var patternEdit by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Pair<com.alphamessenger.ui.theme.PatternSpec?, Int>?>(null) }
    patternEdit?.let { (start, recipe) ->
        androidx.activity.compose.BackHandler { patternEdit = null }
        PatternEditorScreen(start, recipe, onBack = { patternEdit = null }, onSave = { s ->
            com.alphamessenger.ui.theme.PatternStore.save(ctx, s)
            themeViewModel.setChatWallpaper(ChatWallpaper.Pattern(s.id(), s))
            patternEdit = null
        })
        return
    }
    com.alphamessenger.ui.theme.PatternStore.load(ctx)
    val mine by themeViewModel.customWallpapers.collectAsState()

    // "Own theme" editor: (theme, is it new).
    var editingTheme by remember { androidx.compose.runtime.mutableStateOf<Pair<CustomTheme, Boolean>?>(null) }
    var deletingTheme by remember { androidx.compose.runtime.mutableStateOf<CustomTheme?>(null) }
    editingTheme?.let { (start, isNew) ->
        CustomThemeEditor(
            start = start, isNew = isNew, wallpaper = wallpaper, msgFontFactor = msgScale, currentStyle = { dark -> themeViewModel.currentStyle(dark) },
            onBack = { editingTheme = null },
            onSave = { t -> hapticTick(ctx); themeViewModel.saveCustomTheme(t); editingTheme = null },
            onDelete = if (isNew) null else ({ themeViewModel.deleteCustomTheme(start.id); editingTheme = null }),
        )
        return
    }

    // Every theme in the order the page lists them, to try on before applying.
    val presetLabels = CustomTheme.PRESETS.map { presetName(it) }
    // Each theme is tried on with the background it brings, as Apply would put it on.
    val themeBackgrounds by themeViewModel.themeBackgrounds.collectAsState()
    val options = remember(customThemes, presetLabels, themeBackgrounds) {
        fun bg(key: String) = themeBackgrounds[key] ?: ChatWallpaper.Default
        (DARK_THEMES + LIGHT_THEMES).map { ThemeOption("v:" + it.variant.name, it.name, schemeFor(it.variant), editable = false, background = bg("v:" + it.variant.name)) } +
            CustomTheme.PRESETS.mapIndexed { i, p -> ThemeOption("p:" + p.id, presetLabels[i], p.scheme(), editable = true, background = bg("c:" + p.id)) } +
            customThemes.map { ThemeOption("c:" + it.id, it.name, it.scheme(), editable = true, background = bg("c:" + it.id)) }
    }
    var previewAt by remember { mutableStateOf<Int?>(null) }
    fun presetOf(key: String) = CustomTheme.PRESETS.indexOfFirst { "p:" + it.id == key }
    previewAt?.let { start ->
        ThemePreviewPager(
            options = options, start = start, wallpaper = wallpaper, msgFontFactor = msgScale, bubbleRadius = bubbleRadius,
            onCancel = { previewAt = null },
            onApply = { o ->
                hapticTick(ctx)
                val id = o.key.substringAfter(':')
                // Collection themes are worn by their own id, like the user's.
                if (o.key.startsWith("v:")) themeViewModel.setTheme(AlphaThemeVariant.valueOf(id))
                else themeViewModel.useCustomTheme(id)
                previewAt = null
            },
            onEdit = { o ->
                val id = o.key.substringAfter(':')
                editingTheme = if (o.key.startsWith("p:")) {
                    val i = presetOf(o.key)
                    CustomTheme.PRESETS[i].copy(id = CustomTheme.newId(), name = presetLabels[i]) to true
                } else customThemes.first { it.id == id } to false
                previewAt = null
            },
        )
        return
    }
    fun openPreview(key: String) { hapticTick(ctx); previewAt = options.indexOfFirst { it.key == key }.coerceAtLeast(0) }

    deletingTheme?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingTheme = null },
            containerColor = colors.bgSecondary,
            title = { Text(stringResource(R.string.theme_delete_q, t.name), color = colors.textPrimary) },
            text = { Text(stringResource(R.string.theme_delete_text), color = colors.textSecondary) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { themeViewModel.deleteCustomTheme(t.id); deletingTheme = null }) {
                    Text(stringResource(R.string.theme_editor_delete), color = colors.danger)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deletingTheme = null }) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
            },
        )
    }

    val followsSystem by themeViewModel.followsSystem.collectAsState()
    val darkNow by themeViewModel.isDark.collectAsState()
    // Which of the pair is being chosen: true = the night theme.
    var pairPick by remember { mutableStateOf<Boolean?>(null) }
    // The sliders move these; the preview follows at once, the setting is written on release.
    var scale by remember(msgScale) { mutableStateOf(msgScale) }
    var radius by remember(bubbleRadius) { mutableStateOf(bubbleRadius) }
    Column(Modifier.fillMaxSize().themeBackground(colors)) {
        com.alphamessenger.ui.components.OptionTopBar(
            stringResource(page.title),
            onBack = { if (page == AppearancePage.MAIN) onBack() else page = AppearancePage.MAIN },
        )
        // Pages that change how a chat looks keep the preview in view while their settings change it.
        if (page.preview) Box(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp)) {
            LiveChatPreview(
                scheme = previewScheme,
                wallpaper = wallpaper,
                msgFontFactor = scale,
                bubbleRadius = radius,
                chatHeight = 168.dp,
            )
        }
        androidx.compose.runtime.key(page) {
        Column(
            Modifier.weight(1f).verticalScroll(pageScroll.getValue(page)).navigationBarsPadding()
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        ) {
            when (page) {
                AppearancePage.MAIN -> AppearanceHome(
                    customThemes = customThemes, activeCustom = activeCustom,
                    currentVariant = currentVariant.takeIf { activeCustom == null },
                    presetLabels = presetLabels, wallpaper = wallpaper, followsSystem = followsSystem, dark = darkNow,
                    onSwitchKind = { hapticTick(ctx); themeViewModel.toggleDayNight() },
                    onTheme = { openPreview(it) },
                    onNewTheme = {
                        hapticTick(ctx)
                        editingTheme = CustomTheme.PRESETS.first().copy(id = CustomTheme.newId(), name = presetLabels.first()) to true
                    },
                    onEditCurrent = {
                        hapticTick(ctx)
                        val on = activeCustom
                        val i = CustomTheme.PRESETS.indexOfFirst { it.id == on?.id }
                        editingTheme = when {
                            on != null && customThemes.any { it.id == on.id } -> on to false
                            i >= 0 -> CustomTheme.PRESETS[i].copy(id = CustomTheme.newId(), name = presetLabels[i]) to true
                            else -> CustomTheme.PRESETS.first().copy(id = CustomTheme.newId(), name = presetLabels.first()) to true
                        }
                    },
                    onPage = { hapticTick(ctx); page = it },
                )
                AppearancePage.DAY_NIGHT -> {
                    // --- Follow the device's dark/light mode ---
                    Spacer(Modifier.height(4.dp))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.theme_follow_system),
                            subtitle = stringResource(R.string.theme_follow_system_hint),
                            checked = followsSystem,
                            onCheckedChange = { on ->
                                hapticTick(ctx)
                                if (on) themeViewModel.followSystem() else themeViewModel.stopFollowingSystem()
                            },
                        )
                    }

                    // --- The day / night pair the avatar menu switches between ---
                    val (dayName, nightName) = themeViewModel.dayNight.collectAsState().value
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.theme_pair_section))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionRow(
                            title = stringResource(R.string.menu_light_theme), icon = AlphaIcons.Outlined.Sun,
                            value = dayName, onClick = { hapticTick(ctx); pairPick = false },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionRow(
                            title = stringResource(R.string.menu_dark_theme), icon = AlphaIcons.Outlined.Moon,
                            value = nightName, onClick = { hapticTick(ctx); pairPick = true },
                        )
                    }
                    com.alphamessenger.ui.components.OptionNote(stringResource(R.string.theme_pair_hint))
                    pairPick?.let { night ->
                        val (dayKey, nightKey) = themeViewModel.pairKeys.collectAsState().value
                        PairThemeDialog(
                            night = night,
                            chosen = (if (night) nightKey else dayKey).ifEmpty {
                                "v:" + (if (night) com.alphamessenger.ui.theme.SYSTEM_DARK_THEME else com.alphamessenger.ui.theme.SYSTEM_LIGHT_THEME).name
                            },
                            customThemes = customThemes, presetLabels = presetLabels,
                            onPick = { key -> hapticTick(ctx); themeViewModel.setPairTheme(night, key); pairPick = null },
                            onDismiss = { pairPick = null },
                        )
                    }
                }
                AppearancePage.ALL_THEMES -> {
                    // --- 2. Theme cards — Dark ---
                    SectionLabel(stringResource(R.string.theme_dark), colors)
                    ThemeCardRow(
                        themes = DARK_THEMES,
                        currentVariant = currentVariant.takeIf { activeCustom == null },
                        onSelect = { variant -> openPreview("v:" + variant.name) },
                    )

                    // --- 2b. Theme cards — Light ---
                    SectionLabel(stringResource(R.string.theme_light), colors)
                    ThemeCardRow(
                        themes = LIGHT_THEMES,
                        currentVariant = currentVariant.takeIf { activeCustom == null },
                        onSelect = { variant -> openPreview("v:" + variant.name) },
                    )

                    // --- 2c. The collection: ready themes, tried on like the rest ---
                    SectionLabel(stringResource(R.string.theme_editor_presets), colors)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CustomTheme.PRESETS.forEachIndexed { i, p ->
                            val scheme = remember(p) { p.scheme() }
                            ThemeMiniCard(
                                name = presetLabels[i], scheme = scheme, selected = activeCustom?.id == p.id, currentColors = colors,
                                onClick = { openPreview("p:" + p.id) },
                            )
                        }
                    }

                    // --- 2b'. Own themes: "+ Own" and the ones made (tap again to edit) ---
                    SectionLabel(stringResource(R.string.theme_custom_section), colors)
                    val firstPreset = CustomTheme.PRESETS.first()
                    val firstName = presetName(firstPreset)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.width(82.dp).height(118.dp).clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                    .background(colors.accent.copy(alpha = 0.08f))
                                    .clickable {
                                        hapticTick(ctx)
                                        editingTheme = firstPreset.copy(id = CustomTheme.newId(), name = firstName) to true
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Icon(AlphaIcons.Outlined.Add, null, tint = colors.accent, modifier = Modifier.size(28.dp)) }
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.theme_custom_new), color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        customThemes.forEach { t ->
                            val selected = activeCustom?.id == t.id
                            val scheme = remember(t) { t.scheme() }
                            ThemeMiniCard(
                                name = t.name, scheme = scheme, selected = selected, currentColors = colors,
                                onClick = { openPreview("c:" + t.id) },
                                onLongClick = { hapticTick(ctx); deletingTheme = t },
                            )
                        }
                    }
                    if (customThemes.isNotEmpty()) Text(
                        stringResource(R.string.theme_custom_hint), color = colors.textMuted, fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                }
                AppearancePage.MESSAGES -> {
                    // --- Message text size and bubble corners: the preview above shows them ---
                    SectionLabel(stringResource(R.string.theme_msg_text_size), colors)
                    SectionCard(colors) {
                        ScaleSlider(
                            small = "A", large = "A", value = scale,
                            range = com.alphamessenger.ui.theme.MSG_FONT_MIN..com.alphamessenger.ui.theme.MSG_FONT_MAX,
                            colors = colors, onChange = { scale = it }, onDone = { themeViewModel.setMessageFontScale(scale) },
                        )
                        SubLabel(stringResource(R.string.theme_bubble_corners), colors)
                        ScaleSlider(
                            small = "▢", large = "◯", value = radius,
                            range = com.alphamessenger.ui.theme.BUBBLE_RADIUS_MIN..com.alphamessenger.ui.theme.BUBBLE_RADIUS_MAX,
                            colors = colors, onChange = { radius = it }, onDone = { themeViewModel.setBubbleRadius(radius) },
                        )
                    }
                    // --- Where a run of messages carries its tail (and a group its avatar) ---
                    val tailBottom by themeViewModel.bubbleTailBottom.collectAsState()
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.theme_bubble_tail))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.theme_tail_top),
                            selected = !tailBottom,
                            onClick = { hapticTick(ctx); themeViewModel.setBubbleTailBottom(false) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.theme_tail_bottom),
                            selected = tailBottom,
                            onClick = { hapticTick(ctx); themeViewModel.setBubbleTailBottom(true) },
                        )
                    }
                    // --- Message menu: beside the message (frosted) or the bottom panel ---
                    com.alphamessenger.ui.chat.MessageMenuPrefs.load(ctx)
                    val menuPrefs = com.alphamessenger.ui.chat.MessageMenuPrefs
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.msg_menu_section))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.msg_menu_popup),
                            selected = menuPrefs.popup,
                            onClick = { hapticTick(ctx); menuPrefs.set(ctx, true) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.msg_menu_sheet),
                            selected = !menuPrefs.popup,
                            onClick = { hapticTick(ctx); menuPrefs.set(ctx, false) },
                        )
                    }
                }
                AppearancePage.LOOKS -> {
                    // --- Chats and channels: admins' looks, my own chat themes ---
                    com.alphamessenger.ui.chat.look.ChatLooks.load(ctx)
                    val looks = com.alphamessenger.ui.chat.look.ChatLooks
                    val mineCount = remember(looks.tick) { looks.mineCount(ctx) }
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.look_settings_section))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.look_settings_admin),
                            subtitle = stringResource(R.string.look_settings_admin_hint),
                            checked = looks.showAdmin,
                            onCheckedChange = { hapticTick(ctx); looks.setShowAdmin(ctx, it) },
                        )
                        if (mineCount > 0) {
                            com.alphamessenger.ui.components.OptionDivider()
                            com.alphamessenger.ui.components.OptionRow(
                                title = stringResource(R.string.look_settings_mine, mineCount),
                                subtitle = stringResource(R.string.look_settings_mine_reset),
                                onClick = { hapticTick(ctx); looks.clearMine(ctx) },
                            )
                        }
                    }
                }
                AppearancePage.BACKGROUND -> {
                    // --- Chat background: a few ready ones, yours, a photo; kept by the theme in use ---
                    com.alphamessenger.ui.components.OptionNote(stringResource(R.string.appearance_bg_note))
                    SectionCard(colors) {
                        SubLabel(stringResource(R.string.wp_ready), colors)
                        // Default, the flat colours, then every gradient: one scrolling row.
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            WallpaperTile(
                                selected = wallpaper is ChatWallpaper.Default,
                                colors = colors,
                                modifier = Modifier.width(64.dp),
                                onClick = { themeViewModel.setChatWallpaper(ChatWallpaper.Default) },
                                fill = { Box(Modifier.fillMaxSize().background(colors.bgChat)) },
                                label = stringResource(R.string.theme_default),
                            )
                            WALLPAPER_SOLID_PRESETS.forEach { s ->
                                SwatchTile(
                                    selected = wallpaper.id == s.id,
                                    brush = androidx.compose.ui.graphics.SolidColor(s.color),
                                    colors = colors,
                                    modifier = Modifier.size(64.dp),
                                    onClick = { themeViewModel.setChatWallpaper(s) },
                                )
                            }
                            WALLPAPER_PRESETS.forEach { g ->
                                SwatchTile(
                                    selected = wallpaper.id == g.id,
                                    brush = Brush.linearGradient(listOf(g.start, g.end)),
                                    colors = colors,
                                    modifier = Modifier.size(64.dp),
                                    onClick = { themeViewModel.setChatWallpaper(g) },
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // Patterns: Alpha's open the editor; kept ones go on with a tap (tap again to adjust, hold to remove).
                        SubLabel(stringResource(R.string.wp_patterns), colors)
                        val onPattern = (wallpaper as? ChatWallpaper.Pattern)?.id
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            com.alphamessenger.ui.theme.PatternStore.mine.forEach { s ->
                                val id = s.id()
                                val on = onPattern == id
                                Box(
                                    Modifier.size(64.dp, 54.dp).clip(RoundedCornerShape(12.dp))
                                        .border(if (on) 2.dp else 1.dp, if (on) colors.accent else colors.alphaBorder, RoundedCornerShape(12.dp))
                                        .combinedClickable(
                                            onClick = { if (on) patternEdit = s to 0 else themeViewModel.setChatWallpaper(ChatWallpaper.Pattern(id, s)) },
                                            onLongClick = { com.alphamessenger.ui.theme.PatternStore.delete(ctx, s) },
                                        ),
                                ) {
                                    com.alphamessenger.ui.theme.PatternWallpaper(s.copy(scale = s.scale * 0.5f), Modifier.fillMaxSize())
                                    if (on) SelectedBadge(colors)
                                }
                            }
                            com.alphamessenger.ui.theme.PATTERN_RECIPES.forEachIndexed { i, r ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).clickable { patternEdit = null to i }) {
                                    Box(Modifier.size(64.dp, 54.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, colors.alphaBorder, RoundedCornerShape(12.dp))) {
                                        com.alphamessenger.ui.theme.PatternWallpaper(r.thumb, Modifier.fillMaxSize())
                                    }
                                    Text(stringResource(r.title), color = colors.textSecondary, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SubLabel(stringResource(if (mine.isEmpty()) R.string.wp_custom_title else R.string.wp_mine), colors)
                        // Mine (hold to remove), then "colour" and "gradient" to make one.
                        val tiles: List<ChatWallpaper.Custom?> = mine + listOf(null, null)
                        tiles.chunked(4).forEachIndexed { rowIndex, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                row.forEachIndexed { i, w ->
                                    val index = rowIndex * 4 + i
                                    if (w != null) {
                                        val on = (wallpaper as? ChatWallpaper.Custom)?.id == w.id
                                        Box(
                                            Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp))
                                                .customWallpaperBackground(w.colors, w.degrees)
                                                .border(if (on) 2.dp else 1.dp, if (on) colors.accent else colors.alphaBorder, RoundedCornerShape(12.dp))
                                                .combinedClickable(
                                                    onClick = { themeViewModel.setChatWallpaper(w) },
                                                    onLongClick = { themeViewModel.deleteCustomWallpaper(w) },
                                                ),
                                        ) { if (on) SelectedBadge(colors) }
                                    } else {
                                        val gradient = index == mine.size + 1
                                        Column(
                                            Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp))
                                                .border(1.dp, colors.textMuted.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                                .clickable { making = gradient },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Box(
                                                Modifier.size(20.dp).clip(if (gradient) RoundedCornerShape(6.dp) else androidx.compose.foundation.shape.CircleShape)
                                                    .background(
                                                        if (gradient) Brush.linearGradient(listOf(Color(0xFFEC4899), Color(0xFF6366F1)))
                                                        else Brush.sweepGradient(listOf(Color(0xFFFF4D4D), Color(0xFFFFD84D), Color(0xFF4DFF88), Color(0xFF4DD2FF), Color(0xFF8A4DFF), Color(0xFFFF4DD8), Color(0xFFFF4D4D))),
                                                    ),
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(stringResource(if (gradient) R.string.wp_gradient else R.string.wp_color), color = colors.textSecondary, fontSize = 10.sp)
                                        }
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp))
                                .border(
                                    if (wallpaper is ChatWallpaper.Gallery) 2.dp else 1.dp,
                                    if (wallpaper is ChatWallpaper.Gallery) colors.accent else colors.alphaBorder,
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable { galleryPicker.launch("image/*") },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AlphaIcons.Outlined.Image, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.theme_from_gallery), color = colors.textPrimary, fontSize = 14.sp)
                        }
                        (wallpaper as? ChatWallpaper.Gallery)?.let { photo ->
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, colors.alphaBorder, RoundedCornerShape(14.dp))
                                    .clickable { photoEdit = photo to false },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(AlphaIcons.Outlined.Brightness4, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.wp_photo_tune), color = colors.textPrimary, fontSize = 14.sp)
                            }
                        }
                    }

                }
                AppearancePage.CALL -> {
                    // --- Call background: three styles, drawn as the call screen draws them ---
                    Spacer(Modifier.height(4.dp))
                    com.alphamessenger.calls.ui.CallLookPrefs.load(ctx)
                    SectionCard(colors) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            com.alphamessenger.calls.ui.CallBackdrop.entries.forEach { style ->
                                val on = com.alphamessenger.calls.ui.CallLookPrefs.backdrop == style
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp))
                                            .callBackdrop(previewScheme, currentVariant.isLight, style)
                                            .border(
                                                if (on) 2.dp else 1.dp,
                                                if (on) colors.accent else colors.alphaBorder,
                                                RoundedCornerShape(16.dp),
                                            )
                                            .clickable { hapticTick(ctx); com.alphamessenger.calls.ui.CallLookPrefs.set(ctx, style) },
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Box(
                                            Modifier.padding(top = 34.dp).size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                                .background(Brush.linearGradient(listOf(previewScheme.accent, previewScheme.msgOutEnd))),
                                        )
                                        if (on) SelectedBadge(colors)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(style.label), color = if (on) colors.textPrimary else colors.textMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                AppearancePage.INTERFACE -> {
                    // --- Tab bar: where it sits, whether it hides on scroll, labels ---
                    com.alphamessenger.ui.chatlist.TabDockPrefs.load(ctx)
                    val dock = com.alphamessenger.ui.chatlist.TabDockPrefs
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.tabbar_section))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.tabbar_bottom),
                            selected = !dock.top,
                            onClick = { hapticTick(ctx); dock.setTop(ctx, false) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionChoiceRow(
                            title = stringResource(R.string.tabbar_top),
                            selected = dock.top,
                            onClick = { hapticTick(ctx); dock.setTop(ctx, true) },
                        )
                    }
                    com.alphamessenger.ui.chatlist.DockTabsSettings()
                    Spacer(Modifier.height(12.dp))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.tabbar_autohide),
                            subtitle = stringResource(R.string.tabbar_autohide_hint),
                            checked = dock.autoHide,
                            onCheckedChange = { dock.setAutoHide(ctx, it) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.tabbar_labels),
                            checked = dock.labels,
                            onCheckedChange = { dock.setLabels(ctx, it) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.list_dividers),
                            subtitle = stringResource(R.string.list_dividers_hint),
                            checked = dock.dividers,
                            onCheckedChange = { dock.setDividers(ctx, it) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.feed.FeedStore.load(ctx)
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.feed_show_row),
                            subtitle = stringResource(R.string.feed_show_row_hint),
                            checked = !com.alphamessenger.ui.feed.FeedStore.hidden,
                            onCheckedChange = { com.alphamessenger.ui.feed.FeedStore.setHidden(ctx, !it) },
                        )
                        com.alphamessenger.ui.components.OptionDivider()
                        var feedNotify by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.alphamessenger.ui.feed.FeedNotifier.enabled(ctx)) }
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.feed_notify),
                            subtitle = stringResource(R.string.feed_notify_hint),
                            checked = feedNotify,
                            onCheckedChange = { feedNotify = it; com.alphamessenger.ui.feed.FeedNotifier.setEnabled(ctx, it) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    com.alphamessenger.ui.components.GlassPrefs.load(ctx)
                    com.alphamessenger.ui.components.OptionGroup {
                        Text(
                            stringResource(R.string.glass_panels), color = colors.textPrimary, fontSize = 15.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                        )
                        Text(
                            stringResource(R.string.glass_panels_hint), color = colors.textSecondary, fontSize = 13.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp),
                        )
                        val glass = com.alphamessenger.ui.components.GlassPrefs
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("frost" to R.string.glass_mode_frost, "dim" to R.string.glass_mode_dim, "solid" to R.string.glass_mode_solid)
                                .forEach { (m, label) ->
                                    val on = glass.mode == m
                                    Box(
                                        Modifier.weight(1f).height(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (on) colors.accent else colors.bgTertiary)
                                            .clickable { hapticTick(ctx); glass.setMode(ctx, m) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(stringResource(label), color = if (on) Color.White else colors.textPrimary, fontSize = 13.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    ChatPanelsSettings(colors)
                }
                AppearancePage.EFFECTS -> {
                    // --- Seasonal decorations: on by themselves in the first days of a season ---
                    com.alphamessenger.ui.components.SeasonPrefs.load(ctx)
                    val seasons = com.alphamessenger.ui.components.SeasonPrefs
                    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.season_section))
                    com.alphamessenger.ui.components.OptionGroup {
                        com.alphamessenger.ui.components.StarSky.load(ctx)
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.starry_toggle),
                            subtitle = stringResource(R.string.starry_toggle_hint),
                            checked = com.alphamessenger.ui.components.StarSky.enabled,
                            onCheckedChange = { hapticTick(ctx); com.alphamessenger.ui.components.StarSky.set(ctx, it) },
                        )
                        if (com.alphamessenger.ui.components.StarSky.enabled) {
                            DecorAreaChoice(com.alphamessenger.ui.components.StarSky.fullScreen) {
                                hapticTick(ctx); com.alphamessenger.ui.components.StarSky.setFullScreen(ctx, it)
                            }
                        }
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.MatrixRain.load(ctx)
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.matrix_toggle),
                            subtitle = stringResource(R.string.matrix_toggle_hint),
                            checked = com.alphamessenger.ui.components.MatrixRain.enabled,
                            onCheckedChange = { hapticTick(ctx); com.alphamessenger.ui.components.MatrixRain.set(ctx, it) },
                        )
                        if (com.alphamessenger.ui.components.MatrixRain.enabled) {
                            DecorAreaChoice(com.alphamessenger.ui.components.MatrixRain.fullScreen) {
                                hapticTick(ctx); com.alphamessenger.ui.components.MatrixRain.setFullScreen(ctx, it)
                            }
                        }
                        com.alphamessenger.ui.components.OptionDivider()
                        com.alphamessenger.ui.components.OptionSwitchRow(
                            title = stringResource(R.string.season_toggle),
                            subtitle = stringResource(R.string.season_toggle_hint),
                            checked = seasons.enabled,
                            onCheckedChange = { hapticTick(ctx); seasons.set(ctx, it) },
                        )
                        if (seasons.enabled) {
                            DecorAreaChoice(seasons.fullScreen) { hapticTick(ctx); seasons.setFullScreen(ctx, it) }
                        }
                        com.alphamessenger.ui.components.OptionDivider()
                        // Look at any season now (until the app restarts), whatever the date.
                        Text(
                            stringResource(R.string.season_preview), color = colors.textSecondary, fontSize = 13.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        )
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                com.alphamessenger.ui.components.Season.WINTER to R.string.season_winter,
                                com.alphamessenger.ui.components.Season.SPRING to R.string.season_spring,
                                com.alphamessenger.ui.components.Season.SUMMER to R.string.season_summer,
                                com.alphamessenger.ui.components.Season.AUTUMN to R.string.season_autumn,
                            ).forEach { (s, label) ->
                                val on = seasons.preview == s
                                Box(
                                    Modifier.weight(1f).height(40.dp)
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                        .background(if (on) colors.accent else colors.bgTertiary)
                                        .clickable { hapticTick(ctx); seasons.preview = if (on) null else s },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(stringResource(label), color = if (on) Color.White else colors.textPrimary, fontSize = 13.sp,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        if (seasons.preview != null) Box(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp).height(84.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                                .background(colors.bgPrimary)
                                .seasonalDecor(isDarkSurface(colors.bgPrimary), always = true),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                "Alpha",
                                modifier = Modifier.padding(start = 18.dp),
                                style = androidx.compose.ui.text.TextStyle(
                                    brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFC026D3), Color(0xFFEC4899))),
                                    fontFamily = com.alphamessenger.ui.theme.BricolageGrotesque,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                                    fontSize = 26.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

/** Appearance: the home list and the pages it opens; [preview] pages keep the chat preview in view. */
private enum class AppearancePage(@androidx.annotation.StringRes val title: Int, val preview: Boolean) {
    MAIN(R.string.settings_section_appearance, true),
    ALL_THEMES(R.string.appearance_all_themes, true),
    DAY_NIGHT(R.string.appearance_day_night, true),
    BACKGROUND(R.string.theme_chat_bg, true),
    MESSAGES(R.string.appearance_messages, true),
    INTERFACE(R.string.appearance_interface, false),
    EFFECTS(R.string.theme_tab_effects, false),
    CALL(R.string.call_bg_section, false),
    LOOKS(R.string.look_settings_section, false),
}

/** Picks the day or the night theme of the pair: the themes of that kind, built-in, the collection's and own. */
@Composable
private fun PairThemeDialog(
    night: Boolean,
    chosen: String,
    customThemes: List<CustomTheme>,
    presetLabels: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AlphaTheme.colorScheme
    val items = (if (night) DARK_THEMES else LIGHT_THEMES).map { "v:" + it.variant.name to it.name } +
        CustomTheme.PRESETS.mapIndexedNotNull { i, p -> if (p.isLight != night) "c:" + p.id to presetLabels[i] else null } +
        customThemes.filter { it.isLight != night }.map { "c:" + it.id to it.name }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(if (night) R.string.menu_dark_theme else R.string.menu_light_theme), color = colors.textPrimary) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                items.forEach { (key, name) ->
                    com.alphamessenger.ui.components.OptionChoiceRow(name, selected = key == chosen, onClick = { onPick(key) })
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
        },
    )
}

/**
 * The Appearance home: the themes in one row with "Own" first, the current theme's editor,
 * then one row per page with what is set there now.
 */
@Composable
private fun AppearanceHome(
    customThemes: List<CustomTheme>,
    activeCustom: CustomTheme?,
    currentVariant: AlphaThemeVariant?,
    presetLabels: List<String>,
    wallpaper: ChatWallpaper,
    followsSystem: Boolean,
    /** The theme in use is a dark one: the row shows that kind only, as the switch below changes it. */
    dark: Boolean,
    onSwitchKind: () -> Unit,
    onTheme: (String) -> Unit,
    onNewTheme: () -> Unit,
    onEditCurrent: () -> Unit,
    onPage: (AppearancePage) -> Unit,
) {
    val colors = AlphaTheme.colorScheme
    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.theme_tab_theme))
    com.alphamessenger.ui.components.OptionGroup {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.width(82.dp).height(118.dp).clip(RoundedCornerShape(14.dp))
                        .border(1.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .background(colors.accent.copy(alpha = 0.08f))
                        .clickable(onClick = onNewTheme),
                    contentAlignment = Alignment.Center,
                ) { Icon(AlphaIcons.Outlined.Add, null, tint = colors.accent, modifier = Modifier.size(28.dp)) }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.theme_custom_new), color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            customThemes.filter { it.isLight != dark }.forEach { t ->
                val scheme = remember(t) { t.scheme() }
                ThemeMiniCard(name = t.name, scheme = scheme, selected = activeCustom?.id == t.id, currentColors = colors, onClick = { onTheme("c:" + t.id) })
            }
            (if (dark) DARK_THEMES else LIGHT_THEMES).forEach { th ->
                val scheme = remember(th.variant) { schemeFor(th.variant) }
                ThemeMiniCard(name = th.name, scheme = scheme, selected = th.variant == currentVariant, currentColors = colors, onClick = { onTheme("v:" + th.variant.name) })
            }
            CustomTheme.PRESETS.forEachIndexed { i, p ->
                if (p.isLight == dark) return@forEachIndexed
                val scheme = remember(p) { p.scheme() }
                ThemeMiniCard(name = presetLabels[i], scheme = scheme, selected = activeCustom?.id == p.id, currentColors = colors, onClick = { onTheme("p:" + p.id) })
            }
        }
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(if (dark) R.string.appearance_to_day else R.string.appearance_to_night),
            icon = if (dark) AlphaIcons.Outlined.Sun else AlphaIcons.Outlined.Moon,
            chevron = false, onClick = onSwitchKind,
        )
        com.alphamessenger.ui.components.OptionDivider()
        val editable = activeCustom != null
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(if (editable) R.string.appearance_edit_current else R.string.appearance_create),
            subtitle = stringResource(R.string.appearance_edit_hint),
            icon = AlphaIcons.Outlined.Edit,
            onClick = onEditCurrent,
        )
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(title = stringResource(R.string.appearance_all_themes), onClick = { onPage(AppearancePage.ALL_THEMES) })
    }

    Spacer(Modifier.height(12.dp))
    com.alphamessenger.ui.components.OptionGroup {
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.theme_chat_bg),
            value = stringResource(when (wallpaper) {
                is ChatWallpaper.Default -> R.string.theme_bg_keep
                is ChatWallpaper.Gallery -> R.string.appearance_bg_photo
                is ChatWallpaper.Pattern -> R.string.appearance_bg_pattern
                else -> R.string.appearance_bg_color
            }),
            onClick = { onPage(AppearancePage.BACKGROUND) },
        )
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.appearance_day_night),
            value = stringResource(if (followsSystem) R.string.theme_follow_system else R.string.appearance_manual),
            onClick = { onPage(AppearancePage.DAY_NIGHT) },
        )
    }

    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.appearance_look_section))
    com.alphamessenger.ui.components.OptionGroup {
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.appearance_messages), subtitle = stringResource(R.string.appearance_messages_hint),
            onClick = { onPage(AppearancePage.MESSAGES) },
        )
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.appearance_interface), subtitle = stringResource(R.string.appearance_interface_hint),
            onClick = { onPage(AppearancePage.INTERFACE) },
        )
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.theme_tab_effects), subtitle = stringResource(R.string.appearance_effects_hint),
            onClick = { onPage(AppearancePage.EFFECTS) },
        )
    }

    com.alphamessenger.ui.components.OptionSection(stringResource(R.string.appearance_more))
    com.alphamessenger.ui.components.OptionGroup {
        com.alphamessenger.ui.components.OptionRow(title = stringResource(R.string.call_bg_section), onClick = { onPage(AppearancePage.CALL) })
        com.alphamessenger.ui.components.OptionDivider()
        com.alphamessenger.ui.components.OptionRow(
            title = stringResource(R.string.look_settings_section), subtitle = stringResource(R.string.appearance_looks_hint),
            onClick = { onPage(AppearancePage.LOOKS) },
        )
    }
}


// --- LIVE CHAT PREVIEW — classic mock chat at the top ---

/**
 * A beautiful miniature chat interface rendered with the colours of the
 * currently selected theme. Shows a fake conversation so the user can
 * instantly see how colours, bubbles, and wallpaper look together.
 */
@Composable
internal fun LiveChatPreview(
    scheme: AlphaColorScheme,
    wallpaper: ChatWallpaper,
    msgFontFactor: Float,
    /** The bubbles' corner radius; null keeps the preview's own shape. */
    bubbleRadius: Float? = null,
    /** Height of the message area; null fills what the parent leaves after the bars. */
    chatHeight: Dp? = 220.dp,
) {
    // Animate all colours for smooth transitions
    val animBgPrimary by animateColorAsState(scheme.bgPrimary, tween(400), label = "bgP")
    val animBgSecondary by animateColorAsState(scheme.bgSecondary, tween(400), label = "bgS")
    val animBgChat by animateColorAsState(scheme.bgChat, tween(400), label = "bgC")
    val animTextPrimary by animateColorAsState(scheme.textPrimary, tween(400), label = "txP")
    val animTextSecondary by animateColorAsState(scheme.textSecondary, tween(400), label = "txS")
    val animTextMuted by animateColorAsState(scheme.textMuted, tween(400), label = "txM")
    val animAccent by animateColorAsState(scheme.accent, tween(400), label = "acc")
    val animMsgOutStart by animateColorAsState(scheme.msgOutStart, tween(400), label = "moS")
    val animMsgOutEnd by animateColorAsState(scheme.msgOutEnd, tween(400), label = "moE")
    val animMsgOutText by animateColorAsState(scheme.msgOutText, tween(400), label = "moT")
    val animMsgIn by animateColorAsState(scheme.msgIn, tween(400), label = "miB")
    val animBgTertiary by animateColorAsState(scheme.bgTertiary, tween(400), label = "bgT")
    val animBorder by animateColorAsState(scheme.alphaBorder, tween(400), label = "brd")

    // Outer frame — imitates a phone screen
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (chatHeight == null) Modifier.fillMaxHeight() else Modifier)
            .shadow(8.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, animBorder, RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (chatHeight == null) Modifier.fillMaxHeight() else Modifier)
                .background(animBgPrimary)
        ) {
            // --- Mock top bar ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(animBgSecondary)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Back arrow mock
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        AlphaIcons.AutoMirrored.Outlined.ArrowBack, null,
                        tint = animTextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                // Avatar
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(animAccent, animMsgOutEnd))
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.theme_sample_avatar),
                        color = animMsgOutText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.theme_sample_name),
                        color = animTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        stringResource(R.string.common_online),
                        color = animAccent,
                        fontSize = 11.sp,
                    )
                }
            }

            // --- Chat area with wallpaper ---
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (chatHeight == null) Modifier.weight(1f) else Modifier.height(chatHeight))
                    .clipToBounds()
            ) {
                // Wallpaper layer
                when (wallpaper) {
                    is ChatWallpaper.Default -> {
                        Box(Modifier.fillMaxSize().background(animBgChat))
                    }
                    is ChatWallpaper.Solid -> {
                        Box(Modifier.fillMaxSize().background(wallpaper.color))
                    }
                    is ChatWallpaper.Gradient -> {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.linearGradient(listOf(wallpaper.start, wallpaper.end))
                            )
                        )
                    }
                    is ChatWallpaper.Custom -> {
                        Box(Modifier.fillMaxSize().customWallpaperBackground(wallpaper.colors, wallpaper.degrees))
                    }
                    is ChatWallpaper.Pattern -> com.alphamessenger.ui.theme.PatternWallpaper(
                        wallpaper.spec, Modifier.fillMaxSize(), dark = scheme.bgPrimary.luminance() < 0.5f)
                    is ChatWallpaper.Gallery -> {
                        Box(Modifier.fillMaxSize().background(animBgChat))
                        com.alphamessenger.ui.theme.ChatWallpaperBackground(wallpaper, Modifier.fillMaxSize())
                    }
                }

                // A short preview is the start of a chat, from the top; the full sample sits at the
                // bottom as a chat does, the oldest giving way when space runs out.
                val short = maxHeight < RICH_PREVIEW_HEIGHT
                Column(
                    modifier = Modifier
                        .align(if (short) Alignment.TopCenter else Alignment.BottomCenter)
                        .fillMaxWidth()
                        .wrapContentHeight(if (short) Alignment.Top else Alignment.Bottom, unbounded = true)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val outFill = Brush.linearGradient(listOf(animMsgOutStart, animMsgOutEnd))
                    val outTime = animMsgOutText.copy(alpha = 0.7f)
                    if (short) {
                        MockBubble(outgoing = false, time = "14:22", fill = SolidColor(animMsgIn), timeColor = animTextMuted, radius = bubbleRadius, inlineTime = true) {
                            MockText(stringResource(R.string.theme_short_1), animTextPrimary, msgFontFactor)
                        }
                        MockBubble(outgoing = true, time = "14:23", fill = outFill, timeColor = outTime, radius = bubbleRadius, inlineTime = true) {
                            MockText(stringResource(R.string.theme_short_2), animMsgOutText, msgFontFactor)
                        }
                        MockBubble(outgoing = false, time = null, fill = SolidColor(animMsgIn), timeColor = animTextMuted, radius = bubbleRadius) {
                            MockVoice(accent = animAccent, muted = animTextMuted, time = "14:24")
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.common_today),
                                color = animTextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(animBgSecondary.copy(alpha = 0.7f))
                                    .padding(horizontal = 12.dp, vertical = 3.dp),
                            )
                        }
                        val first = stringResource(R.string.theme_msg_1)
                        MockBubble(outgoing = false, time = "14:22", fill = SolidColor(animMsgIn), timeColor = animTextMuted, radius = bubbleRadius) {
                            MockText(first, animTextPrimary, msgFontFactor)
                        }
                        MockBubble(outgoing = true, time = "14:23", fill = outFill, timeColor = outTime, radius = bubbleRadius) {
                            MockQuote(stringResource(R.string.theme_sample_name), first, animMsgOutText, animMsgOutText)
                            MockText(stringResource(R.string.theme_msg_2), animMsgOutText, msgFontFactor)
                        }
                        MockBubble(outgoing = false, time = null, fill = SolidColor(animMsgIn), timeColor = animTextMuted, radius = bubbleRadius) {
                            MockVoice(accent = animAccent, muted = animTextMuted, time = "14:24")
                        }
                        MockBubble(outgoing = true, time = "14:25", fill = outFill, timeColor = outTime, radius = bubbleRadius) {
                            MockText(stringResource(R.string.theme_msg_4), animMsgOutText, msgFontFactor)
                        }
                    }
                }
            }

            // --- Mock input bar ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(animBgSecondary)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    AlphaIcons.Outlined.EmojiEmotions, null,
                    tint = animTextMuted,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(animBgTertiary)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        stringResource(R.string.theme_input_hint),
                        color = animTextMuted,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    AlphaIcons.Outlined.AttachFile, null,
                    tint = animTextMuted,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(animAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        AlphaIcons.Outlined.Mic, null,
                        tint = animMsgOutText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MockBubble(
    outgoing: Boolean,
    /** null: the content shows the time itself (a voice message's footer). */
    time: String?,
    fill: Brush,
    timeColor: Color,
    radius: Float?,
    /** The time on the text's line, as short messages show it. */
    inlineTime: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = radius?.let { com.alphamessenger.ui.chat.bubbleShape(outgoing = outgoing, showTail = false, radius = it.dp) }
        ?: if (outgoing) RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
        else RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
        Column(
            modifier = Modifier
                .widthIn(max = 230.dp)
                .clip(shape)
                .background(fill)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            val stamp: @Composable (Modifier) -> Unit = { m ->
                Row(m, verticalAlignment = Alignment.CenterVertically) {
                    Text(time.orEmpty(), color = timeColor, fontSize = 9.sp)
                    if (outgoing) {
                        Spacer(Modifier.width(3.dp))
                        // Read: the double tick.
                        Icon(AlphaIcons.Outlined.DoneAll, null, tint = timeColor, modifier = Modifier.size(12.dp))
                    }
                }
            }
            if (time == null) {
                content()
            } else if (inlineTime) {
                // On the text's baseline, a little lower, as message times sit.
                Row {
                    Column(Modifier.alignByBaseline()) { content() }
                    Spacer(Modifier.width(8.dp))
                    stamp(Modifier.alignByBaseline().offset(y = 2.dp))
                }
            } else {
                content()
                stamp(Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
private fun MockText(text: String, color: Color, fontFactor: Float) {
    Text(text, color = color, fontSize = (13f * fontFactor).sp, lineHeight = (17f * fontFactor).sp)
}

/** Previews at least this tall show the full sample: a quote and a voice message. */
private val RICH_PREVIEW_HEIGHT = 260.dp

/** A quoted message as replies show it: a bar, the author, one line of the text. */
@Composable
private fun MockQuote(author: String, text: String, bar: Color, textColor: Color) {
    Row(
        Modifier
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bar.copy(alpha = 0.12f))
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(bar))
        Column(Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
            Text(author, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(text, color = textColor.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A voice message as the chat draws it, scaled down: play button, waveform (dots where
 * it is quiet) and speed; below, the mic, the position and length, and the time.
 */
@Composable
private fun MockVoice(accent: Color, muted: Color, time: String) {
    val disc = accent.copy(alpha = 0.16f)
    // As wide as the player row; the footer spreads across it.
    Column(Modifier.width(IntrinsicSize.Max)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
                Icon(AlphaIcons.Filled.PlayArrow, null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.width(104.dp).height(18.dp)) {
                val bar = 1.6.dp.toPx()
                val step = (size.width - bar) / (VOICE_WAVE.size - 1)
                VOICE_WAVE.forEachIndexed { i, v ->
                    val x = i * step
                    val c = muted.copy(alpha = 0.7f)
                    if (v < 0.2f) {
                        drawCircle(c, radius = bar * 0.7f, center = Offset(x + bar / 2f, size.height / 2f))
                    } else {
                        val h = size.height * v
                        drawRoundRect(c, Offset(x, (size.height - h) / 2f), Size(bar, h), CornerRadius(bar / 2f))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(22.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
                Text("1\u00D7", color = accent, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(AlphaIcons.Outlined.Mic, null, tint = accent, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(3.dp))
            Box(Modifier.size(4.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(4.dp))
            Text("0:00 / 0:14", color = muted, fontSize = 9.sp)
            Spacer(Modifier.weight(1f))
            Text(time, color = muted, fontSize = 9.sp)
        }
    }
}

private val VOICE_WAVE = floatArrayOf(
    0.3f, 0.6f, 0.8f, 0.55f, 0.9f, 0.7f, 0.5f, 0.85f, 1f, 0.65f, 0.8f, 0.45f, 0.1f, 0.1f, 0.35f, 0.6f,
    0.4f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 0.3f, 0.1f, 0.1f,
)

// --- HORIZONTAL THEME CARDS — mini-preview for each theme ---

@Composable
private fun ThemeCardRow(
    themes: List<ThemeChip>,
    /** null while an own theme is on (no built-in card is selected). */
    currentVariant: AlphaThemeVariant?,
    onSelect: (AlphaThemeVariant) -> Unit,
) {
    val colors = AlphaTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        themes.forEach { theme ->
            val selected = theme.variant == currentVariant
            val scheme = remember(theme.variant) { schemeFor(theme.variant) }
            ThemeMiniCard(
                name = theme.name,
                scheme = scheme,
                selected = selected,
                currentColors = colors,
                onClick = { onSelect(theme.variant) },
            )
        }
    }
}

/**
 * A compact card (80×120dp) that shows a tiny preview of how the theme looks:
 * mini bubbles, accent strip, bg colour. Selected card has an accent border
 * and a check badge.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ThemeMiniCard(
    name: String,
    scheme: AlphaColorScheme,
    selected: Boolean,
    currentColors: AlphaColorScheme,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 0.5.dp,
        animationSpec = tween(200),
        label = "border",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) currentColors.accent else currentColors.alphaBorder,
        animationSpec = tween(200),
        label = "borderC",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(82.dp)
                .height(118.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            // Card content — mini theme preview
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.bgPrimary)
            ) {
                // Mini top bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(scheme.bgSecondary)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(scheme.accent)
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(
                            Modifier
                                .width(24.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(scheme.textPrimary.copy(alpha = 0.5f))
                        )
                    }
                }

                // Mini chat area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(scheme.bgChat)
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        // Mini incoming bubble
                        Box(
                            Modifier
                                .width(38.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(scheme.msgIn)
                        )
                        // Mini outgoing bubble
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(scheme.msgOutStart, scheme.msgOutEnd)
                                    )
                                )
                                .align(Alignment.End),
                        )
                        // Mini incoming 2
                        Box(
                            Modifier
                                .width(32.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(scheme.msgIn)
                        )
                        // Mini outgoing 2
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(scheme.msgOutStart, scheme.msgOutEnd)
                                    )
                                )
                                .align(Alignment.End),
                        )
                    }
                }

                // Mini input bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(scheme.bgSecondary)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(scheme.bgTertiary)
                        )
                        Spacer(Modifier.width(3.dp))
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(scheme.accent)
                        )
                    }
                }
            }

            // Check badge
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(currentColors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        AlphaIcons.Filled.Check, null,
                        tint = currentColors.badgeText,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            name,
            color = if (selected) currentColors.accent else currentColors.textSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(82.dp),
        )
    }
}

// --- Theme catalogue ---

private data class ThemeChip(
    val variant: AlphaThemeVariant,
    val name: String,
    val accent: Color,
    val bg: Color,
)

private val DARK_THEMES = listOf(
    ThemeChip(AlphaThemeVariant.GREY, "Grey", greyColorScheme().accent, greyColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.MIDNIGHT, "Midnight", midnightColorScheme().accent, midnightColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.CARBON, "Carbon", carbonColorScheme().accent, carbonColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.AMOLED, "Black", amoledColorScheme().accent, amoledColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.VIOLET, "Violet", violetColorScheme().accent, violetColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.COSMOS, "Cosmos", cosmosColorScheme().accent, cosmosColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.EMERALD, "Emerald", emeraldColorScheme().accent, emeraldColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.AZURE, "Azure", azureColorScheme().accent, azureColorScheme().bgSecondary),
)

private val LIGHT_THEMES = listOf(
    ThemeChip(AlphaThemeVariant.DAYLIGHT, "Daylight", daylightColorScheme().accent, daylightColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.SAND, "Sand", sandColorScheme().accent, sandColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.SKY, "Sky", skyColorScheme().accent, skyColorScheme().bgSecondary),
    ThemeChip(AlphaThemeVariant.LILAC, "Lilac", lilacColorScheme().accent, lilacColorScheme().bgSecondary),
)

// --- Helper: resolve AlphaColorScheme from variant ---

private fun schemeFor(variant: AlphaThemeVariant): AlphaColorScheme = when (variant) {
    AlphaThemeVariant.GREY     -> greyColorScheme()
    AlphaThemeVariant.MIDNIGHT -> midnightColorScheme()
    AlphaThemeVariant.CARBON   -> carbonColorScheme()
    AlphaThemeVariant.AMOLED   -> amoledColorScheme()
    AlphaThemeVariant.VIOLET   -> violetColorScheme()
    AlphaThemeVariant.COSMOS   -> cosmosColorScheme()
    AlphaThemeVariant.EMERALD  -> emeraldColorScheme()
    AlphaThemeVariant.AZURE    -> azureColorScheme()
    AlphaThemeVariant.DAYLIGHT -> daylightColorScheme()
    AlphaThemeVariant.SAND     -> sandColorScheme()
    AlphaThemeVariant.SKY      -> skyColorScheme()
    AlphaThemeVariant.LILAC    -> lilacColorScheme()
}

// --- Reusable building blocks ---

@Composable
private fun SectionLabel(text: String, @Suppress("UNUSED_PARAMETER") colors: AlphaColorScheme) {
    com.alphamessenger.ui.components.OptionSection(text)
}

@Composable
private fun SubLabel(text: String, colors: AlphaColorScheme) {
    Text(
        text,
        color = colors.textMuted,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 2.dp, top = 4.dp, bottom = 6.dp),
    )
}

@Composable
private fun SectionCard(colors: AlphaColorScheme, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.bgSecondary)
            .padding(16.dp),
    ) { content() }
}

/** A slider between a small and a large mark; [onDone] once the finger lifts. */
@Composable
private fun ScaleSlider(
    small: String,
    large: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    colors: AlphaColorScheme,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(small, color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.width(22.dp), textAlign = TextAlign.Center)
        androidx.compose.material3.Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.bgTertiary,
            ),
        )
        Text(large, color = colors.textMuted, fontSize = 20.sp, modifier = Modifier.width(22.dp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun WallpaperTile(
    selected: Boolean,
    colors: AlphaColorScheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    fill: @Composable () -> Unit,
    label: String,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) colors.accent else colors.alphaBorder,
                    shape = RoundedCornerShape(12.dp),
                )
                .clickable(onClick = onClick),
        ) {
            fill()
            if (selected) SelectedBadge(colors)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = colors.textMuted, fontSize = 11.sp)
    }
}

@Composable
private fun SwatchTile(
    selected: Boolean,
    brush: Brush,
    colors: AlphaColorScheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.accent else colors.alphaBorder,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick),
    ) {
        if (selected) SelectedBadge(colors)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.SelectedBadge(colors: AlphaColorScheme) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(4.dp)
            .size(20.dp)
            .clip(CircleShape)
            .background(colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AlphaIcons.Filled.Check, null, tint = colors.badgeText, modifier = Modifier.size(13.dp))
    }
}

// --- Haptic feedback helper ---

private fun hapticTick(ctx: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        }
    } catch (_: Exception) {
        // Silently ignore — some emulators lack vibration
    }
}

/**
 * Copies a gallery-picked image into app-private storage so the wallpaper
 * survives reboots and revoked content permissions. Returns the absolute
 * file path, or null on failure.
 */
internal fun copyWallpaperToInternal(ctx: Context, uri: Uri): String? = runCatching {
    val dir = File(ctx.filesDir, "wallpaper").apply { mkdirs() }
    val out = File(dir, "chat_wallpaper_${System.currentTimeMillis()}.jpg")
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { input.copyTo(it) }
    }
    out.absolutePath
}.getOrNull()

/** Where a decoration lives: the header only, or the whole main screen. */
@Composable
private fun DecorAreaChoice(fullScreen: Boolean, onChange: (Boolean) -> Unit) {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        listOf(false to R.string.decor_area_header, true to R.string.decor_area_screen).forEach { (full, label) ->
            val on = full == fullScreen
            Box(
                Modifier.weight(1f).height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) cs.accent else cs.bgTertiary)
                    .clickable { if (!on) onChange(full) },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(label), color = if (on) Color.White else cs.textPrimary, fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
