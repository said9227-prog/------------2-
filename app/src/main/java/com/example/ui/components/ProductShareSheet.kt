package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ExpiryAlertSettingsEntity
import com.example.data.local.ProductListItem
import com.example.export.ProductExcelExporter
import com.example.export.ProductPdfExporter
import com.example.export.ProductShareHelper
import com.example.media.MediaStorageManager
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductShareSheet(
    item: ProductListItem,
    settings: ExpiryAlertSettingsEntity,
    mediaStorage: MediaStorageManager,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var busyOption by remember { mutableStateOf<String?>(null) }
    var showSmsImagePrompt by remember { mutableStateOf(false) }
    val hasImage = remember(item.product.imagePath) {
        !item.product.imagePath.isNullOrBlank() && File(item.product.imagePath).exists()
    }

    ModalBottomSheet(
        onDismissRequest = { if (busyOption == null) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "مشاركة بيانات الصنف",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.product.nameAr.ifBlank { item.product.nameEn },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 1. PDF Option
            ShareOptionCard(
                icon = Icons.Outlined.PictureAsPdf,
                iconBg = Color(0xFFFDECEB),
                iconTint = Color(0xFFB3261E),
                title = "مشاركة بصيغة PDF",
                subtitle = "تقرير صيدلاني أنيق ومنظم بالعربية RTL مع صورة الصنف والجداول",
                isLoading = busyOption == "pdf",
                enabled = busyOption == null,
                testTag = "share_pdf_option",
                onClick = {
                    busyOption = "pdf"
                    scope.launch {
                        try {
                            val file = ProductPdfExporter.exportProductPdf(
                                context = context,
                                item = item,
                                settings = settings,
                                mediaStorage = mediaStorage
                            )
                            val ok = ProductShareHelper.shareExportedFile(
                                context = context,
                                file = file,
                                mimeType = "application/pdf",
                                chooserTitle = "مشاركة تقرير PDF للصنف",
                                mediaStorage = mediaStorage
                            )
                            if (!ok) {
                                onFeedback("تعذر فتح نافذة مشاركة PDF.")
                            }
                            onDismiss()
                        } catch (_: Exception) {
                            onFeedback("تعذر إنشاء ملف PDF للصنف.")
                        } finally {
                            busyOption = null
                        }
                    }
                }
            )

            // 2. Excel (.xlsx) Option
            ShareOptionCard(
                icon = Icons.Outlined.TableChart,
                iconBg = Color(0xFFE3F5EE),
                iconTint = Color(0xFF0E7A56),
                title = "مشاركة بصيغة Excel (.xlsx)",
                subtitle = "جدول منسق RTL بأعمدة تلقائية وتنسيق احترافي مع صورة الصنف",
                isLoading = busyOption == "excel",
                enabled = busyOption == null,
                testTag = "share_excel_option",
                onClick = {
                    busyOption = "excel"
                    scope.launch {
                        try {
                            val file = ProductExcelExporter.exportProductExcel(
                                context = context,
                                item = item,
                                settings = settings,
                                mediaStorage = mediaStorage
                            )
                            val ok = ProductShareHelper.shareExportedFile(
                                context = context,
                                file = file,
                                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                chooserTitle = "مشاركة ملف Excel للصنف",
                                mediaStorage = mediaStorage
                            )
                            if (!ok) {
                                onFeedback("تعذر فتح نافذة مشاركة Excel.")
                            }
                            onDismiss()
                        } catch (_: Exception) {
                            onFeedback("تعذر إنشاء ملف Excel للصنف.")
                        } finally {
                            busyOption = null
                        }
                    }
                }
            )

            // 3. SMS Option
            ShareOptionCard(
                icon = Icons.Outlined.Sms,
                iconBg = Color(0xFFE3F0F6),
                iconTint = Color(0xFF2B5B6C),
                title = "مشاركة عبر رسالة نصية SMS",
                subtitle = if (hasImage) {
                    "إرسال جميع البيانات النصية مع خيار إرسال صورة الصنف بعدها"
                } else {
                    "إرسال جميع المعلومات الأساسية للصنف في رسالة نصية مرتبة"
                },
                isLoading = false,
                enabled = busyOption == null,
                testTag = "share_sms_option",
                onClick = {
                    val smsBody = ProductShareHelper.buildSmsBody(item, settings)
                    val ok = ProductShareHelper.launchSmsComposer(context, smsBody)
                    if (!ok) {
                        onFeedback("تعذر فتح تطبيق الرسائل النصية.")
                        onDismiss()
                    } else if (hasImage) {
                        showSmsImagePrompt = true
                    } else {
                        onDismiss()
                    }
                }
            )

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showSmsImagePrompt) {
        AlertDialog(
            onDismissRequest = {
                showSmsImagePrompt = false
                onDismiss()
            },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("إرسال صورة الصنف") },
            text = {
                Text("تم فتح رسالة نصية تحتوي على بيانات الصنف. هل ترغب في إرسال صورة الصنف بشكل منفصل الآن؟")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSmsImagePrompt = false
                        val sent = ProductShareHelper.shareProductImage(context, item, mediaStorage)
                        if (!sent) {
                            onFeedback("تعذر مشاركة صورة الصنف.")
                        }
                        onDismiss()
                    },
                    modifier = Modifier.testTag("sms_share_image_btn")
                ) {
                    Text("إرسال الصورة")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSmsImagePrompt = false
                        onDismiss()
                    }
                ) {
                    Text("لاحقًا")
                }
            }
        )
    }
}

@Composable
private fun ShareOptionCard(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    isLoading: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = iconBg,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            color = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
