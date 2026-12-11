package com.alphamessenger.ui.chat.media.v2.pager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.chat.media.MediaItem
import com.alphamessenger.ui.icons.AlphaIcons

/**
 * A file that is not a picture, met while paging through a chat's files:
 * what it is, how big, from whom, and a way to open it.
 */
@Composable
internal fun DocumentRenderer(item: MediaItem, onOpen: ((MediaItem) -> Unit)?) {
    val ctx = LocalContext.current
    val name = item.filename?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: stringResource(R.string.media_document)
    val ext = name.substringAfterLast('.', "").uppercase().take(5)
    val tint = extColor(ext)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(112.dp).clip(RoundedCornerShape(28.dp)).background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(AlphaIcons.Outlined.InsertDriveFile, null, tint = tint, modifier = Modifier.size(44.dp))
                if (ext.isNotEmpty()) Text(ext, color = tint, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Text(
            name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 22.dp).widthIn(max = 420.dp),
        )
        val details = listOfNotNull(
            item.sizeBytes?.takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(ctx, it) },
            ext.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
        if (details.isNotEmpty()) Text(details, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        val from = listOfNotNull(item.senderName?.takeIf { it.isNotBlank() }, item.timestamp?.takeIf { it.isNotBlank() }?.let { com.alphamessenger.ui.chat.media.v2.viewerSentAtLabel(it) }).joinToString(" · ")
        if (from.isNotEmpty()) Text(from, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        if (onOpen != null) {
            Text(
                stringResource(R.string.common_open), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 28.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.16f))
                    .clickable { onOpen(item) }.padding(horizontal = 28.dp, vertical = 11.dp),
            )
        }
    }
}

/** A steady colour per kind of file, so an archive never looks like a document. */
private fun extColor(ext: String): Color = when (ext) {
    "APK", "XAPK", "APKS" -> Color(0xFF3DDC84)
    "PDF" -> Color(0xFFF2574A)
    "ZIP", "RAR", "7Z", "TAR", "GZ" -> Color(0xFFF2A33A)
    "DOC", "DOCX", "ODT", "TXT", "RTF" -> Color(0xFF4B8DF8)
    "XLS", "XLSX", "ODS", "CSV" -> Color(0xFF2FB36B)
    "PPT", "PPTX", "ODP" -> Color(0xFFF28C38)
    "MP3", "FLAC", "OGG", "M4A", "WAV", "OPUS" -> Color(0xFFB06CF2)
    else -> Color(0xFF8E9AAF)
}
