package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.chatlist.shortKey
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.AlphaTheme

private val CONTACT_CODE = Regex("""(?:nostr:)?(?:npub1[02-9ac-hj-np-z]{58}|nprofile1[02-9ac-hj-np-z]{20,})""")

/** A message that is nothing but a contact code (a key, or a key with its relays). */
fun extractContactCode(text: String): String? =
    text.trim().takeIf { CONTACT_CODE.matches(it) }?.removePrefix("nostr:")

private const val BECH32 = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

/** The public key (hex) a contact code names: an npub, or an nprofile's first record. */
fun contactPubkeyHex(code: String): String? = runCatching {
    val s = code.trim().removePrefix("nostr:").lowercase()
    val sep = s.lastIndexOf('1')
    val hrp = s.substring(0, sep)
    val five = s.substring(sep + 1).dropLast(6).map { BECH32.indexOf(it).also { v -> require(v >= 0) } }
    // 5-bit groups back to bytes.
    val bytes = ArrayList<Byte>()
    var acc = 0; var bits = 0
    for (v in five) {
        acc = (acc shl 5) or v; bits += 5
        if (bits >= 8) { bits -= 8; bytes += ((acc shr bits) and 0xFF).toByte() }
    }
    val key = when (hrp) {
        "npub" -> bytes.take(32)
        // TLV: type 0 is the 32-byte key.
        "nprofile" -> if (bytes[0].toInt() == 0 && bytes[1].toInt() == 32) bytes.subList(2, 34) else null
        else -> null
    }
    key?.takeIf { it.size == 32 }?.joinToString("") { "%02x".format(it) }
}.getOrNull()

/** A request to start a chat from a contact card, answered by [ContactLinkHost]. */
object ContactLinkUi {
    var request by mutableStateOf<String?>(null)
}

/** A shared contact code shown as a card, never as the long raw code. */
@Composable
fun ContactLinkCard(code: String, colors: AlphaColorScheme, onAccentBubble: Boolean) {
    val cardBg = if (onAccentBubble) Color.White.copy(alpha = 0.20f) else colors.accent.copy(alpha = 0.12f)
    val titleColor = if (onAccentBubble) Color.White else colors.accent
    val keyColor = if (onAccentBubble) Color.White.copy(alpha = 0.85f) else colors.textSecondary
    Column(
        Modifier.widthIn(min = 220.dp).clip(RoundedCornerShape(14.dp)).background(cardBg)
            .clickable { ContactLinkUi.request = code }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(titleColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Icon(AlphaIcons.Outlined.Person, null, tint = titleColor, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(stringResource(R.string.contact_card_title), color = titleColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(shortKey(code), color = keyColor, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp))
                .background(if (onAccentBubble) Color.White.copy(alpha = 0.92f) else colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.contact_card_write),
                color = if (onAccentBubble) colors.accent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Asks before a contact card opens a chat: a tap on a card alone never adds anyone. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ContactLinkHost(onWrite: (String) -> Unit) {
    val code = ContactLinkUi.request ?: return
    val colors = AlphaTheme.colorScheme
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = { ContactLinkUi.request = null }) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(colors.accentDim),
                contentAlignment = Alignment.Center,
            ) { Icon(AlphaIcons.Outlined.Person, null, tint = colors.accent, modifier = Modifier.size(34.dp)) }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.contact_card_title), color = colors.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(shortKey(code), color = colors.textSecondary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.contact_card_question), color = colors.textMuted, fontSize = 13.sp)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(colors.bgTertiary)
                        .clickable { ContactLinkUi.request = null }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.common_cancel), color = colors.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(colors.accent)
                        .clickable { ContactLinkUi.request = null; onWrite(code) }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.contact_card_write), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
