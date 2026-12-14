package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.OcrMode
import com.example.ui.AiHelperAction
import com.example.ui.AiHelperState
import com.example.ui.ScanUiState
import com.example.ui.theme.NotoBengaliFontFamily
import java.io.File
import java.util.Locale

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun ScanResultScreen(
    result: ScanUiState.Result,
    isBengaliUi: Boolean,
    onTitleChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onRunAiHelper: (AiHelperAction) -> Unit,
    onClearAiHelper: () -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onClose() }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var isEditing by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableFloatStateOf(17f) }
    var isSpeaking by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        engine
    }

    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val copiedMsg = stringResource(
        if (isBengaliUi) R.string.copied_toast_bn else R.string.copied_toast_en
    )

    val wordCount = remember(result.text) {
        result.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("result_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                        )
                    )
                }
                Column {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.result_title_bn else R.string.result_title_en
                        ),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (isBengaliUi) {
                            "$wordCount শব্দ • ${result.text.length} অক্ষর"
                        } else {
                            "$wordCount words • ${result.text.length} chars"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Mode badge
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (result.mode == OcrMode.AI_MULTILINGUAL) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (result.mode == OcrMode.AI_MULTILINGUAL) {
                                Icons.Rounded.AutoAwesome
                            } else {
                                Icons.Rounded.OfflineBolt
                            },
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (result.mode == OcrMode.AI_MULTILINGUAL) "AI"
                            else if (isBengaliUi) "অফলাইন" else "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                IconButton(
                    onClick = { onDelete(result.recordId) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("result_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.delete_cd_bn else R.string.delete_cd_en
                        ),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Scrollable Editorial Paper Content
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Optional captured page thumbnail + editable title row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val imgFile = result.imagePath?.let { File(it) }
                if (imgFile != null && imgFile.exists()) {
                    AsyncImage(
                        model = imgFile,
                        contentDescription = result.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(MaterialTheme.shapes.small)
                    )
                }
                OutlinedTextField(
                    value = result.title,
                    onValueChange = onTitleChange,
                    label = {
                        Text(
                            stringResource(
                                if (isBengaliUi) R.string.scan_title_hint_bn else R.string.scan_title_hint_en
                            )
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("result_title_input")
                )
            }

            // Reader Toolbar: Select vs Edit mode + Font Size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        ToolbarSwitchChip(
                            selected = !isEditing,
                            label = stringResource(
                                if (isBengaliUi) R.string.select_mode_bn else R.string.select_mode_en
                            ),
                            icon = Icons.Rounded.TextFields,
                            onClick = { isEditing = false },
                            modifier = Modifier.testTag("select_mode_chip")
                        )
                        ToolbarSwitchChip(
                            selected = isEditing,
                            label = stringResource(
                                if (isBengaliUi) R.string.edit_mode_bn else R.string.edit_mode_en
                            ),
                            icon = Icons.Rounded.Edit,
                            onClick = { isEditing = true },
                            modifier = Modifier.testTag("edit_mode_chip")
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilledTonalButton(
                        onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(13f) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("A-", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(26f) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("A+", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (!isEditing) {
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.select_tip_bn else R.string.select_tip_en
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                )
            }

            // Main Book Text Paper Card (Selectable or Editable)
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                if (isEditing) {
                    OutlinedTextField(
                        value = result.text,
                        onValueChange = onTextChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = NotoBengaliFontFamily,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp)
                            .testTag("result_text_editor")
                    )
                } else {
                    SelectionContainer {
                        Text(
                            text = result.text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = NotoBengaliFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.58f).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp)
                                .testTag("result_selectable_text")
                        )
                    }
                }
            }

            // Smart AI Actions (Summarize & Translate)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AssistChip(
                    onClick = { onRunAiHelper(AiHelperAction.SUMMARIZE) },
                    label = {
                        Text(
                            stringResource(
                                if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Summarize,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("ai_summarize_chip")
                )
                AssistChip(
                    onClick = { onRunAiHelper(AiHelperAction.TRANSLATE) },
                    label = {
                        Text(
                            stringResource(
                                if (isBengaliUi) R.string.translate_bn else R.string.translate_en
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("ai_translate_chip")
                )
            }

            // AI Helper Result Card
            AnimatedVisibility(
                visible = result.aiHelperState !is AiHelperState.Idle,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                AiHelperResultCard(
                    state = result.aiHelperState,
                    isBengaliUi = isBengaliUi,
                    onCopy = { text ->
                        copyTextToClipboard(context, "PageLens AI", text)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowMessage(copiedMsg)
                    },
                    onDismiss = onClearAiHelper
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        // Bottom Sticky Copy / Listen / Share Bar
        Surface(
            tonalElevation = 8.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Listen (On-Device TTS)
                FilledTonalButton(
                    onClick = {
                        if (!ttsReady) {
                            onShowMessage(
                                if (isBengaliUi) "ভয়েস ইঞ্জিন প্রস্তুত হচ্ছে…"
                                else "Speech engine is initializing…"
                            )
                            return@FilledTonalButton
                        }
                        if (isSpeaking) {
                            tts.stop()
                            isSpeaking = false
                        } else {
                            val hasBn = result.text.any { it in '\u0980'..'\u09FF' }
                            val locale = if (hasBn) Locale("bn", "BD") else Locale.US
                            tts.language = locale
                            tts.speak(result.text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "pagelens_tts")
                            isSpeaking = true
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("listen_button")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                        contentDescription = stringResource(
                            if (isBengaliUi) {
                                if (isSpeaking) R.string.stop_listen_bn else R.string.listen_bn
                            } else {
                                if (isSpeaking) R.string.stop_listen_en else R.string.listen_en
                            }
                        )
                    )
                }

                // Share Intent
                FilledTonalButton(
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, result.text)
                            putExtra(Intent.EXTRA_TITLE, result.title)
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, result.title))
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("share_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.share_bn else R.string.share_en
                        )
                    )
                }

                // Primary One-Tap Copy All CTA
                Button(
                    onClick = {
                        copyTextToClipboard(context, result.title, result.text)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowMessage(copiedMsg)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("copy_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.copy_all_bn else R.string.copy_all_en
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarSwitchChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.height(36.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AiHelperResultCard(
    state: AiHelperState,
    isBengaliUi: Boolean,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    val headerText = when (state) {
                        is AiHelperState.Loading -> stringResource(
                            if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                        )
                        is AiHelperState.Streaming -> if (state.action == AiHelperAction.SUMMARIZE) {
                            stringResource(if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en)
                        } else {
                            stringResource(if (isBengaliUi) R.string.translate_bn else R.string.translate_en)
                        }
                        is AiHelperState.Success -> if (state.action == AiHelperAction.SUMMARIZE) {
                            stringResource(if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en)
                        } else {
                            stringResource(if (isBengaliUi) R.string.translate_bn else R.string.translate_en)
                        }
                        is AiHelperState.Error -> "Error"
                        AiHelperState.Idle -> ""
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                        ),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            when (state) {
                is AiHelperState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is AiHelperState.Streaming -> {
                    Text(
                        text = state.partialText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                    )
                }

                is AiHelperState.Success -> {
                    SelectionContainer {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { onCopy(state.text) }) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBengaliUi) "কপি করুন" else "Copy")
                        }
                    }
                }

                is AiHelperState.Error -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                AiHelperState.Idle -> Unit
            }
        }
    }
}
