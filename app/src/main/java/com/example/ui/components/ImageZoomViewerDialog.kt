package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/**
 * Full-screen high-quality zoomable product image viewer.
 * Loads the original high-resolution image ONLY when opened.
 * Supports smooth pinch-to-zoom (1x–5x), double-tap zoom toggle, and clamped panning.
 */
@Composable
fun ImageZoomViewerDialog(
    imagePath: String?,
    fallbackThumbnailPath: String? = null,
    title: String = "صورة الصنف",
    onDismiss: () -> Unit
) {
    val resolvedPath = remember(imagePath, fallbackThumbnailPath) {
        imagePath?.takeIf { File(it).exists() }
            ?: fallbackThumbnailPath?.takeIf { File(it).exists() }
    } ?: return

    val file = remember(resolvedPath) { File(resolvedPath) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val minScale = 1f
    val maxScale = 5f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .testTag("image_zoom_viewer_dialog")
        ) {
            val density = LocalDensity.current
            val boxWidthPx = with(density) { maxWidth.toPx() }
            val boxHeightPx = with(density) { maxHeight.toPx() }

            fun clampOffset(target: Offset, currentScale: Float): Offset {
                if (currentScale <= 1.01f) return Offset.Zero
                val maxX = (boxWidthPx * (currentScale - 1f)) / 2f
                val maxY = (boxHeightPx * (currentScale - 1f)) / 2f
                return Offset(
                    x = target.x.coerceIn(-maxX, maxX),
                    y = target.y.coerceIn(-maxY, maxY)
                )
            }

            fun resetZoom() {
                scale = 1f
                offset = Offset.Zero
            }

            val imageRequest = remember(file.absolutePath, file.lastModified()) {
                ImageRequest.Builder(context)
                    .data(file)
                    .memoryCacheKey("full_${file.absolutePath}_${file.lastModified()}")
                    .diskCacheKey("full_${file.absolutePath}_${file.lastModified()}")
                    .size(Size.ORIGINAL)
                    .crossfade(true)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(boxWidthPx, boxHeightPx) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(minScale, maxScale)
                            val newOffset = if (newScale > 1.01f) {
                                clampOffset(offset + pan * newScale.coerceAtMost(2f), newScale)
                            } else {
                                Offset.Zero
                            }
                            scale = newScale
                            offset = newOffset
                        }
                    }
                    .pointerInput(boxWidthPx, boxHeightPx) {
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                scope.launch {
                                    val targetScale = if (scale > 1.5f) 1f else 2.5f
                                    val startScale = scale
                                    val startOffset = offset
                                    val center = Offset(boxWidthPx / 2f, boxHeightPx / 2f)
                                    val targetOffset = if (targetScale > 1f) {
                                        clampOffset((center - tapOffset) * (targetScale - 1f), targetScale)
                                    } else {
                                        Offset.Zero
                                    }
                                    val anim = Animatable(0f)
                                    anim.animateTo(1f, tween(220)) {
                                        scale = startScale + (targetScale - startScale) * value
                                        offset = Offset(
                                            x = startOffset.x + (targetOffset.x - startOffset.x) * value,
                                            y = startOffset.y + (targetOffset.y - startOffset.y) * value
                                        )
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    loading = {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                        }
                    },
                    error = {
                        Text(
                            text = "تعذر تحميل الصورة",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            // Top overlay bar with title & close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .testTag("image_zoom_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "إغلاق معاينة الصورة",
                        tint = Color.White
                    )
                }
            }

            // Bottom zoom controls & hint pill
            Row(
                modifier = Modifier
                    .safeDrawingPadding()
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                    .align(Alignment.BottomCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.62f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ZoomIn,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (scale > 1.05f) {
                                "${(scale * 100).roundToInt()}% • اسحب للتحريك"
                            } else {
                                "قرّب الأصابع أو انقر مرتين للتكبير"
                            },
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (scale > 1.05f) {
                    Surface(
                        onClick = { resetZoom() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("image_zoom_reset_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.FitScreen,
                                contentDescription = "إعادة ضبط التكبير",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
