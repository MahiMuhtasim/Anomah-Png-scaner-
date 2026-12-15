package com.example.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.local.FigureDocumentParser
import com.example.data.local.OcrMode
import com.example.data.local.ScanRecord
import com.example.ui.HistoryFilter
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.NotoBengaliFontFamily
import java.io.File

@Composable
fun HistoryScreen(
    scans: List<ScanRecord>,
    searchQuery: String,
    activeFilter: HistoryFilter,
    isBengaliUi: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (HistoryFilter) -> Unit,
    onOpenScan: (ScanRecord) -> Unit,
    onDeleteScan: (Long) -> Unit,
    onNavigateToScanner: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val copiedMsg = stringResource(
        if (isBengaliUi) R.string.copied_toast_bn else R.string.copied_toast_en
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Editorial Library Header with Brand & Version
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.saved_header_bn else R.string.saved_header_en
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FrauncesFontFamily
                    )
                )
                Text(
                    text = "${stringResource(R.string.app_name)} • ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (scans.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = if (isBengaliUi) "${scans.size}টি পাতা" else "${scans.size} saved",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Clean Tonal Search Input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    stringResource(
                        if (isBengaliUi) R.string.search_hint_bn else R.string.search_hint_en
                    )
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                            )
                        )
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .testTag("history_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val chipColors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
            )
            FilterChip(
                selected = activeFilter == HistoryFilter.ALL,
                onClick = { onFilterChange(HistoryFilter.ALL) },
                colors = chipColors,
                shape = CircleShape,
                label = {
                    Text(
                        stringResource(
                            if (isBengaliUi) R.string.filter_all_bn else R.string.filter_all_en
                        )
                    )
                },
                modifier = Modifier.testTag("filter_all_chip")
            )
            FilterChip(
                selected = activeFilter == HistoryFilter.BENGALI,
                onClick = { onFilterChange(HistoryFilter.BENGALI) },
                colors = chipColors,
                shape = CircleShape,
                label = {
                    Text(if (isBengaliUi) "বাংলা / মিশ্র" else "Bangla / Mixed")
                },
                modifier = Modifier.testTag("filter_bengali_chip")
            )
            FilterChip(
                selected = activeFilter == HistoryFilter.ENGLISH,
                onClick = { onFilterChange(HistoryFilter.ENGLISH) },
                colors = chipColors,
                shape = CircleShape,
                label = {
                    Text(stringResource(if (isBengaliUi) R.string.mode_en_only_bn else R.string.mode_en_only_en))
                },
                modifier = Modifier.testTag("filter_english_chip")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (scans.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_scan_hero_1797226564464),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.empty_saved_title_bn else R.string.empty_saved_title_en
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.empty_saved_desc_bn else R.string.empty_saved_desc_en
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onNavigateToScanner,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("empty_scan_cta_button")
                    ) {
                        Icon(imageVector = Icons.Rounded.DocumentScanner, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(
                                if (isBengaliUi) R.string.scan_first_bn else R.string.scan_first_en
                            )
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items = scans, key = { it.id }) { record ->
                    SavedScanCard(
                        record = record,
                        isBengaliUi = isBengaliUi,
                        onOpen = { onOpenScan(record) },
                        onCopy = {
                            val readable = FigureDocumentParser.toPlainReadableText(record.extractedText, isBengaliUi)
                            copyTextToClipboard(context, record.title, readable)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onShowMessage(copiedMsg)
                        },
                        onDelete = { onDeleteScan(record.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedScanCard(
    record: ScanRecord,
    isBengaliUi: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val parsedMode = OcrMode.fromStored(record.mode)
    val sourceCount = com.example.data.local.NoteWorkspaceCodec.parseSourcePaths(
        record.sourcePathsData,
        record.imagePath
    ).count { File(it).exists() }
    val figureCount = FigureDocumentParser.extractFigureIds(record.extractedText).size
    val outputCount = com.example.data.local.NoteWorkspaceCodec.parseOutputs(record.outputsData).size
    val metaExtras = buildList {
        if (sourceCount > 0) add(if (isBengaliUi) "$sourceCount সোর্স" else "$sourceCount src")
        if (figureCount > 0) add(if (isBengaliUi) "$figureCount চিত্র" else "$figureCount fig")
        if (outputCount > 0) add(if (isBengaliUi) "$outputCount আউটপুট" else "$outputCount out")
    }.joinToString(" • ")
    val timeAgo = DateUtils.getRelativeTimeSpanString(
        record.createdAt,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS
    ).toString()

    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_card_${record.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val imgFile = record.imagePath?.let { File(it) }
                if (imgFile != null && imgFile.exists()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        AsyncImage(
                            model = imgFile,
                            contentDescription = record.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = NotoBengaliFontFamily
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append(
                                when (parsedMode) {
                                    OcrMode.OFFLINE_BENGALI_MIXED -> if (isBengaliUi) "বাংলা+EN" else "BN+EN"
                                    OcrMode.OFFLINE_BENGALI -> if (isBengaliUi) "বাংলা" else "Bangla"
                                    OcrMode.OFFLINE_ENGLISH -> if (isBengaliUi) "ইংরেজি" else "English"
                                }
                            )
                            if (metaExtras.isNotEmpty()) {
                                append(" • ")
                                append(metaExtras)
                            }
                            append(" • ")
                            append(timeAgo)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("history_copy_button_${record.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.copy_all_bn else R.string.copy_all_en
                        ),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("history_delete_button_${record.id}")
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

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            Text(
                text = FigureDocumentParser.toPlainReadableText(record.extractedText, isBengaliUi),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = NotoBengaliFontFamily
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
