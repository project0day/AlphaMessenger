package com.alphamessenger.ui.chat

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.alphamessenger.R
import com.alphamessenger.ui.theme.AlphaTheme

/** Group menu: confirm, then delete for everyone every message I wrote in the chat. */
@Composable
fun DeleteMyMessagesDialog(vm: ChatViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val colors = AlphaTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(R.string.chat_delete_mine), color = colors.textPrimary) },
        text = { Text(stringResource(R.string.chat_delete_mine_body), color = colors.textSecondary) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                vm.deleteMyMessages { n ->
                    val text = when {
                        n < 0 -> ctx.getString(R.string.chat_delete_mine_failed)
                        n == 0 -> ctx.getString(R.string.chat_delete_mine_none)
                        else -> ctx.resources.getQuantityString(R.plurals.chat_delete_mine_done, n, n)
                    }
                    Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.common_delete), color = colors.danger) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
        },
    )
}
