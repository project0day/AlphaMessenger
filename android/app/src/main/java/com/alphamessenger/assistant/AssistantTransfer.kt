package com.alphamessenger.assistant

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.data.AlphaCoreRepository
import com.alphamessenger.ui.components.OptionDivider
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionRow
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the sealed file holds; opening a file of another kind fails. */
private const val FILE_KIND = "assistants"
private const val MIN_PASSWORD = 8

/**
 * Assistants to a file and back: every profile with its address, model and key.
 * The file carries keys, so it is always sealed with a password of its own.
 */
@Composable
internal fun AssistantTransferGroup(repository: AlphaCoreRepository) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var importFrom by remember { mutableStateOf<Uri?>(null) }
    var exportPassword by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = exportPassword
        exportPassword = null
        if (uri == null || password == null) return@rememberLauncherForActivityResult
        scope.launch {
            val done = runCatching {
                val sealed = repository.sealSettingsFile(FILE_KIND, AssistantStore.exportJson().toByteArray(), password)
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(sealed) } ?: error("no output")
                }
            }.isSuccess
            Toast.makeText(ctx, if (done) R.string.assistant_export_done else R.string.assistant_export_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { error = null; importFrom = uri }
    }

    OptionGroup {
        OptionRow(
            title = stringResource(R.string.assistant_export),
            icon = AlphaIcons.Outlined.Upload,
            onClick = if (AssistantStore.profiles.value.isNotEmpty()) ({ error = null; exporting = true }) else null,
            chevron = false,
        )
        OptionDivider()
        OptionRow(
            title = stringResource(R.string.assistant_import),
            icon = AlphaIcons.Outlined.Download,
            onClick = { open.launch(arrayOf("*/*")) },
            chevron = false,
        )
    }

    if (exporting) {
        PasswordDialog(
            title = stringResource(R.string.assistant_export),
            hint = stringResource(R.string.assistant_export_hint),
            confirmTwice = true,
            busy = false,
            error = error,
            onDismiss = { exporting = false },
            onConfirm = { password ->
                exporting = false
                exportPassword = password
                create.launch("assistants.alpha")
            },
        )
    }

    importFrom?.let { uri ->
        PasswordDialog(
            title = stringResource(R.string.assistant_import),
            hint = stringResource(R.string.assistant_import_hint),
            confirmTwice = false,
            busy = busy,
            error = error,
            onDismiss = { if (!busy) importFrom = null },
            onConfirm = { password ->
                busy = true
                scope.launch {
                    val count = runCatching {
                        val bytes = withContext(Dispatchers.IO) {
                            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("no input")
                        }
                        val plain = repository.openSettingsFile(FILE_KIND, bytes, password)
                        AssistantStore.importJson(String(plain))
                    }.getOrNull()
                    busy = false
                    if (count == null) {
                        error = ctx.getString(R.string.assistant_import_failed)
                    } else {
                        importFrom = null
                        Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.assistant_import_done, count, count), Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    hint: String,
    confirmTwice: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val cs = AlphaTheme.colorScheme
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val ok = password.length >= MIN_PASSWORD && (!confirmTwice || password == repeat)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.bgSecondary,
        title = { Text(title, color = cs.textPrimary) },
        text = {
            Column {
                Text(hint, color = cs.textMuted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, singleLine = true, enabled = !busy,
                    label = { Text(stringResource(R.string.assistant_file_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                if (confirmTwice) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = repeat, onValueChange = { repeat = it }, singleLine = true,
                        label = { Text(stringResource(R.string.assistant_file_password_repeat)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = cs.danger, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok && !busy, onClick = { onConfirm(password) }) {
                if (busy) CircularProgressIndicator(strokeWidth = 2.dp, color = cs.accent, modifier = Modifier.height(18.dp))
                else Text(stringResource(R.string.common_continue), color = if (ok) cs.accent else cs.textMuted)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.common_cancel), color = cs.textMuted) }
        },
    )
}
