package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.AlertLevel
import com.example.data.local.ExpiryEvaluation
import com.example.data.local.OriginCountries
import com.example.data.local.ProductListItem
import com.example.ui.theme.LocalExpiryStatusColors
import com.example.util.DateUtils
import com.example.util.FormatUtils
import java.io.File

@Composable
fun alertLevelColors(level: AlertLevel): Pair<Color, Color> {
    val c = LocalExpiryStatusColors.current
    return when (level) {
        AlertLevel.VALID -> c.validText to c.validBg
        AlertLevel.EARLY -> c.earlyText to c.earlyBg
        AlertLevel.IMPORTANT -> c.importantText to c.importantBg
        AlertLevel.URGENT -> c.urgentText to c.urgentBg
        AlertLevel.CRITICAL -> c.urgentText to c.urgentBg
        AlertLevel.EXPIRED -> c.expiredText to c.expiredBg
    }
}

@Composable
fun ExpiryStatusBadge(
    evaluation: ExpiryEvaluation,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val (fg, bg) = alertLevelColors(evaluation.level)
    val icon = when (evaluation.level) {
        AlertLevel.VALID -> Icons.Outlined.EventAvailable
        AlertLevel.EXPIRED -> Icons.Outlined.EventBusy
        else -> Icons.Outlined.WarningAmber
    }
    val text = when {
        evaluation.daysRemaining == null -> "بدون تاريخ"
        evaluation.level == AlertLevel.EXPIRED -> "منتهية (${-evaluation.daysRemaining} ي)"
        compact -> "${evaluation.level.labelAr} • ${evaluation.daysRemaining}ي"
        else -> "${evaluation.level.labelAr} • ${DateUtils.formatRemainingArabic(evaluation.daysRemaining)}"
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Lightweight cached thumbnail loader for product lists.
 * Strictly loads the small thumbnail file (320px) and sizes the Coil request to exact px dimensions
 * so full-resolution originals are NEVER loaded during list scrolling.
 */
@Composable
fun ProductThumbnail(
    imagePath: String?,
    thumbnailPath: String?,
    sizeDp: Int = 78,
    onImageClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val path = remember(thumbnailPath, imagePath) {
        thumbnailPath?.takeIf { File(it).exists() }
            ?: imagePath?.takeIf { File(it).exists() }
    }
    val hasClickableImage = path != null && onImageClick != null
    val density = LocalDensity.current
    val targetPx = remember(sizeDp, density.density) {
        with(density) { (sizeDp.dp.toPx() * 1.25f).toInt().coerceIn(96, 360) }
    }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (hasClickableImage) {
                    Modifier
                        .clickable { onImageClick() }
                        .testTag("product_thumbnail_zoom_trigger")
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (path != null) {
            val context = LocalContext.current
            val file = remember(path) { File(path) }
            val request = remember(file.absolutePath, file.lastModified(), targetPx) {
                ImageRequest.Builder(context)
                    .data(file)
                    .size(targetPx, targetPx)
                    .memoryCacheKey("thumb_${file.absolutePath}_${file.lastModified()}")
                    .diskCacheKey("thumb_${file.absolutePath}_${file.lastModified()}")
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = if (hasClickableImage) "معاينة صورة الصنف بجودة عالية" else "صورة الصنف",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Medication,
                contentDescription = "بدون صورة",
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier.size((sizeDp * 0.44f).dp)
            )
        }
    }
}

@Composable
fun ProductInventoryCard(
    item: ProductListItem,
    evaluation: ExpiryEvaluation,
    onClick: () -> Unit,
    onImageClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val product = item.product
    val strengthText = FormatUtils.formatStrength(product.strengthValue, product.strengthUnit)
    val priceText = FormatUtils.formatPrice(product.price, product.currencyCode)
    val qtyText = FormatUtils.formatQuantity(product.quantity)
    // Full day/month/year expiry format (dd/MM/yyyy)
    val expiryText = DateUtils.formatFullDate(product.expiryDateEpochDay)

    val ingredientLine = when {
        product.ingredientAr.isNotBlank() && product.ingredientEn.isNotBlank() ->
            "${product.ingredientAr} - ${FormatUtils.ltr(product.ingredientEn)}"
        product.ingredientAr.isNotBlank() -> product.ingredientAr
        product.ingredientEn.isNotBlank() -> FormatUtils.ltr(product.ingredientEn)
        else -> ""
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("product_card_${product.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                ProductThumbnail(
                    imagePath = product.imagePath,
                    thumbnailPath = product.thumbnailPath,
                    sizeDp = 76,
                    onImageClick = onImageClick
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = product.nameAr.ifBlank { FormatUtils.ltr(product.nameEn) },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!product.audioPath.isNullOrBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AudioFile,
                                        contentDescription = "يحتوي على ملف صوتي",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .padding(4.dp)
                                            .size(14.dp)
                                    )
                                }
                            }
                            if (onShareClick != null) {
                                IconButton(
                                    onClick = onShareClick,
                                    modifier = Modifier.testTag("share_product_btn_${product.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = "مشاركة الصنف",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (product.nameEn.isNotBlank() && product.nameAr.isNotBlank()) {
                        Text(
                            text = FormatUtils.ltr(product.nameEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (strengthText.isNotBlank() || product.dosageFormAr.isNotBlank() || product.countryOfOrigin.isNotBlank()) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (strengthText.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = strengthText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (product.dosageFormAr.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = product.dosageFormAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (product.countryOfOrigin.isNotBlank()) {
                                val flag = OriginCountries.flagFor(product.countryOfOrigin)
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (flag.isEmpty()) {
                                            Icon(
                                                imageVector = Icons.Outlined.Public,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        Text(
                                            text = if (flag.isNotEmpty()) "$flag ${product.countryOfOrigin}" else product.countryOfOrigin,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (ingredientLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = ingredientLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Structured metrics strip
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricChip(icon = Icons.Outlined.Business, text = item.supplierName, modifier = Modifier.weight(1.2f))
                    Spacer(modifier = Modifier.width(6.dp))
                    MetricChip(icon = Icons.Outlined.Inventory2, text = "الكمية: $qtyText")
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = priceText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (product.expiryDateEpochDay != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "الانتهاء: ${FormatUtils.ltr(expiryText)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    ExpiryStatusBadge(evaluation = evaluation, compact = true)
                }
            }
        }
    }
}

@Composable
private fun MetricChip(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
