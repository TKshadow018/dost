@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.snigtus.dost.ui.messaging

import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.snigtus.dost.FriendPhoto
import com.snigtus.dost.R
import com.snigtus.dost.ui.theme.DostThemePreset
import com.snigtus.dost.ui.theme.LocalDostThemePreset

internal data class ConversationRowPresentation(
    val title: String,
    val preview: String,
    val time: String,
    val photoUri: String,
    val unreadCount: Int,
    val isFavorite: Boolean,
    val isPreviewError: Boolean,
    val optionsDescription: String
)

@Composable
internal fun ConversationRowView(
    presentation: ConversationRowPresentation,
    onOpen: () -> Unit,
    onOptions: () -> Unit
) {
    val tokens = messagingThemeTokens(LocalDostThemePreset.current)
    Row(
        modifier = Modifier.fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClick = onOptions)
            .padding(start = 16.dp, end = 8.dp, top = tokens.rowVerticalPaddingDp.dp, bottom = tokens.rowVerticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FriendPhoto(
            presentation.photoUri,
            presentation.title,
            Modifier.size(tokens.rowAvatarSizeDp.dp).clip(CircleShape)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                (if (presentation.isFavorite) "★ " else "") + presentation.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (presentation.unreadCount > 0) FontWeight.Bold else MaterialTheme.typography.titleMedium.fontWeight
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                presentation.preview,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (presentation.unreadCount > 0) FontWeight.SemiBold else MaterialTheme.typography.bodyMedium.fontWeight
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (presentation.isPreviewError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (presentation.time.isNotBlank()) {
                Text(
                    presentation.time,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (presentation.unreadCount > 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (presentation.unreadCount > 0) {
                Badge { Text(presentation.unreadCount.coerceAtMost(99).toString()) }
            }
        }
        IconButton(onClick = onOptions, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(R.drawable.ic_more_vert),
                contentDescription = presentation.optionsDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal data class MessageActionPresentation(
    val label: String,
    val onClick: () -> Unit
)

internal data class MessageBubblePresentation(
    val isOutgoing: Boolean,
    val senderLabel: String?,
    val contextLabel: String?,
    val content: String,
    val time: String,
    val image: ImageBitmap?,
    val imageDescription: String?,
    val inlineActionLabel: String?
)

@Composable
internal fun MessageBubbleView(
    presentation: MessageBubblePresentation,
    actions: List<MessageActionPresentation>,
    onInlineAction: (() -> Unit)?
) {
    val preset = LocalDostThemePreset.current
    val tokens = messagingThemeTokens(preset)
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (presentation.isOutgoing) Alignment.End else Alignment.Start
    ) {
        Box {
            Surface(
                color = if (presentation.isOutgoing) tokens.outgoingBubble else tokens.incomingBubble,
                contentColor = if (presentation.isOutgoing) tokens.outgoingContent else tokens.incomingContent,
                shape = messageBubbleShape(preset, presentation.isOutgoing),
                modifier = Modifier.widthIn(max = 320.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (actions.isNotEmpty()) menuOpen = true }
                    )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    presentation.senderLabel?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (presentation.isOutgoing) tokens.outgoingContent
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    presentation.contextLabel?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    presentation.image?.let {
                        androidx.compose.foundation.Image(
                            bitmap = it,
                            contentDescription = presentation.imageDescription,
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        )
                    }
                    Text(presentation.content, style = MaterialTheme.typography.bodyLarge)
                    if (presentation.inlineActionLabel != null && onInlineAction != null) {
                        androidx.compose.material3.TextButton(onClick = onInlineAction) {
                            Text(presentation.inlineActionLabel)
                        }
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        onClick = {
                            menuOpen = false
                            action.onClick()
                        }
                    )
                }
            }
        }
        Text(
            presentation.time,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

internal data class MessageComposerPresentation(
    val draft: String,
    val enabled: Boolean,
    val canSend: Boolean,
    val hasSelectedImage: Boolean,
    val selectedImage: ImageBitmap?,
    val placeholder: String,
    val attachImageLabel: String,
    val selectedImageLabel: String,
    val removeImageLabel: String,
    val sendLabel: String
)

@Composable
internal fun MessageComposerView(
    presentation: MessageComposerPresentation,
    onDraftChange: (String) -> Unit,
    onAttachImage: () -> Unit,
    onRemoveImage: () -> Unit,
    onSend: () -> Unit,
    showAttachButton: Boolean = true
) {
    val preset = LocalDostThemePreset.current
    val tokens = messagingThemeTokens(preset)
    Surface(
        color = tokens.composerBackground,
        shadowElevation = 6.dp,
        modifier = Modifier.imePadding()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (presentation.hasSelectedImage) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presentation.selectedImage?.let { preview ->
                        Image(
                            preview,
                            contentDescription = presentation.selectedImageLabel,
                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp))
                        )
                    }
                    androidx.compose.material3.TextButton(onClick = onRemoveImage) {
                        Text(presentation.removeImageLabel)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showAttachButton) IconButton(
                    onClick = onAttachImage,
                    enabled = presentation.enabled,
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(tokens.composerFieldBackground)
                ) {
                    Icon(
                        painterResource(
                            if (preset == DostThemePreset.APPLE_MESSAGES || preset == DostThemePreset.WHATSAPP) {
                                R.drawable.ic_add
                            } else {
                                R.drawable.ic_photo
                            }
                        ),
                        contentDescription = presentation.attachImageLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                BasicTextField(
                    value = presentation.draft,
                    onValueChange = onDraftChange,
                    enabled = presentation.enabled,
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(tokens.composerFieldRadiusDp.dp))
                        .background(tokens.composerFieldBackground)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { contentDescription = presentation.placeholder },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    maxLines = 4,
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (presentation.draft.isBlank()) {
                                Text(
                                    presentation.placeholder,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                IconButton(
                    enabled = presentation.canSend,
                    onClick = onSend,
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                        .background(if (presentation.canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_send),
                        contentDescription = presentation.sendLabel,
                        tint = if (presentation.canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MessagingThemePreview(preset: DostThemePreset) {
    val tokens = messagingThemeTokens(preset)
    Column(
        modifier = Modifier.size(width = 104.dp, height = 60.dp)
            .clip(RoundedCornerShape(preset.cornerRadiusDp.dp))
            .background(tokens.conversationBackground)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(
                modifier = Modifier.size(13.dp).clip(CircleShape)
                    .background(tokens.outgoingBubble.copy(alpha = 0.9f))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Alex", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = preset.palette.onSurface)
                Text("See you soon", fontSize = 7.sp, color = preset.palette.onSurfaceVariant, maxLines = 1)
            }
        }
        Surface(
            color = tokens.outgoingBubble,
            contentColor = tokens.outgoingContent,
            shape = messageBubbleShape(preset, outgoing = true),
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Sounds good!", modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp), fontSize = 7.sp)
        }
    }
}
