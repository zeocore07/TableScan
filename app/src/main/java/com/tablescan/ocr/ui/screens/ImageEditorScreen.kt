package com.tablescan.ocr.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tablescan.ocr.data.ImageFilter
import com.tablescan.ocr.data.NormalizedCropRect
import com.tablescan.ocr.data.PendingImage
import com.tablescan.ocr.i18n.LocalAppStrings
import com.tablescan.ocr.image.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

private enum class DragHandle { NONE, TL, TR, BL, BR, MOVE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditorScreen(
    images: List<PendingImage>,
    initialIndex: Int,
    onUpdateImage: (String, (PendingImage) -> PendingImage) -> Unit,
    onDeleteImage: (String) -> Unit,
    onExtractNow: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    if (images.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var currentIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, images.lastIndex)) }
    if (currentIndex > images.lastIndex) currentIndex = images.lastIndex
    val current = images[currentIndex]

    var baseBitmap by remember(current.id) { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember(current.id) { mutableStateOf(true) }

    LaunchedEffect(current.id) {
        loading = true
        baseBitmap = ImageProcessor.loadOrientedBitmap(context, current.uri, maxDimension = 1100)
        loading = false
    }

    LaunchedEffect(
        baseBitmap,
        current.rotationDegrees,
        current.filter,
        current.contrast,
        current.brightness,
        current.threshold
    ) {
        val src = baseBitmap ?: return@LaunchedEffect
        val processed = withContext(Dispatchers.Default) {
            ImageProcessor.applyTransformAndFilter(
                source = src,
                rotationDegrees = current.rotationDegrees,
                cropLeft = 0f,
                cropTop = 0f,
                cropRight = 1f,
                cropBottom = 1f,
                filter = current.filter,
                contrast = current.contrast,
                brightness = current.brightness,
                threshold = current.threshold,
                skipCrop = true
            )
        }
        previewBitmap = processed
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0F172A),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                title = {
                    Column {
                        Text(strings.imageEditorTitle, style = MaterialTheme.typography.titleMedium)
                        if (images.size > 1) {
                            Text(
                                strings.pageIndicator(currentIndex + 1, images.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        onUpdateImage(current.id) { it.copy(cropRect = NormalizedCropRect()) }
                    }) {
                        Icon(Icons.Default.CropFree, contentDescription = strings.resetCrop)
                    }
                    IconButton(onClick = {
                        val idToRemove = current.id
                        onDeleteImage(idToRemove)
                    }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = strings.deletePage)
                    }
                }
            )
        },
        containerColor = Color(0xFF0F172A)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Interactive crop preview canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = previewBitmap
                if (loading || bmp == null) {
                    CircularProgressIndicator(color = Color(0xFF2DD4BF))
                } else {
                    CropOverlayImage(
                        bitmap = bmp,
                        cropRect = current.cropRect,
                        onCropChange = { updated ->
                            onUpdateImage(current.id) { it.copy(cropRect = updated) }
                        }
                    )
                }

                // Multi-page prev/next arrows
                if (images.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateBefore,
                                contentDescription = null,
                                tint = if (currentIndex > 0) Color.White else Color.Gray
                            )
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                strings.cropHint,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = { if (currentIndex < images.lastIndex) currentIndex++ },
                            enabled = currentIndex < images.lastIndex
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateNext,
                                contentDescription = null,
                                tint = if (currentIndex < images.lastIndex) Color.White else Color.Gray
                            )
                        }
                    }
                }
            }

            // Controls panel
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Filter chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val filters = listOf(
                            ImageFilter.ORIGINAL to strings.filterOriginal,
                            ImageFilter.ENHANCED to strings.filterEnhanced,
                            ImageFilter.GRAYSCALE to strings.filterGrayscale,
                            ImageFilter.BLACK_WHITE to strings.filterBW
                        )
                        items(filters) { (filter, label) ->
                            FilterChip(
                                selected = current.filter == filter,
                                onClick = { onUpdateImage(current.id) { it.copy(filter = filter) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    // Dynamic adjustment sliders
                    if (current.filter == ImageFilter.BLACK_WHITE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                strings.thresholdLabel,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(80.dp)
                            )
                            Slider(
                                value = current.threshold.toFloat(),
                                onValueChange = { v -> onUpdateImage(current.id) { it.copy(threshold = v.toInt()) } },
                                valueRange = 80f..210f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else if (current.filter != ImageFilter.ORIGINAL) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                strings.contrastLabel,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(80.dp)
                            )
                            Slider(
                                value = current.contrast,
                                onValueChange = { v -> onUpdateImage(current.id) { it.copy(contrast = v) } },
                                valueRange = 0.8f..2.2f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                strings.brightnessLabel,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(80.dp)
                            )
                            Slider(
                                value = current.brightness,
                                onValueChange = { v -> onUpdateImage(current.id) { it.copy(brightness = v) } },
                                valueRange = -40f..50f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Rotate + Extract buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                onUpdateImage(current.id) {
                                    it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360)
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = strings.rotateLeft)
                        }
                        IconButton(
                            onClick = {
                                onUpdateImage(current.id) {
                                    it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360)
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = strings.rotateRight)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = onExtractNow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(46.dp)
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (images.size > 1) "${strings.extractTables} (${images.size})" else strings.extractTables,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CropOverlayImage(
    bitmap: Bitmap,
    cropRect: NormalizedCropRect,
    onCropChange: (NormalizedCropRect) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableStateOf(DragHandle.NONE) }
    var currentRect by remember(cropRect) { mutableStateOf(cropRect) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        if (boxSize.width > 0 && boxSize.height > 0) {
            val scale = min(
                boxSize.width.toFloat() / bitmap.width.toFloat(),
                boxSize.height.toFloat() / bitmap.height.toFloat()
            )
            val dispW = bitmap.width * scale
            val dispH = bitmap.height * scale
            val offsetX = (boxSize.width - dispW) / 2f
            val offsetY = (boxSize.height - dispH) / 2f

            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap.width, bitmap.height, boxSize) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val nx = ((start.x - offsetX) / dispW).coerceIn(0f, 1f)
                                val ny = ((start.y - offsetY) / dispH).coerceIn(0f, 1f)
                                val hitRadius = 0.08f
                                activeHandle = when {
                                    abs(nx - currentRect.left) < hitRadius && abs(ny - currentRect.top) < hitRadius -> DragHandle.TL
                                    abs(nx - currentRect.right) < hitRadius && abs(ny - currentRect.top) < hitRadius -> DragHandle.TR
                                    abs(nx - currentRect.left) < hitRadius && abs(ny - currentRect.bottom) < hitRadius -> DragHandle.BL
                                    abs(nx - currentRect.right) < hitRadius && abs(ny - currentRect.bottom) < hitRadius -> DragHandle.BR
                                    nx in currentRect.left..currentRect.right && ny in currentRect.top..currentRect.bottom -> DragHandle.MOVE
                                    else -> DragHandle.NONE
                                }
                            },
                            onDragEnd = {
                                activeHandle = DragHandle.NONE
                                onCropChange(currentRect.clamped())
                            },
                            onDragCancel = {
                                activeHandle = DragHandle.NONE
                            },
                            onDrag = { change, dragAmount ->
                                if (activeHandle == DragHandle.NONE) return@detectDragGestures
                                change.consume()
                                val dx = dragAmount.x / dispW
                                val dy = dragAmount.y / dispH
                                currentRect = when (activeHandle) {
                                    DragHandle.TL -> currentRect.copy(
                                        left = (currentRect.left + dx).coerceIn(0f, currentRect.right - 0.1f),
                                        top = (currentRect.top + dy).coerceIn(0f, currentRect.bottom - 0.1f)
                                    )
                                    DragHandle.TR -> currentRect.copy(
                                        right = (currentRect.right + dx).coerceIn(currentRect.left + 0.1f, 1f),
                                        top = (currentRect.top + dy).coerceIn(0f, currentRect.bottom - 0.1f)
                                    )
                                    DragHandle.BL -> currentRect.copy(
                                        left = (currentRect.left + dx).coerceIn(0f, currentRect.right - 0.1f),
                                        bottom = (currentRect.bottom + dy).coerceIn(currentRect.top + 0.1f, 1f)
                                    )
                                    DragHandle.BR -> currentRect.copy(
                                        right = (currentRect.right + dx).coerceIn(currentRect.left + 0.1f, 1f),
                                        bottom = (currentRect.bottom + dy).coerceIn(currentRect.top + 0.1f, 1f)
                                    )
                                    DragHandle.MOVE -> {
                                        val w = currentRect.right - currentRect.left
                                        val h = currentRect.bottom - currentRect.top
                                        val nl = (currentRect.left + dx).coerceIn(0f, 1f - w)
                                        val nt = (currentRect.top + dy).coerceIn(0f, 1f - h)
                                        NormalizedCropRect(nl, nt, nl + w, nt + h)
                                    }
                                    DragHandle.NONE -> currentRect
                                }
                            }
                        )
                    }
            ) {
                val l = offsetX + currentRect.left * dispW
                val t = offsetY + currentRect.top * dispH
                val r = offsetX + currentRect.right * dispW
                val b = offsetY + currentRect.bottom * dispH
                val scrim = Color.Black.copy(alpha = 0.45f)

                // Darkened outside regions
                drawRect(scrim, Offset(offsetX, offsetY), Size(dispW, t - offsetY))
                drawRect(scrim, Offset(offsetX, b), Size(dispW, (offsetY + dispH) - b))
                drawRect(scrim, Offset(offsetX, t), Size(l - offsetX, b - t))
                drawRect(scrim, Offset(r, t), Size((offsetX + dispW) - r, b - t))

                // Active crop frame border
                val frameColor = Color(0xFF2DD4BF)
                drawRect(
                    color = frameColor,
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    style = Stroke(width = 3f)
                )

                // Subtle rule-of-thirds grid
                val thirdW = (r - l) / 3f
                val thirdH = (b - t) / 3f
                val gridColor = Color.White.copy(alpha = 0.3f)
                drawLine(gridColor, Offset(l + thirdW, t), Offset(l + thirdW, b), 1f)
                drawLine(gridColor, Offset(l + 2 * thirdW, t), Offset(l + 2 * thirdW, b), 1f)
                drawLine(gridColor, Offset(l, t + thirdH), Offset(r, t + thirdH), 1f)
                drawLine(gridColor, Offset(l, t + 2 * thirdH), Offset(r, t + 2 * thirdH), 1f)

                // Corner handles
                val handleR = 14f
                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                    drawCircle(Color.White, radius = handleR, center = pt)
                    drawCircle(frameColor, radius = handleR - 4f, center = pt)
                }
            }
        }
    }
}
