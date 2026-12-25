package com.example.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.local.ExpiryAlertSettingsEntity
import com.example.data.local.ExpiryEvaluator
import com.example.data.local.ProductListItem
import com.example.media.MediaStorageManager
import com.example.util.DateUtils
import com.example.util.FormatUtils
import java.io.File

object ProductShareHelper {

    fun buildSmsBody(
        item: ProductListItem,
        settings: ExpiryAlertSettingsEntity
    ): String {
        val p = item.product
        val eval = ExpiryEvaluator.evaluate(p.expiryDateEpochDay, settings)
        return buildString {
            appendLine("بيانات صنف دوائي — نهبل فارما")
            appendLine("──────────────")
            if (p.nameAr.isNotBlank()) appendLine("الاسم: ${p.nameAr}")
            if (p.nameEn.isNotBlank()) appendLine("English: ${p.nameEn}")
            val strength = FormatUtils.formatStrength(p.strengthValue, p.strengthUnit)
                .replace("\u2066", "").replace("\u2069", "")
            if (strength.isNotBlank()) appendLine("التركيز: $strength")
            val ing = buildString {
                if (p.ingredientAr.isNotBlank()) append(p.ingredientAr)
                if (p.ingredientAr.isNotBlank() && p.ingredientEn.isNotBlank()) append(" / ")
                if (p.ingredientEn.isNotBlank()) append(p.ingredientEn)
            }
            if (ing.isNotBlank()) appendLine("المادة العلمية: $ing")
            if (p.dosageFormAr.isNotBlank()) appendLine("الشكل العلاجي: ${p.dosageFormAr}")
            if (p.countryOfOrigin.isNotBlank()) appendLine("بلد المنشأ: ${p.countryOfOrigin}")
            appendLine("الكمية: ${FormatUtils.formatNumber(p.quantity)}")
            appendLine("السعر: ${FormatUtils.formatNumber(p.price)} ${p.currencyCode}")
            p.expiryDateEpochDay?.let {
                appendLine("تاريخ الانتهاء: ${DateUtils.formatFullDate(it)} (${eval.level.labelAr})")
            }
            p.quotationDateEpochDay?.let {
                appendLine("تاريخ عرض السعر: ${DateUtils.formatFullDate(it)}")
            }
            appendLine("المورد: ${item.supplierName}")
            if (item.supplierPhone.isNotBlank()) appendLine("هاتف المورد: ${item.supplierPhone}")
            if (p.notes.isNotBlank()) appendLine("ملاحظات: ${p.notes}")
        }.trim()
    }

    fun launchSmsComposer(context: Context, body: String): Boolean {
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
            putExtra("sms_body", body)
        }
        return try {
            context.startActivity(Intent.createChooser(smsIntent, "إرسال عبر الرسائل النصية SMS"))
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                context.startActivity(Intent.createChooser(fallback, "مشاركة بيانات الصنف"))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun shareExportedFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String,
        mediaStorage: MediaStorageManager
    ): Boolean {
        return try {
            val uri = mediaStorage.getFileProviderUri(file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareProductImage(
        context: Context,
        item: ProductListItem,
        mediaStorage: MediaStorageManager
    ): Boolean {
        val path = item.product.imagePath?.takeIf { File(it).exists() } ?: return false
        val srcFile = File(path)
        return try {
            val uri = mediaStorage.getFileProviderUri(srcFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, item.product.nameAr.ifBlank { item.product.nameEn })
                clipData = ClipData.newRawUri(srcFile.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "إرسال صورة الصنف"))
            true
        } catch (_: Exception) {
            false
        }
    }
}
