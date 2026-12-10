package com.alphamessenger.ui.contacts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alphamessenger.R
import com.alphamessenger.ui.components.OptionDivider
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionNote
import com.alphamessenger.ui.components.OptionSwitchRow

/** A muted group still notifies when it names me or answers me, unless switched off here. */
@Composable
internal fun GroupMuteExceptions(viewModel: ContactInfoViewModel) {
    var mentions by remember { mutableStateOf<Boolean?>(null) }
    var replies by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(viewModel) {
        val ex = viewModel.muteExceptions()
        mentions = ex.mentions
        replies = ex.replies
    }
    val m = mentions ?: return
    val r = replies ?: return
    Column(Modifier.padding(horizontal = 16.dp)) {
        OptionGroup {
            OptionSwitchRow(
                title = stringResource(R.string.mute_exception_mentions),
                checked = m,
                onCheckedChange = { mentions = it; viewModel.setMuteExceptions(it, r) },
            )
            OptionDivider()
            OptionSwitchRow(
                title = stringResource(R.string.mute_exception_replies),
                checked = r,
                onCheckedChange = { replies = it; viewModel.setMuteExceptions(m, it) },
            )
        }
        OptionNote(stringResource(R.string.mute_exception_note))
    }
}
