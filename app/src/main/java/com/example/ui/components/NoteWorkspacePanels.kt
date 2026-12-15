package com.example.ui.components

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.InlineFigureRef
import com.example.data.local.NoteOutputItem
import com.example.data.local.NoteOutputKind
import com.example.ui.AiHelperAction
import com.example.ui.AiHelperState
import com.example.ui.theme.NotoBengaliFontFamily
import java.io.File

enum class WorkspaceLayer {
    SOURCES,
    NOTE,
    OUTPUTS
}

private fun formatWorkspaceDigits(number: Int, isBengaliUi: Boolean): String {
    if (!isBengaliUi) return number.toString()
    val bnDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return number.toString().map { ch ->
        if (ch in '0'..'9') bnDigits[ch - '0'] else ch
    }.joinToString("")
}

@Composable
fun WorkspaceTabBar(
    activeLayer: WorkspaceLayer,
    sourceCount: Int,
    outputCount: Int,
    isBengaliUi: Boolean,
    onSelectLayer: (WorkspaceLayer) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            WorkspaceTabPill(
                label = stringResource(if (isBengaliUi) R.string.tab_sources_bn else R.string.tab_sources_en),
                badgeCount = sourceCount,
                icon = Icons.Rounded.FolderCopy,
                selected = activeLayer == WorkspaceLayer.SOURCES,
                isBengaliUi = isBengaliUi,
                onClick = { onSelectLayer(WorkspaceLayer.SOURCES) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_tab_sources")
            )
            WorkspaceTabPill(
                label = stringResource(if (isBengaliUi) R.string.tab_note_bn else R.string.tab_note_en),
                badgeCount = 0,
                icon = Icons.Rounded.EditNote,
                selected = activeLayer == WorkspaceLayer.NOTE,
                isBengaliUi = isBengaliUi,
                onClick = { onSelectLayer(WorkspaceLayer.NOTE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_tab_note")
            )
            WorkspaceTabPill(
                label = stringResource(if (isBengaliUi) R.string.tab_outputs_bn else R.string.tab_outputs_en),
                badgeCount = outputCount,
                icon = Icons.Rounded.AutoAwesome,
                selected = activeLayer == WorkspaceLayer.OUTPUTS,
                isBengaliUi = isBengaliUi,
                onClick = { onSelectLayer(WorkspaceLayer.OUTPUTS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_tab_outputs")
            )
        }
    }
}

@Composable
private fun WorkspaceTabPill(
    label: String,
    badgeCount: Int,
    icon: ImageVector,
    selected: Boolean,
    isBengaliUi: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = modifier.height(44.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = NotoBengaliFontFamily,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeCount > 0) {
                Spacer(modifier = Modifier.width(5.dp))
                Surface(
                    shape = CircleShape,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                ) {
                    Text(
                        text = formatWorkspaceDigits(badgeCount, isBengaliUi),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SourcesWorkspacePanel(
    sourcePaths: List<String>,
    title: String,
    isBengaliUi: Boolean,
    onAddPageCamera: () -> Unit,
    onAddPageGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val existingSources = remember(sourcePaths) {
        sourcePaths.filter { File(it).exists() }
    }
    var selectedSourceIdx by remember(existingSources.size) { mutableIntStateOf(0) }
    val clampedIndex = selectedSourceIdx.coerceIn(0, (existingSources.size - 1).coerceAtLeast(0))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.sources_header_bn else R.string.sources_header_en
                            ),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = NotoBengaliFontFamily,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.sources_subtitle_bn else R.string.sources_subtitle_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = if (isBengaliUi) {
                                "${formatWorkspaceDigits(existingSources.size, true)}টি সোর্স"
                            } else {
                                "${existingSources.size} sources"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (existingSources.isEmpty()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.sources_empty_bn else R.string.sources_empty_en
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        existingSources.forEachIndexed { idx, path ->
                            val isSelected = idx == clampedIndex
                            val sourceNumberLabel = stringResource(
                                if (isBengaliUi) R.string.source_item_label_bn else R.string.source_item_label_en,
                                idx + 1
                            )
                            val badgeText = formatWorkspaceDigits(idx + 1, isBengaliUi)
                            Surface(
                                onClick = { selectedSourceIdx = idx },
                                shape = MaterialTheme.shapes.medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.4.dp else 0.75.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("source_item_card_${idx + 1}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceContainerHighest
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    AsyncImage(
                                        model = File(path),
                                        contentDescription = sourceNumberLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(MaterialTheme.shapes.small)
                                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                                    )

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sourceNumberLabel,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontFamily = NotoBengaliFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (idx == 0) {
                                                if (isBengaliUi) "মূল স্ক্যান পাতা" else "Primary scanned page"
                                            } else {
                                                if (isBengaliUi) "সংযুক্ত পাতা • ক্রম $badgeText" else "Appended page • #$badgeText"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val selectedPath = existingSources[clampedIndex]
                    ProofImageViewerCard(
                        imagePath = selectedPath,
                        title = "$title (${clampedIndex + 1})",
                        isBengaliUi = isBengaliUi
                    )
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.add_page_title_bn else R.string.add_page_title_en
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = NotoBengaliFontFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAddPageCamera,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sources_add_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.add_via_camera_bn else R.string.add_via_camera_en
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onAddPageGallery,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sources_add_gallery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.add_via_gallery_bn else R.string.add_via_gallery_en
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StandaloneFiguresStrip(
    figures: List<InlineFigureRef>,
    palette: ReaderPalette,
    isBengaliUi: Boolean,
    onPreviewFigure: (String) -> Unit,
    onDownloadFigure: (Int, InlineFigureRef) -> Unit,
    onShareFigure: (Int, InlineFigureRef) -> Unit,
    modifier: Modifier = Modifier
) {
    if (figures.isEmpty()) return
    val context = LocalContext.current
    val prefixLabel = stringResource(if (isBengaliUi) R.string.figure_label_bn else R.string.figure_label_en)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .testTag("standalone_figures_strip")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                        imageVector = Icons.Rounded.Collections,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.standalone_figures_title_bn else R.string.standalone_figures_title_en
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = NotoBengaliFontFamily,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
                Text(
                    text = formatWorkspaceDigits(figures.size, isBengaliUi),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                figures.forEachIndexed { idx, fig ->
                    val figNum = idx + 1
                    val figFile = remember(fig.id, fig.mode) {
                        FigureDocumentParser.resolveExistingFile(context, fig)
                    }
                    if (figFile != null) {
                        Surface(
                            onClick = { onPreviewFigure(fig.id) },
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(172.dp)
                                .testTag("standalone_figure_tile_${fig.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(
                                            if (fig.mode == FigureRenderMode.SKETCH) palette.paperColor else Color.White
                                        )
                                        .border(0.6.dp, palette.borderColor, MaterialTheme.shapes.small)
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = figFile,
                                        contentDescription = "$prefixLabel $figNum",
                                        contentScale = ContentScale.Fit,
                                        colorFilter = if (fig.mode == FigureRenderMode.SKETCH) {
                                            ColorFilter.tint(palette.inkColor, BlendMode.SrcIn)
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .aspectRatio(fig.aspectRatio)
                                    )
                                }

                                Text(
                                    text = if (fig.caption.isNotBlank()) {
                                        "$prefixLabel ${formatWorkspaceDigits(figNum, isBengaliUi)}: ${fig.caption}"
                                    } else {
                                        "$prefixLabel ${formatWorkspaceDigits(figNum, isBengaliUi)}"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = NotoBengaliFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = { onDownloadFigure(figNum, fig) },
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("standalone_download_${fig.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(
                                                    if (isBengaliUi) R.string.figure_download_bn else R.string.figure_download_en
                                                ),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { onShareFigure(figNum, fig) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("standalone_share_${fig.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = stringResource(
                                                if (isBengaliUi) R.string.share_bn else R.string.share_en
                                            ),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OutputsStudioPanel(
    outputs: List<NoteOutputItem>,
    figureCount: Int,
    aiHelperState: AiHelperState,
    isGeneratingExport: Boolean,
    isBengaliUi: Boolean,
    onCreatePdf: () -> Unit,
    onCreateTxt: () -> Unit,
    onSaveAllFigures: () -> Unit,
    onRunAiHelper: (AiHelperAction) -> Unit,
    onClearAiHelper: () -> Unit,
    onApplyTextToNote: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onOpenOutputFile: (NoteOutputItem) -> Unit,
    onSaveOutputAs: (NoteOutputItem) -> Unit,
    onShareOutputFile: (NoteOutputItem) -> Unit,
    onDeleteOutput: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Studio Creators Grid
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.studio_create_header_bn else R.string.studio_create_header_en
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = NotoBengaliFontFamily,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    if (isGeneratingExport) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Offline File Outputs Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioCreatorCard(
                        icon = Icons.Rounded.PictureAsPdf,
                        label = stringResource(
                            if (isBengaliUi) R.string.studio_pdf_action_bn else R.string.studio_pdf_action_en
                        ),
                        subtitle = if (isBengaliUi) "অফলাইন নোট + চিত্র" else "Offline Note + Figures",
                        onClick = onCreatePdf,
                        enabled = !isGeneratingExport,
                        accent = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("studio_create_pdf")
                    )
                    StudioCreatorCard(
                        icon = Icons.Rounded.Description,
                        label = stringResource(
                            if (isBengaliUi) R.string.studio_txt_action_bn else R.string.studio_txt_action_en
                        ),
                        subtitle = if (isBengaliUi) "পরিষ্কার প্লেইন টেক্সট" else "Clean Plain Text",
                        onClick = onCreateTxt,
                        enabled = !isGeneratingExport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("studio_create_txt")
                    )
                }

                if (figureCount > 0) {
                    StudioCreatorCard(
                        icon = Icons.Rounded.Image,
                        label = stringResource(
                            if (isBengaliUi) R.string.studio_figures_action_bn else R.string.studio_figures_action_en
                        ) + " (${formatWorkspaceDigits(figureCount, isBengaliUi)})",
                        subtitle = if (isBengaliUi) "প্রতিটি চিত্র আলাদা PNG হিসেবে গ্যালারিতে সেভ হবে" else "Export every extracted diagram as standalone PNG",
                        onClick = onSaveAllFigures,
                        enabled = !isGeneratingExport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_save_all_figures")
                    )
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Text(
                    text = if (isBengaliUi) "অনলাইন স্টাডি টুলস (AI)" else "Online Study Tools (AI)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioAiChip(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = stringResource(if (isBengaliUi) R.string.proofread_bn else R.string.proofread_en),
                        onClick = { onRunAiHelper(AiHelperAction.PROOFREAD) },
                        modifier = Modifier.testTag("ai_proofread_chip")
                    )
                    StudioAiChip(
                        icon = Icons.Rounded.Summarize,
                        label = stringResource(if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en),
                        onClick = { onRunAiHelper(AiHelperAction.SUMMARIZE) },
                        modifier = Modifier.testTag("ai_summarize_chip")
                    )
                    StudioAiChip(
                        icon = Icons.Rounded.Translate,
                        label = stringResource(if (isBengaliUi) R.string.translate_bn else R.string.translate_en),
                        onClick = { onRunAiHelper(AiHelperAction.TRANSLATE) },
                        modifier = Modifier.testTag("ai_translate_chip")
                    )
                }
            }
        }

        // 2. Active Streaming / Live AI Result
        AnimatedVisibility(visible = aiHelperState !is AiHelperState.Idle) {
            StudioLiveAiCard(
                state = aiHelperState,
                isBengaliUi = isBengaliUi,
                onApplyToNote = onApplyTextToNote,
                onCopy = onCopyText,
                onDismiss = onClearAiHelper
            )
        }

        // 3. Persistent Generated Outputs List
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.studio_generated_header_bn else R.string.studio_generated_header_en
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = NotoBengaliFontFamily,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    if (outputs.isNotEmpty()) {
                        Text(
                            text = formatWorkspaceDigits(outputs.size, isBengaliUi),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (outputs.isEmpty()) {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.studio_outputs_empty_bn else R.string.studio_outputs_empty_en
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    outputs.forEach { item ->
                        GeneratedOutputCard(
                            item = item,
                            isBengaliUi = isBengaliUi,
                            onOpen = { onOpenOutputFile(item) },
                            onSaveAs = { onSaveOutputAs(item) },
                            onShare = { onShareOutputFile(item) },
                            onCopyText = { item.textContent?.let(onCopyText) },
                            onApplyText = { item.textContent?.let(onApplyTextToNote) },
                            onDelete = { onDeleteOutput(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioCreatorCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.85.dp,
            if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = NotoBengaliFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (accent) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StudioAiChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = NotoBengaliFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun GeneratedOutputCard(
    item: NoteOutputItem,
    isBengaliUi: Boolean,
    onOpen: () -> Unit,
    onSaveAs: () -> Unit,
    onShare: () -> Unit,
    onCopyText: () -> Unit,
    onApplyText: () -> Unit,
    onDelete: () -> Unit
) {
    val (icon, badgeLabel) = when (item.kind) {
        NoteOutputKind.PDF_EXPORT -> Icons.Rounded.PictureAsPdf to "PDF"
        NoteOutputKind.TXT_EXPORT -> Icons.Rounded.Description to "TXT"
        NoteOutputKind.IMAGE_DOWNLOAD -> Icons.Rounded.Image to if (isBengaliUi) "চিত্র" else "IMAGE"
        NoteOutputKind.AI_SUMMARY -> Icons.Rounded.Summarize to if (isBengaliUi) "সারাংশ" else "SUMMARY"
        NoteOutputKind.AI_TRANSLATION -> Icons.Rounded.Translate to if (isBengaliUi) "অনুবাদ" else "TRANSLATE"
        NoteOutputKind.AI_PROOFREAD -> Icons.Rounded.AutoFixHigh to if (isBengaliUi) "শুদ্ধ" else "PROOFREAD"
    }
    val timeText = remember(item.createdAt) {
        DateUtils.getRelativeTimeSpanString(
            item.createdAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
    val localFileExists = remember(item.filePath) {
        item.filePath?.let { File(it).exists() } == true
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("output_item_card_${item.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = NotoBengaliFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$badgeLabel • $timeText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_output_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.delete_cd_bn else R.string.delete_cd_en
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!item.textContent.isNullOrBlank()) {
                SelectionContainer {
                    Text(
                        text = item.textContent,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = NotoBengaliFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (localFileExists) {
                    OutlinedButton(
                        onClick = onOpen,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(if (isBengaliUi) R.string.output_open_bn else R.string.output_open_en))
                    }
                    OutlinedButton(
                        onClick = onSaveAs,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(if (isBengaliUi) R.string.output_save_as_bn else R.string.output_save_as_en))
                    }
                    OutlinedButton(
                        onClick = onShare,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(if (isBengaliUi) R.string.share_bn else R.string.share_en))
                    }
                }
                if (!item.textContent.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onCopyText,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(if (isBengaliUi) R.string.copy_all_bn else R.string.copy_all_en))
                    }
                    if (item.kind == NoteOutputKind.AI_PROOFREAD || item.kind == NoteOutputKind.AI_TRANSLATION) {
                        Button(
                            onClick = onApplyText,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(stringResource(if (isBengaliUi) R.string.apply_text_bn else R.string.apply_text_en))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioLiveAiCard(
    state: AiHelperState,
    isBengaliUi: Boolean,
    onApplyToNote: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_helper_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                    Text(
                        text = when (state) {
                            is AiHelperState.Loading -> stringResource(
                                if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                            )
                            is AiHelperState.Streaming -> actionTitleText(state.action, isBengaliUi)
                            is AiHelperState.Success -> actionTitleText(state.action, isBengaliUi)
                            is AiHelperState.Error -> if (isBengaliUi) "অনলাইন সহায়তা ত্রুটি" else "Online Tool Error"
                            AiHelperState.Idle -> ""
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en))
                }
            }

            when (state) {
                is AiHelperState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is AiHelperState.Streaming -> {
                    SelectionContainer {
                        Text(
                            text = state.partialText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                        )
                    }
                }
                is AiHelperState.Success -> {
                    SelectionContainer {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCopy(state.text) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(if (isBengaliUi) R.string.copy_all_bn else R.string.copy_all_en))
                        }
                        Button(
                            onClick = { onApplyToNote(state.text) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(stringResource(if (isBengaliUi) R.string.apply_text_bn else R.string.apply_text_en))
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

private fun actionTitleText(action: AiHelperAction, isBn: Boolean): String = when (action) {
    AiHelperAction.PROOFREAD -> if (isBn) "শুদ্ধ করা সংস্করণ" else "Proofread Text"
    AiHelperAction.SUMMARIZE -> if (isBn) "সারাংশ" else "Summary"
    AiHelperAction.TRANSLATE -> if (isBn) "অনুবাদ" else "Translation"
}
