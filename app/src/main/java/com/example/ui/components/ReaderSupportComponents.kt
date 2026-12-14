package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.preferences.ReaderColorTheme
import com.example.data.preferences.ReaderFontStyle
import com.example.ui.theme.NotoBengaliFontFamily
import com.example.ui.theme.NotoSerifBengaliFontFamily
import java.io.File

data class ReaderPalette(
    val theme: ReaderColorTheme,
    val labelBn: String,
    val labelEn: String,
    val paperColor: Color,
    val inkColor: Color,
    val headerBgColor: Color,
    val mutedInkColor: Color,
    val borderColor: Color,
    val accentColor: Color
)

@Composable
fun rememberReaderPalette(theme: ReaderColorTheme): ReaderPalette {
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val primary = MaterialTheme.colorScheme.primary

    return remember(theme, surface, onSurface, surfaceContainer, onSurfaceVariant, outlineVariant, primary) {
        paletteForTheme(
            theme = theme,
            defaultSurface = surface,
            defaultOnSurface = onSurface,
            defaultHeaderBg = surfaceContainer.copy(alpha = 0.65f),
            defaultMutedInk = onSurfaceVariant,
            defaultBorder = outlineVariant,
            defaultAccent = primary
        )
    }
}

fun paletteForTheme(
    theme: ReaderColorTheme,
    defaultSurface: Color = Color(0xFFFAF7F2),
    defaultOnSurface: Color = Color(0xFF181C20),
    defaultHeaderBg: Color = Color(0xFFF2ECE1),
    defaultMutedInk: Color = Color(0xFF51606A),
    defaultBorder: Color = Color(0xFFE3DACB),
    defaultAccent: Color = Color(0xFF0F293A)
): ReaderPalette = when (theme) {
    ReaderColorTheme.PAPER -> ReaderPalette(
        theme = ReaderColorTheme.PAPER,
        labelBn = "স্বাভাবিক",
        labelEn = "Default",
        paperColor = defaultSurface,
        inkColor = defaultOnSurface,
        headerBgColor = defaultHeaderBg,
        mutedInkColor = defaultMutedInk,
        borderColor = defaultBorder,
        accentColor = defaultAccent
    )
    ReaderColorTheme.SEPIA -> ReaderPalette(
        theme = ReaderColorTheme.SEPIA,
        labelBn = "সেপিয়া",
        labelEn = "Sepia",
        paperColor = Color(0xFFF6EEDB),
        inkColor = Color(0xFF2B2016),
        headerBgColor = Color(0xFFEDE2C9),
        mutedInkColor = Color(0xFF6B5742),
        borderColor = Color(0xFFD5C5A6),
        accentColor = Color(0xFF8C4A0B)
    )
    ReaderColorTheme.NIGHT -> ReaderPalette(
        theme = ReaderColorTheme.NIGHT,
        labelBn = "ডার্ক",
        labelEn = "Night",
        paperColor = Color(0xFF12171E),
        inkColor = Color(0xFFEDF2F7),
        headerBgColor = Color(0xFF1A212B),
        mutedInkColor = Color(0xFFA2B3C4),
        borderColor = Color(0xFF2D3948),
        accentColor = Color(0xFF7CC4FA)
    )
    ReaderColorTheme.HIGH_CONTRAST -> ReaderPalette(
        theme = ReaderColorTheme.HIGH_CONTRAST,
        labelBn = "উচ্চ কনট্রাস্ট",
        labelEn = "High Contrast",
        paperColor = Color(0xFFFFFFFF),
        inkColor = Color(0xFF000000),
        headerBgColor = Color(0xFFF3F4F6),
        mutedInkColor = Color(0xFF222222),
        borderColor = Color(0xFF1F2937),
        accentColor = Color(0xFF003B73)
    )
    ReaderColorTheme.AMBER_DARK -> ReaderPalette(
        theme = ReaderColorTheme.AMBER_DARK,
        labelBn = "হলুদ-কালো (বর্ণান্ধ বান্ধব)",
        labelEn = "Amber (Colorblind Safe)",
        paperColor = Color(0xFF101216),
        inkColor = Color(0xFFFFE066),
        headerBgColor = Color(0xFF191D24),
        mutedInkColor = Color(0xFFE5C758),
        borderColor = Color(0xFF474D59),
        accentColor = Color(0xFFFFEA8A)
    )
    ReaderColorTheme.COOL_MINT -> ReaderPalette(
        theme = ReaderColorTheme.COOL_MINT,
        labelBn = "নীল-মিন্ট",
        labelEn = "Ocean Mint",
        paperColor = Color(0xFFEAF4F4),
        inkColor = Color(0xFF092A47),
        headerBgColor = Color(0xFFDCEBEB),
        mutedInkColor = Color(0xFF335B7A),
        borderColor = Color(0xFFB3CECE),
        accentColor = Color(0xFF0C4A82)
    )
}

fun readerFontFamily(style: ReaderFontStyle): FontFamily = when (style) {
    ReaderFontStyle.BOOK_SERIF -> NotoSerifBengaliFontFamily
    ReaderFontStyle.CLEAN_SANS -> NotoBengaliFontFamily
}

/**
 * Formats extracted book text into clean, standard editorial hierarchy without changing a single character:
 * - Short opening heading line (followed by paragraph break) is subtly emphasized.
 * - Multi-page separator lines ("--- পাতা ২ ---" / "--- Page 2 ---") render as clean section dividers.
 */
fun buildEditorialOutputAnnotatedString(
    text: String,
    baseFontSizeSp: Float,
    accentColor: Color,
    mutedColor: Color
): AnnotatedString = buildAnnotatedString {
    append(text)
    if (text.isBlank()) return@buildAnnotatedString

    val firstNewline = text.indexOf('\n')
    if (firstNewline > 0) {
        val firstLine = text.substring(0, firstNewline).trim()
        val afterFirst = text.substring(firstNewline)
        val hasParagraphGapAfterTitle = afterFirst.startsWith("\n\n")
        val looksLikeTitle = firstLine.length in 3..58 &&
            !firstLine.endsWith("\u0964") &&
            !firstLine.endsWith(".") &&
            !firstLine.endsWith("?") &&
            !firstLine.endsWith("!") &&
            !firstLine.endsWith(",") &&
            hasParagraphGapAfterTitle

        if (looksLikeTitle) {
            addStyle(
                style = SpanStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = (baseFontSizeSp + 3f).sp,
                    letterSpacing = 0.1.sp
                ),
                start = 0,
                end = firstNewline
            )
        }
    }

    // Highlight chapter/section headings and notice banners
    val sectionHeadingRegex = Regex(
        "^(?:অধ্যায়|অধ্যায়|পরিচ্ছেদ|অনুশীলনী|শব্দার্থ|সারমর্ম|মূলভাব|কবি\\s*পরিচিতি|লেখক\\s*পরিচিতি|বিজ্ঞপ্তি|Chapter|Unit|Lesson|Exercise|Glossary|Summary|NOTICE)[^\\n]{0,50}$",
        setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
    )
    sectionHeadingRegex.findAll(text).forEach { match ->
        if (match.range.first > 0) {
            addStyle(
                style = SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                ),
                start = match.range.first,
                end = match.range.last + 1
            )
        }
    }

    // Highlight structured study, science, letter, and Q&A prefix labels (e.g. "প্রশ্ন:", "সংজ্ঞা:", "সূত্র:", "বিষয়:")
    val structuredLabelRegex = Regex(
        "^(?:প্রশ্ন|প্রঃ|প্র\\.|উত্তর|উঃ|উ\\.|সমাধান|সৃজনশীল\\s*প্রশ্ন|উদ্দীপক|সংজ্ঞা|সূত্র|মূলসূত্র|উপপাদ্য|প্রমাণ|দেওয়া\\s*আছে|দেওয়া\\s*আছে|মনে\\s*করি|উদাহরণ|ব্যাখ্যা|সিদ্ধান্ত|ফলাফল|পর্যবেক্ষণ|বি\\.\\s*দ্র\\.|বিশেষ\\s*দ্রষ্টব্য|নোট|লক্ষণীয়|লক্ষণীয়|সতর্কতা|বিষয়|বিষয়|তারিখ|বরাবর|সংযুক্তি|অনুলিপি|Question|Q\\.|Ans\\.|Answer|Solution|Definition|Formula|Theorem|Proof|Example|Explanation|Observation|Result|Conclusion|Note|Tip|Subject|Date)\\s*[0-9\u09E6-\u09EF]*\\s*[:ঃ.\\-–]*",
        setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
    )
    structuredLabelRegex.findAll(text).forEach { match ->
        addStyle(
            style = SpanStyle(
                color = accentColor,
                fontWeight = FontWeight.SemiBold
            ),
            start = match.range.first,
            end = match.range.last + 1
        )
    }

    val pageMarkerRegex = Regex("^--- (?:পাতা|Page) \\d+ ---$", RegexOption.MULTILINE)
    pageMarkerRegex.findAll(text).forEach { match ->
        addStyle(
            style = SpanStyle(
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = (baseFontSizeSp - 2.5f).coerceAtLeast(12f).sp,
                letterSpacing = 0.6.sp
            ),
            start = match.range.first,
            end = match.range.last + 1
        )
    }

    // Subtle emphasis on author byline / quote attribution
    val authorLineRegex = Regex("^(?:লেখক|কবি|মুহম্মদ|ড\\.|অধ্যাপক|—\\s*[\u0980-\u09FFA-Za-z])[^\\n]{2,45}$", RegexOption.MULTILINE)
    authorLineRegex.findAll(text).forEach { match ->
        addStyle(
            style = SpanStyle(
                color = mutedColor,
                fontWeight = FontWeight.Medium
            ),
            start = match.range.first,
            end = match.range.last + 1
        )
    }
}

@Composable
fun ReaderAppearancePanel(
    selectedTheme: ReaderColorTheme,
    selectedFontStyle: ReaderFontStyle,
    isBengaliUi: Boolean,
    onSelectTheme: (ReaderColorTheme) -> Unit,
    onSelectFontStyle: (ReaderFontStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val activePalette = rememberReaderPalette(selectedTheme)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.reader_palette_label_bn else R.string.reader_palette_label_en
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isBengaliUi) activePalette.labelBn else activePalette.labelEn,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReaderColorTheme.entries.forEach { theme ->
                    val palette = rememberReaderPalette(theme)
                    val selected = theme == selectedTheme
                    val cd = if (isBengaliUi) palette.labelBn else palette.labelEn

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else palette.borderColor,
                                shape = CircleShape
                            )
                            .background(palette.paperColor)
                            .clickable { onSelectTheme(theme) }
                            .semantics { contentDescription = cd }
                            .testTag("reader_theme_${theme.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBengaliUi) "অ" else "A",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = NotoSerifBengaliFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = palette.inkColor
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.font_style_label_bn else R.string.font_style_label_en
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontStyleOptionPill(
                        label = stringResource(
                            if (isBengaliUi) R.string.font_serif_bn else R.string.font_serif_en
                        ),
                        fontFamily = NotoSerifBengaliFontFamily,
                        selected = selectedFontStyle == ReaderFontStyle.BOOK_SERIF,
                        onClick = { onSelectFontStyle(ReaderFontStyle.BOOK_SERIF) },
                        modifier = Modifier.testTag("font_style_serif_chip")
                    )
                    FontStyleOptionPill(
                        label = stringResource(
                            if (isBengaliUi) R.string.font_sans_bn else R.string.font_sans_en
                        ),
                        fontFamily = NotoBengaliFontFamily,
                        selected = selectedFontStyle == ReaderFontStyle.CLEAN_SANS,
                        onClick = { onSelectFontStyle(ReaderFontStyle.CLEAN_SANS) },
                        modifier = Modifier.testTag("font_style_sans_chip")
                    )
                }
            }
        }
    }
}

@Composable
private fun FontStyleOptionPill(
    label: String,
    fontFamily: FontFamily,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.75.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.height(34.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = fontFamily),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ProofImageViewerCard(
    imagePath: String,
    title: String,
    isBengaliUi: Boolean,
    modifier: Modifier = Modifier
) {
    val file = remember(imagePath) { File(imagePath) }
    if (!file.exists()) return

    var scale by remember(imagePath) { mutableFloatStateOf(1f) }
    var offset by remember(imagePath) { mutableStateOf(Offset.Zero) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color(0xFF0E1318),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141B22))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBengaliUi) "মূল পাতার ছবি (জুম করে মিলিয়ে দেখুন)" else "Original Page (Pinch or tap to zoom)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = {
                        if (scale > 1.15f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.1f
                        }
                    },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (scale > 1.15f) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (scale > 1.15f) "1x" else "2x",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                    .pointerInput(imagePath) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1.02f) {
                                Offset(
                                    x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                    y = (offset.y + pan.y).coerceIn(-600f, 600f)
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = file,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
            }
        }
    }
}

@Composable
fun OfflineExportDialog(
    isBengaliUi: Boolean,
    onDismiss: () -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onSaveTxt: () -> Unit,
    onShareTxt: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isBengaliUi) R.string.export_title_bn else R.string.export_title_en
                ),
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportActionRow(
                    icon = Icons.Rounded.PictureAsPdf,
                    label = stringResource(if (isBengaliUi) R.string.save_pdf_bn else R.string.save_pdf_en),
                    onClick = {
                        onDismiss()
                        onSavePdf()
                    },
                    modifier = Modifier.testTag("export_save_pdf_button")
                )
                ExportActionRow(
                    icon = Icons.Rounded.Share,
                    label = stringResource(if (isBengaliUi) R.string.share_pdf_bn else R.string.share_pdf_en),
                    onClick = {
                        onDismiss()
                        onSharePdf()
                    },
                    modifier = Modifier.testTag("export_share_pdf_button")
                )
                ExportActionRow(
                    icon = Icons.Rounded.Download,
                    label = stringResource(if (isBengaliUi) R.string.save_txt_bn else R.string.save_txt_en),
                    onClick = {
                        onDismiss()
                        onSaveTxt()
                    },
                    modifier = Modifier.testTag("export_save_txt_button")
                )
                ExportActionRow(
                    icon = Icons.Rounded.Description,
                    label = stringResource(if (isBengaliUi) R.string.share_txt_bn else R.string.share_txt_en),
                    onClick = {
                        onDismiss()
                        onShareTxt()
                    },
                    modifier = Modifier.testTag("export_share_txt_button")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en))
            }
        }
    )
}

@Composable
fun AddPageSourceDialog(
    isBengaliUi: Boolean,
    onDismiss: () -> Unit,
    onUseCamera: () -> Unit,
    onUseGallery: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isBengaliUi) R.string.add_page_title_bn else R.string.add_page_title_en
                ),
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportActionRow(
                    icon = Icons.Rounded.CameraAlt,
                    label = stringResource(if (isBengaliUi) R.string.add_via_camera_bn else R.string.add_via_camera_en),
                    onClick = {
                        onDismiss()
                        onUseCamera()
                    },
                    modifier = Modifier.testTag("add_page_camera_button")
                )
                ExportActionRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = stringResource(if (isBengaliUi) R.string.add_via_gallery_bn else R.string.add_via_gallery_en),
                    onClick = {
                        onDismiss()
                        onUseGallery()
                    },
                    modifier = Modifier.testTag("add_page_gallery_button")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en))
            }
        }
    )
}

@Composable
private fun ExportActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
