package com.luc4n3x.levyra.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.luc4n3x.levyra.domain.LyricLine
import com.luc4n3x.levyra.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_LYRICS_SHARE_LINES = 5

internal enum class LyricsCardBackground(val label: String) {
    Artwork("Artwork"),
    Color("Color"),
    Dark("Dark"),
    Light("Light")
}

internal enum class LyricsCardShape(val label: String, val exportW: Int, val exportH: Int) {
    Story("Story 9:16", 1080, 1920),
    Square("Square 1:1", 1080, 1080),
    Wide("Wide 16:9", 1920, 1080);

    val aspectRatio: Float get() = exportW.toFloat() / exportH.toFloat()
}

internal enum class LyricsCardTextSize(val label: String, val scale: Float) {
    Small("Small", 0.84f),
    Auto("Auto", 1.0f),
    Large("Large", 1.2f)
}

internal enum class LyricsCardAlign(val label: String) {
    Start("Start"),
    Center("Center")
}

/**
 * Mornye-inspired Lyrics Share Card sheet:
 * 1) Pick up to 5 lines from the current song's lyrics
 * 2) Customize Background (Artwork / Color / Dark / Light), Shape (Story / Square / Wide),
 *    Text Size, and Alignment, then Share or Save a crisp 1080p+ PNG!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsShareSheet(
    track: Track,
    lyrics: List<LyricLine>,
    positionMs: Long,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    val selectableLines = remember(lyrics) {
        lyrics
            .filter { !it.isInstrumental && !it.isMetadata && it.text.isNotBlank() }
            .map { it.text.trim() }
    }

    val selectedIndices = remember(track.id, selectableLines) {
        mutableStateListOf<Int>().apply {
            if (selectableLines.isNotEmpty()) {
                val activeIdx = lyrics
                    .filter { !it.isInstrumental && !it.isMetadata && it.text.isNotBlank() }
                    .indexOfLast { it.startMs <= positionMs }
                    .coerceAtLeast(0)
                add(activeIdx)
                if (activeIdx + 1 < selectableLines.size) add(activeIdx + 1)
            }
        }
    }

    var stepCustomize by remember(track.id) { mutableStateOf(false) }
    var background by remember { mutableStateOf(LyricsCardBackground.Artwork) }
    var shape by remember { mutableStateOf(LyricsCardShape.Story) }
    var textSize by remember { mutableStateOf(LyricsCardTextSize.Auto) }
    var align by remember { mutableStateOf(LyricsCardAlign.Start) }
    var mysterySong by remember { mutableStateOf(false) }

    var artwork by remember(track.id) { mutableStateOf<Bitmap?>(null) }
    var colors by remember(track.id) { mutableStateOf<StoryShareColors?>(null) }
    var preview by remember(track.id) { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(track.id) {
        val loaded = runCatching { StoryShareCard.loadArtwork(context, track) }.getOrNull()
        artwork = loaded
        colors = withContext(Dispatchers.Default) { StoryShareCard.colors(track, loaded) }
    }

    val chosenLines = selectedIndices.sorted().mapNotNull { selectableLines.getOrNull(it) }

    LaunchedEffect(stepCustomize, chosenLines, background, shape, textSize, align, mysterySong, artwork, colors) {
        if (!stepCustomize || chosenLines.isEmpty()) return@LaunchedEffect
        val palette = colors ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) {
            LyricsCardRenderer.render(
                title = track.title,
                artist = track.artist,
                lines = chosenLines,
                artwork = artwork,
                colors = palette,
                background = background,
                shape = shape,
                textSize = textSize,
                align = align,
                mysterySong = mysterySong,
                maxWidthPx = 640
            )
        }
    }

    fun exportAndRun(action: suspend (Bitmap) -> Unit) {
        val palette = colors ?: return
        if (busy || chosenLines.isEmpty()) return
        busy = true
        statusText = null
        scope.launch {
            val full = withContext(Dispatchers.Default) {
                LyricsCardRenderer.render(
                    title = track.title,
                    artist = track.artist,
                    lines = chosenLines,
                    artwork = artwork,
                    colors = palette,
                    background = background,
                    shape = shape,
                    textSize = textSize,
                    align = align,
                    mysterySong = mysterySong,
                    maxWidthPx = shape.exportW
                )
            }
            try {
                action(full)
            } finally {
                full.recycle()
                busy = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF12131A),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (stepCustomize) {
                        IconButton(onClick = { stepCustomize = false }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    } else {
                        Icon(
                            Icons.Rounded.FormatQuote,
                            contentDescription = null,
                            tint = Color(0xFF22D3EE),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Column {
                        Text(
                            text = if (stepCustomize) "Style Lyrics Card" else "Select Lyrics",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (stepCustomize) "${track.title} · ${track.artist}"
                            else "Choose up to $MAX_LYRICS_SHARE_LINES lines (${selectedIndices.size}/$MAX_LYRICS_SHARE_LINES)",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (selectableLines.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No lyrics loaded for this track yet. Open Lyrics first to load them.",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp
                    )
                }
            } else if (!stepCustomize) {
                // Step 1: Select lines
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(selectableLines) { index, line ->
                        val isSelected = index in selectedIndices
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (isSelected) {
                                        selectedIndices.remove(index)
                                    } else if (selectedIndices.size < MAX_LYRICS_SHARE_LINES) {
                                        selectedIndices.add(index)
                                    }
                                },
                            color = if (isSelected) Color(0xFF22D3EE).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) Color(0xFF22D3EE).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.07f)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = line,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.78f),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 15.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Spacer(Modifier.width(10.dp))
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF22D3EE),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { stepCustomize = true },
                    enabled = selectedIndices.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF22D3EE),
                        contentColor = Color(0xFF0A0D12)
                    )
                ) {
                    Text("Customize Card (${selectedIndices.size})", fontWeight = FontWeight.Bold)
                }
            } else {
                // Step 2: Live preview + Mornye customization controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = preview
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Lyrics card preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .heightIn(max = 350.dp)
                                    .aspectRatio(shape.aspectRatio)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                        } else {
                            CircularProgressIndicator(color = Color(0xFF22D3EE))
                        }
                    }

                    // Background chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LyricsCardBackground.entries.forEach { bg ->
                            FilterChip(
                                selected = background == bg,
                                onClick = { background = bg },
                                label = { Text(bg.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                    selectedLabelColor = Color(0xFF67E8F9)
                                )
                            )
                        }
                    }

                    // Shape chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LyricsCardShape.entries.forEach { sh ->
                            FilterChip(
                                selected = shape == sh,
                                onClick = { shape = sh },
                                label = { Text(sh.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                    selectedLabelColor = Color(0xFF67E8F9)
                                )
                            )
                        }
                    }

                    // Size & Align chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LyricsCardTextSize.entries.forEach { sz ->
                            FilterChip(
                                selected = textSize == sz,
                                onClick = { textSize = sz },
                                label = { Text(sz.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                    selectedLabelColor = Color(0xFF67E8F9)
                                )
                            )
                        }
                        LyricsCardAlign.entries.forEach { al ->
                            FilterChip(
                                selected = align == al,
                                onClick = { align = al },
                                label = { Text(al.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                    selectedLabelColor = Color(0xFF67E8F9)
                                )
                            )
                        }
                        FilterChip(
                            selected = mysterySong,
                            onClick = { mysterySong = !mysterySong },
                            label = { Text("Mystery Song") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                selectedLabelColor = Color(0xFF67E8F9)
                            )
                        )
                    }

                    statusText?.let { msg ->
                        Text(msg, color = Color(0xFF67E8F9), fontSize = 13.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                exportAndRun { bmp ->
                                    val ok = StoryShareCard.saveToGallery(context, bmp)
                                    statusText = if (ok) "Saved to Pictures/RadioComp" else "Could not save image"
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Save", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                exportAndRun { bmp ->
                                    val uri = StoryShareCard.export(context, bmp)
                                    if (uri != null) {
                                        val shareText = if (mysterySong) "Guess the song" else "${track.title} — ${track.artist}"
                                        val intent = StoryShareCard.shareIntent(uri, shareText)
                                        withContext(Dispatchers.Main) {
                                            context.startActivity(Intent.createChooser(intent, "Share Lyrics"))
                                        }
                                    } else {
                                        statusText = "Could not export image"
                                    }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF0A0D12)
                            )
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private object LyricsCardRenderer {
    fun render(
        title: String,
        artist: String,
        lines: List<String>,
        artwork: Bitmap?,
        colors: StoryShareColors,
        background: LyricsCardBackground,
        shape: LyricsCardShape,
        textSize: LyricsCardTextSize,
        align: LyricsCardAlign,
        mysterySong: Boolean = false,
        maxWidthPx: Int
    ): Bitmap {
        val scale = maxWidthPx.toFloat() / shape.exportW.toFloat()
        val outW = maxWidthPx.coerceAtLeast(240)
        val outH = (shape.exportH * scale).roundToInt().coerceAtLeast(240)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)

        val w = shape.exportW.toFloat()
        val h = shape.exportH.toFloat()
        val isLight = background == LyricsCardBackground.Light
        val primaryTextColor = if (isLight) AndroidColor.rgb(20, 22, 28) else AndroidColor.WHITE
        val secondaryTextColor = if (isLight) AndroidColor.argb(175, 20, 22, 28) else AndroidColor.argb(195, 255, 255, 255)
        val effectiveArtwork = artwork.takeUnless { mysterySong }

        // 1. Background
        when (background) {
            LyricsCardBackground.Artwork -> {
                if (effectiveArtwork != null) {
                    val blurred = fastBlur(effectiveArtwork)
                    drawCenterCrop(canvas, blurred, w, h)
                    blurred.recycle()
                    val scrim = Paint().apply {
                        shader = LinearGradient(
                            0f, 0f, 0f, h,
                            intArrayOf(
                                ColorUtils.setAlphaComponent(colors.deep, 170),
                                ColorUtils.setAlphaComponent(colors.ink, 210)
                            ),
                            null,
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, w, h, scrim)
                } else {
                    drawColorGradient(canvas, w, h, colors.start, colors.ink)
                }
            }
            LyricsCardBackground.Color -> drawColorGradient(canvas, w, h, colors.start, colors.deep)
            LyricsCardBackground.Dark -> drawColorGradient(canvas, w, h, AndroidColor.rgb(22, 24, 34), AndroidColor.rgb(10, 11, 16))
            LyricsCardBackground.Light -> drawColorGradient(canvas, w, h, AndroidColor.rgb(248, 246, 241), AndroidColor.rgb(233, 229, 220))
        }

        val pad = if (shape == LyricsCardShape.Wide) 110f else 88f
        val contentW = (w - pad * 2f).roundToInt().coerceAtLeast(120)

        // 2. Top Track Header (cover + title + artist, or Mystery Song badge)
        val artSize = if (shape == LyricsCardShape.Story) 136f else 116f
        val headerY = pad
        if (mysterySong) {
            val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) AndroidColor.argb(24, 20, 22, 28) else AndroidColor.argb(42, 255, 255, 255)
            }
            val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = if (isLight) AndroidColor.argb(55, 20, 22, 28) else AndroidColor.argb(85, 255, 255, 255)
            }
            val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryTextColor
                this.textSize = 30f
                letterSpacing = 0.14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val label = "?  MYSTERY SONG"
            val labelW = labelPaint.measureText(label)
            val pillRect = RectF(pad, headerY + 12f, pad + labelW + 56f, headerY + 86f)
            canvas.drawRoundRect(pillRect, 37f, 37f, pillFill)
            canvas.drawRoundRect(pillRect, 37f, 37f, pillBorder)
            val fm = labelPaint.fontMetrics
            val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, pillRect.left + 28f, baseline, labelPaint)
        } else {
            val artRect = RectF(pad, headerY, pad + artSize, headerY + artSize)
            if (effectiveArtwork != null) {
                val save = canvas.save()
                val clipPath = Path().apply { addRoundRect(artRect, 24f, 24f, Path.Direction.CW) }
                canvas.clipPath(clipPath)
                canvas.drawBitmap(effectiveArtwork, null, artRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restoreToCount(save)
            } else {
                val placeholder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.accent }
                canvas.drawRoundRect(artRect, 24f, 24f, placeholder)
            }

            val metaX = pad + artSize + 28f
            val metaMaxW = (w - pad - metaX).roundToInt().coerceAtLeast(100)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryTextColor
                this.textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondaryTextColor
                this.textSize = 32f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, metaMaxW)
                .setMaxLines(1)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            val artistLayout = StaticLayout.Builder.obtain(artist, 0, artist.length, artistPaint, metaMaxW)
                .setMaxLines(1)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            val metaTotalH = titleLayout.height + 8f + artistLayout.height
            val metaY = headerY + (artSize - metaTotalH) / 2f
            canvas.save()
            canvas.translate(metaX, metaY)
            titleLayout.draw(canvas)
            canvas.translate(0f, titleLayout.height + 8f)
            artistLayout.draw(canvas)
            canvas.restore()
        }

        // 3. Lyrics quote body (vertically centered in middle area)
        val totalChars = lines.sumOf { it.length }
        val baseFont = when {
            shape == LyricsCardShape.Wide -> when {
                totalChars > 180 -> 46f
                totalChars > 100 -> 54f
                else -> 64f
            }
            shape == LyricsCardShape.Square -> when {
                totalChars > 180 -> 44f
                totalChars > 100 -> 52f
                else -> 62f
            }
            else -> when {
                totalChars > 220 -> 54f
                totalChars > 120 -> 64f
                else -> 76f
            }
        } * textSize.scale

        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            this.textSize = baseFont
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (!isLight) setShadowLayer(12f, 0f, 4f, AndroidColor.argb(90, 0, 0, 0))
        }
        val layoutAlign = if (align == LyricsCardAlign.Center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        val lineGap = baseFont * 0.42f
        val layouts = lines.map { text ->
            StaticLayout.Builder.obtain(text, 0, text.length, lyricPaint, contentW)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, 1.15f)
                .build()
        }
        val bodyH = layouts.sumOf { it.height } + (layouts.size - 1).coerceAtLeast(0) * lineGap
        val topBound = headerY + artSize + 64f
        val bottomBound = h - pad - 56f
        val startY = topBound + ((bottomBound - topBound - bodyH) / 2f).coerceAtLeast(0f)

        var y = startY
        layouts.forEach { layout ->
            canvas.save()
            canvas.translate(pad, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + lineGap
        }

        // 4. Subtle footer brand
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(primaryTextColor, 130)
            this.textSize = 26f
            letterSpacing = 0.24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = if (align == LyricsCardAlign.Center) Paint.Align.CENTER else Paint.Align.LEFT
        }
        val brandX = if (align == LyricsCardAlign.Center) w / 2f else pad
        canvas.drawText("RADIOCOMP", brandX, h - pad * 0.65f, brandPaint)

        return bmp
    }

    private fun drawColorGradient(canvas: Canvas, w: Float, h: Float, startColor: Int, endColor: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w, h, startColor, endColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun drawCenterCrop(canvas: Canvas, bitmap: Bitmap, targetW: Float, targetH: Float) {
        val scale = max(targetW / bitmap.width, targetH / bitmap.height)
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = (targetW - drawW) / 2f
        val top = (targetH - drawH) / 2f
        canvas.drawBitmap(
            bitmap,
            Rect(0, 0, bitmap.width, bitmap.height),
            RectF(left, top, left + drawW, top + drawH),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
    }

    private fun fastBlur(source: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(source, 36, 36, true)
        return Bitmap.createScaledBitmap(small, 220, 220, true).also { small.recycle() }
    }
}
