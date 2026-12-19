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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.InlineFigureRef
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

    // Highlight chapter/section headings, syllabus, recipe, essay, bibliography, legal, bill, and notice banners
    val sectionHeadingRegex = Regex(
        "^(?:অধ্যায়|অধ্যায়|পরিচ্ছেদ|অনুশীলনী|শব্দার্থ|সারমর্ম|মূলভাব|কবি\\s*পরিচিতি|লেখক\\s*পরিচিতি|বিজ্ঞপ্তি|সিলেবাস|পাঠ্যক্রম|নম্বর\\s*বণ্টন|মান\\s*বণ্টন|ক্যাশ\\s*মেমো|উপকরণ|প্রণালি|প্রণালী|প্রস্তুত\\s*প্রণালি|প্রস্তুত\\s*প্রণালী|কার্যপদ্ধতি|ভূমিকা|মূল\\s*বক্তব্য|কারণ|প্রতিকার|উপকারিতা|অপকারিতা|উপসংহার|গ্রন্থপঞ্জি|তথ্যসূত্র|পরিশিষ্ট|জীবনবৃত্তান্ত|বায়োডাটা|বায়োডাটা|শর্তাবলি|শর্তাবলী|চুক্তিপত্র|হলফনামা|Chapter|Unit|Lesson|Exercise|Glossary|Summary|Syllabus|Curriculum|Ingredients|Method|Procedure|Invoice|Receipt|NOTICE|Introduction|Conclusion|Bibliography|References|Appendix|Curriculum\\s+Vitae|Resume|Terms\\s+and\\s+Conditions)[^\\n]{0,50}$",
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

    // Highlight structured study, science, grammar, math step, letter, email, CV, religious, legal, bill, callout box, and Q&A prefix labels
    val structuredLabelRegex = Regex(
        "^(?:প্রশ্ন|প্রঃ|প্র\\.|উত্তর|উঃ|উ\\.|সমাধান|সৃজনশীল\\s*প্রশ্ন|উদ্দীপক|সংজ্ঞা|সূত্র|মূলসূত্র|উপপাদ্য|প্রমাণ|দেওয়া\\s*আছে|দেওয়া\\s*আছে|মনে\\s*করি|আমরা\\s*জানি|অতএব|সুতরাং|বা,|∴|∵|প্রমাণিত|গঠন|ব্যতিক্রম|সন্ধি|সমাস|কারক|বিভক্তি|বাগধারা|উদাহরণ|ব্যাখ্যা|সিদ্ধান্ত|ফলাফল|পর্যবেক্ষণ|বি\\.\\s*দ্র\\.|বিশেষ\\s*দ্রষ্টব্য|নোট|লক্ষণীয়|লক্ষণীয়|সতর্কতা|জানা\\s*আছে\\s*কি|জেনে\\s*রাখো|জেনে\\s*রাখ|মনে\\s*রেখো|দলীয়\\s*কাজ|দলীয়\\s*কাজ|নিজে\\s*করো|বিশেষ\\s*তথ্য|বিষয়|বিষয়|তারিখ|বরাবর|সংযুক্তি|অনুলিপি|বিল\\s*নং|মোট\\s*টাকা|সর্বমোট|পরিশোধিত|বাকি|অর্থ|তাৎপর্য|অনুবাদ|সূরা|আয়াত|আয়াত|হাদিস|শ্লোক|ধারা|অনুচ্ছেদ|সাক্ষী|জন্ম\\s*তারিখ|শিক্ষাগত\\s*যোগ্যতা|অভিজ্ঞতা|দক্ষতা|ঠিকানা|মোবাইল|ইমেইল|স্বাক্ষর|ধুয়া|ধুয়া|কোরাস|মুখড়া|মুখড়া|অন্তরা|Question|Q\\.|Ans\\.|Answer|Solution|Definition|Formula|Theorem|Proof|Structure|Rule|Exception|Active|Passive|Direct|Indirect|Example|Explanation|Observation|Result|Conclusion|Note|Tip|Did\\s+You\\s+Know|Key\\s+Idea|Fact\\s+File|Try\\s+It|Subject|Date|From|To|Cc|Bcc|Meaning|Translation|Clause|Article|Witness|Education|Experience|Skills|Address|Mobile|Email|Signature|Chorus|Verse|Subtotal|Grand\\s+Total|Paid|Due|L\\.?H\\.?S\\.?|R\\.?H\\.?S\\.?|Hence\\s+proved|Proved)\\s*[0-9\u09E6-\u09EF]*\\s*[?:ঃ.\\-–=]*",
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

    // Highlight MCQ / creative sub-question option markers ("ক.", "(খ)", "a.", "(b)")
    val mcqMarkerRegex = Regex(
        "^(?:[কখগঘঙচ]\\s*[).।:]|\\([কখগঘঙচa-dA-D]\\)|[a-dA-D]\\s*[).])(?=\\s)",
        RegexOption.MULTILINE
    )
    mcqMarkerRegex.findAll(text).forEach { match ->
        addStyle(
            style = SpanStyle(
                color = accentColor,
                fontWeight = FontWeight.SemiBold
            ),
            start = match.range.first,
            end = match.range.last + 1
        )
    }

    // Highlight board exam & marks badges ("[মান: ১]", "[ঢাকা বোর্ড ২০২৪]", "[Marks: 2]")
    val examBadgeRegex = Regex(
        "\\[[^\\]\\n]{1,40}(?:মান|Marks|বোর্ড|বো\\.|Board)[^\\]\\n]{0,20}\\]",
        RegexOption.IGNORE_CASE
    )
    examBadgeRegex.findAll(text).forEach { match ->
        addStyle(
            style = SpanStyle(
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = (baseFontSizeSp - 1.5f).coerceAtLeast(12f).sp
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = CircleShape,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                0.75.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.height(34.dp)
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (scale > 1.15f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.1f
                            }
                        }
                ) {
                    Surface(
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

@Composable
fun InlineFigureCard(
    figure: InlineFigureRef,
    figureIndex: Int,
    palette: ReaderPalette,
    isBengaliUi: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val file = remember(figure.id, figure.mode) {
        FigureDocumentParser.resolveExistingFile(context, figure)
    } ?: return

    val prefixLabel = stringResource(
        if (isBengaliUi) R.string.figure_label_bn else R.string.figure_label_en
    )
    val figureTitle = if (figure.caption.isNotBlank()) {
        "$prefixLabel $figureIndex: ${figure.caption}"
    } else {
        "$prefixLabel $figureIndex"
    }
    val modeLabel = stringResource(
        when (figure.mode) {
            FigureRenderMode.SKETCH -> if (isBengaliUi) R.string.figure_mode_sketch_bn else R.string.figure_mode_sketch_en
            FigureRenderMode.PHOTO -> if (isBengaliUi) R.string.figure_mode_photo_bn else R.string.figure_mode_photo_en
        }
    )

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = palette.headerBgColor.copy(alpha = 0.36f),
        border = BorderStroke(0.85.dp, palette.borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("inline_figure_card_${figure.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (figure.mode == FigureRenderMode.SKETCH) {
                            Icons.Rounded.AutoFixHigh
                        } else {
                            Icons.Rounded.Image
                        },
                        contentDescription = null,
                        tint = palette.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = figureTitle,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = NotoBengaliFontFamily
                        ),
                        color = palette.accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = palette.paperColor,
                    border = BorderStroke(0.75.dp, palette.borderColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.mutedInkColor
                        )
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = stringResource(
                                if (isBengaliUi) R.string.figure_tap_zoom_bn else R.string.figure_tap_zoom_en
                            ),
                            tint = palette.accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .background(
                        if (figure.mode == FigureRenderMode.SKETCH) palette.paperColor else Color.White
                    )
                    .border(0.6.dp, palette.borderColor.copy(alpha = 0.7f), MaterialTheme.shapes.small)
                    .padding(if (figure.mode == FigureRenderMode.SKETCH) 10.dp else 4.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = file,
                    contentDescription = figureTitle,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (figure.mode == FigureRenderMode.SKETCH) {
                        ColorFilter.tint(palette.inkColor, BlendMode.SrcIn)
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(figure.aspectRatio)
                        .heightIn(min = 96.dp, max = 280.dp)
                )
            }
        }
    }
}

@Composable
fun FigurePreviewDialog(
    figure: InlineFigureRef,
    figureIndex: Int,
    palette: ReaderPalette,
    isBengaliUi: Boolean,
    onToggleMode: (FigureRenderMode) -> Unit,
    onDownloadImage: () -> Unit = {},
    onShareImage: () -> Unit = {},
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(figure.id, figure.mode) {
        FigureDocumentParser.resolveExistingFile(context, figure)
    }
    val hasSketchFile = remember(figure.id) {
        FigureDocumentParser.figureFile(context, figure.id, FigureRenderMode.SKETCH).exists()
    }
    val hasPhotoFile = remember(figure.id) {
        FigureDocumentParser.figureFile(context, figure.id, FigureRenderMode.PHOTO).exists()
    }

    var scale by remember(figure.id, figure.mode) { mutableFloatStateOf(1f) }
    var offset by remember(figure.id, figure.mode) { mutableStateOf(Offset.Zero) }

    val prefixLabel = stringResource(
        if (isBengaliUi) R.string.figure_label_bn else R.string.figure_label_en
    )
    val figureTitle = if (figure.caption.isNotBlank()) {
        "$prefixLabel $figureIndex: ${figure.caption}"
    } else {
        "$prefixLabel $figureIndex"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = figureTitle,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.figure_tap_zoom_bn else R.string.figure_tap_zoom_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (scale > 1.15f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.2f
                                }
                            }
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (scale > 1.15f) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (scale > 1.15f) "1x" else "2x",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                            )
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .padding(horizontal = 14.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            if (figure.mode == FigureRenderMode.SKETCH) palette.paperColor else Color.White
                        )
                        .border(1.dp, palette.borderColor, MaterialTheme.shapes.medium)
                        .pointerInput(figure.id, figure.mode) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = newScale
                                offset = if (newScale > 1.02f) {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-700f, 700f),
                                        y = (offset.y + pan.y).coerceIn(-700f, 700f)
                                    )
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (file != null) {
                        AsyncImage(
                            model = file,
                            contentDescription = figureTitle,
                            contentScale = ContentScale.Fit,
                            colorFilter = if (figure.mode == FigureRenderMode.SKETCH) {
                                ColorFilter.tint(palette.inkColor, BlendMode.SrcIn)
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasSketchFile) {
                            val selected = figure.mode == FigureRenderMode.SKETCH
                            Surface(
                                onClick = { onToggleMode(FigureRenderMode.SKETCH) },
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("figure_mode_sketch_chip")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (isBengaliUi) R.string.figure_mode_sketch_bn else R.string.figure_mode_sketch_en
                                        ),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = NotoBengaliFontFamily),
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        if (hasPhotoFile) {
                            val selected = figure.mode == FigureRenderMode.PHOTO
                            Surface(
                                onClick = { onToggleMode(FigureRenderMode.PHOTO) },
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("figure_mode_photo_chip")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (isBengaliUi) R.string.figure_mode_photo_bn else R.string.figure_mode_photo_en
                                        ),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = NotoBengaliFontFamily),
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRemove,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("figure_remove_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.figure_remove_bn else R.string.figure_remove_en
                            ),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onDownloadImage,
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("figure_download_button")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isBengaliUi) R.string.figure_download_bn else R.string.figure_download_en
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = NotoBengaliFontFamily),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onShareImage,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("figure_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (isBengaliUi) R.string.share_bn else R.string.share_en),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = NotoBengaliFontFamily)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BorderedTableCard(
    rows: List<List<String>>,
    palette: ReaderPalette,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    modifier: Modifier = Modifier
) {
    val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(2) ?: return
    val colWeights = remember(rows, colCount) {
        FloatArray(colCount) { col ->
            val maxLen = rows.maxOfOrNull { row ->
                row.getOrNull(col)?.length ?: 0
            } ?: 6
            when {
                maxLen <= 5 -> 0.58f
                maxLen <= 12 -> 0.88f
                maxLen <= 22 -> 1.15f
                else -> 1.45f
            }
        }
    }
    val cellFontSize = (fontSizeSp - 1.5f).coerceIn(12f, 22f)
    val needsHorizontalScroll = colCount >= 4

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.paperColor,
        border = BorderStroke(1.1.dp, palette.borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("bordered_table_card")
    ) {
        SelectionContainer {
            val tableContent: @Composable (Modifier) -> Unit = { contentModifier ->
                Column(modifier = contentModifier) {
                    rows.forEachIndexed { rowIndex, row ->
                        val isHeader = rowIndex == 0
                        val rowBg = when {
                            isHeader -> palette.headerBgColor
                            rowIndex % 2 == 0 -> palette.headerBgColor.copy(alpha = 0.22f)
                            else -> Color.Transparent
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .background(rowBg)
                        ) {
                            for (colIdx in 0 until colCount) {
                                val cellText = row.getOrNull(colIdx).orEmpty()
                                Box(
                                    modifier = Modifier
                                        .weight(colWeights[colIdx])
                                        .fillMaxHeight()
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = cellText.ifBlank { " " },
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = fontFamily,
                                            fontSize = cellFontSize.sp,
                                            lineHeight = (cellFontSize * 1.45f).sp,
                                            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        color = if (isHeader) palette.accentColor else palette.inkColor
                                    )
                                }
                                if (colIdx < colCount - 1) {
                                    VerticalDivider(
                                        thickness = 0.9.dp,
                                        color = palette.borderColor,
                                        modifier = Modifier.fillMaxHeight()
                                    )
                                }
                            }
                        }
                        if (rowIndex < rows.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.9.dp,
                                color = palette.borderColor
                            )
                        }
                    }
                }
            }

            if (needsHorizontalScroll) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    tableContent(Modifier.width((colCount * 132).dp))
                }
            } else {
                tableContent(Modifier.fillMaxWidth())
            }
        }
    }
}

