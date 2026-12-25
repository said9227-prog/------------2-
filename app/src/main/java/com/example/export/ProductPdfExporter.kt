package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.AlertLevel
import com.example.data.local.ExpiryAlertSettingsEntity
import com.example.data.local.ExpiryEvaluator
import com.example.data.local.OriginCountries
import com.example.data.local.ProductListItem
import com.example.media.MediaStorageManager
import com.example.util.DateUtils
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generates a commercial-grade, branded A4 Arabic RTL PDF report for a single pharmaceutical product.
 * Uses Android's native PdfDocument + StaticLayout with embedded Cairo & IBM Plex Sans Arabic fonts
 * for crisp Arabic shaping, proper bidi numbers/English isolation, structured tables, and embedded image.
 */
object ProductPdfExporter {

    private const val PAGE_WIDTH = 595 // A4 width in pt
    private const val PAGE_HEIGHT = 842 // A4 height in pt
    private const val MARGIN = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2f)

    // Clinical Emerald Brand Palette
    private val COLOR_PRIMARY = Color.parseColor("#006B5E")
    private val COLOR_PRIMARY_DARK = Color.parseColor("#004D43")
    private val COLOR_PRIMARY_LIGHT = Color.parseColor("#E3F5EE")
    private val COLOR_SLATE = Color.parseColor("#2B5B6C")
    private val COLOR_BG_ALT = Color.parseColor("#F4F7F6")
    private val COLOR_BORDER = Color.parseColor("#CFDAD6")
    private val COLOR_TEXT_MAIN = Color.parseColor("#141D1B")
    private val COLOR_TEXT_MUTED = Color.parseColor("#4D5E59")
    private val COLOR_WHITE = Color.WHITE

    suspend fun exportProductPdf(
        context: Context,
        item: ProductListItem,
        settings: ExpiryAlertSettingsEntity,
        mediaStorage: MediaStorageManager
    ): File = withContext(Dispatchers.IO) {
        mediaStorage.cleanupExportsCache()

        val p = item.product
        val eval = ExpiryEvaluator.evaluate(p.expiryDateEpochDay, settings)
        val safeName = sanitizeFileName(p.nameEn.ifBlank { p.nameAr }.ifBlank { "product_${p.id}" })
        val outFile = File(mediaStorage.exportsDir, "nahbal_${safeName}_${p.id}.pdf")

        val titleTypeface = try {
            ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        } catch (_: Exception) {
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyTypeface = try {
            ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic) ?: Typeface.DEFAULT
        } catch (_: Exception) {
            Typeface.DEFAULT
        }

        val bitmap: Bitmap? = mediaStorage.decodeImageForExport(p.imagePath, maxDim = 960)

        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            var y = 0f

            // White page background
            canvas.drawColor(COLOR_WHITE)

            // 1. Branded Header Banner
            paint.color = COLOR_PRIMARY
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 90f, paint)
            paint.color = COLOR_PRIMARY_DARK
            canvas.drawRect(0f, 84f, PAGE_WIDTH.toFloat(), 90f, paint)

            // Subtle decorative pill on left of header
            val brandBadgeRect = RectF(MARGIN, 24f, MARGIN + 152f, 64f)
            paint.color = Color.argb(45, 255, 255, 255)
            canvas.drawRoundRect(brandBadgeRect, 10f, 10f, paint)
            drawTextInRect(
                canvas = canvas,
                text = "NAHBAL PHARMA",
                rect = RectF(brandBadgeRect.left + 8f, brandBadgeRect.top + 8f, brandBadgeRect.right - 8f, brandBadgeRect.top + 24f),
                typeface = titleTypeface,
                sizeSp = 10.5f,
                color = COLOR_WHITE,
                isBold = true,
                align = Layout.Alignment.ALIGN_CENTER,
                rtl = false
            )
            drawTextInRect(
                canvas = canvas,
                text = DateUtils.formatDateTime(System.currentTimeMillis()),
                rect = RectF(brandBadgeRect.left + 8f, brandBadgeRect.top + 23f, brandBadgeRect.right - 8f, brandBadgeRect.bottom - 4f),
                typeface = bodyTypeface,
                sizeSp = 8.5f,
                color = Color.parseColor("#D9F2EC"),
                isBold = false,
                align = Layout.Alignment.ALIGN_CENTER,
                rtl = false
            )

            // Right header titles (Arabic RTL)
            drawRtlParagraph(
                canvas = canvas,
                text = "نهبل فارما",
                x = MARGIN + 160f,
                y = 20f,
                width = CONTENT_WIDTH - 160f,
                typeface = titleTypeface,
                sizeSp = 18f,
                color = COLOR_WHITE,
                isBold = true
            )
            drawRtlParagraph(
                canvas = canvas,
                text = "تقرير بطاقة الصنف الدوائي",
                x = MARGIN + 160f,
                y = 48f,
                width = CONTENT_WIDTH - 160f,
                typeface = bodyTypeface,
                sizeSp = 11.5f,
                color = Color.parseColor("#E3F5EE"),
                isBold = false
            )

            y = 108f

            // 2. Hero Card (Product Image + Names + Status Badge)
            val heroHeight = 148f
            val heroRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + heroHeight)
            paint.color = COLOR_BG_ALT
            canvas.drawRoundRect(heroRect, 14f, 14f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = COLOR_BORDER
            canvas.drawRoundRect(heroRect, 14f, 14f, paint)
            paint.style = Paint.Style.FILL

            // Image Frame on Left Side (clean separation for RTL text on right)
            val imgBoxSize = 122f
            val imgBox = RectF(
                heroRect.left + 13f,
                heroRect.top + 13f,
                heroRect.left + 13f + imgBoxSize,
                heroRect.top + 13f + imgBoxSize
            )
            paint.color = COLOR_WHITE
            canvas.drawRoundRect(imgBox, 10f, 10f, paint)
            if (bitmap != null) {
                drawBitmapFitCenter(canvas, bitmap, RectF(imgBox.left + 4f, imgBox.top + 4f, imgBox.right - 4f, imgBox.bottom - 4f))
            } else {
                drawRtlParagraph(
                    canvas = canvas,
                    text = "بدون صورة",
                    x = imgBox.left + 6f,
                    y = imgBox.centerY() - 9f,
                    width = imgBox.width() - 12f,
                    typeface = bodyTypeface,
                    sizeSp = 9.5f,
                    color = COLOR_TEXT_MUTED,
                    align = Layout.Alignment.ALIGN_CENTER
                )
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = COLOR_BORDER
            canvas.drawRoundRect(imgBox, 10f, 10f, paint)
            paint.style = Paint.Style.FILL

            // Product Headline & Badges on Right Side
            val textX = imgBox.right + 16f
            val textW = heroRect.right - 14f - textX
            var hy = heroRect.top + 16f

            val titleAr = p.nameAr.ifBlank { p.nameEn }
            hy += drawRtlParagraph(
                canvas = canvas,
                text = titleAr,
                x = textX,
                y = hy,
                width = textW,
                typeface = titleTypeface,
                sizeSp = 16.5f,
                color = COLOR_TEXT_MAIN,
                isBold = true,
                maxLines = 2
            ) + 3f

            if (p.nameEn.isNotBlank() && p.nameAr.isNotBlank()) {
                hy += drawRtlParagraph(
                    canvas = canvas,
                    text = FormatUtils.ltr(p.nameEn),
                    x = textX,
                    y = hy,
                    width = textW,
                    typeface = bodyTypeface,
                    sizeSp = 11f,
                    color = COLOR_TEXT_MUTED,
                    maxLines = 1
                ) + 6f
            }

            val priceBadgeText = FormatUtils.formatPrice(p.price, p.currencyCode)
            hy += drawRtlParagraph(
                canvas = canvas,
                text = "السعر: $priceBadgeText",
                x = textX,
                y = hy,
                width = textW,
                typeface = titleTypeface,
                sizeSp = 12f,
                color = COLOR_PRIMARY,
                isBold = true
            ) + 8f

            // Expiry status pill
            val (badgeTextColor, badgeBgColor) = statusColors(eval.level)
            val statusLabel = if (eval.daysRemaining == null) {
                "حالة الصلاحية: بدون تاريخ محدد"
            } else {
                "${eval.level.labelAr} • ${DateUtils.formatRemainingArabic(eval.daysRemaining)}"
            }
            val pillRect = RectF(textX, hy.coerceAtMost(heroRect.bottom - 36f), heroRect.right - 14f, (hy.coerceAtMost(heroRect.bottom - 36f)) + 24f)
            paint.color = badgeBgColor
            canvas.drawRoundRect(pillRect, 7f, 7f, paint)
            drawRtlParagraph(
                canvas = canvas,
                text = statusLabel,
                x = pillRect.left + 8f,
                y = pillRect.top + 5f,
                width = pillRect.width() - 16f,
                typeface = bodyTypeface,
                sizeSp = 9.5f,
                color = badgeTextColor,
                isBold = true,
                maxLines = 1
            )

            y += heroHeight + 18f

            // 3. Section: Pharmaceutical Specifications Table
            y = drawSectionHeader(canvas, paint, "المواصفات الدوائية والمخزون", y, titleTypeface)

            val strengthText = FormatUtils.formatStrength(p.strengthValue, p.strengthUnit).ifBlank { "غير محدد" }
            val ingredientText = buildString {
                if (p.ingredientAr.isNotBlank()) append(p.ingredientAr)
                if (p.ingredientAr.isNotBlank() && p.ingredientEn.isNotBlank()) append(" — ")
                if (p.ingredientEn.isNotBlank()) append(FormatUtils.ltr(p.ingredientEn))
                if (p.isCompoundIngredient && p.compoundComponents.isNotBlank()) {
                    append("\nالمكونات: ")
                    append(FormatUtils.ltr(p.compoundComponents.replace("|", " + ")))
                }
            }.ifBlank { "غير محدد" }
            val dosageText = buildString {
                if (p.dosageFormAr.isNotBlank()) append(p.dosageFormAr)
                if (p.dosageFormAr.isNotBlank() && p.dosageFormEn.isNotBlank()) append(" — ")
                if (p.dosageFormEn.isNotBlank()) append(FormatUtils.ltr(p.dosageFormEn))
            }.ifBlank { "غير محدد" }
            val originText = p.countryOfOrigin.trim().let {
                if (it.isEmpty()) "غير محدد"
                else "${OriginCountries.flagFor(it)} $it".trim()
            }
            val expiryText = p.expiryDateEpochDay?.let {
                "${FormatUtils.ltr(DateUtils.formatFullDate(it))}  (${eval.level.labelAr})"
            } ?: "غير محدد"
            val quotationText = p.quotationDateEpochDay?.let {
                FormatUtils.ltr(DateUtils.formatFullDate(it))
            } ?: "غير محدد"

            val specRows = listOf(
                "اسم الصنف (عربي)" to p.nameAr.ifBlank { "—" },
                "اسم الصنف (إنجليزي)" to if (p.nameEn.isNotBlank()) FormatUtils.ltr(p.nameEn) else "—",
                "المادة العلمية" to ingredientText,
                "تركيز العلاج والوحدة" to strengthText,
                "الشكل العلاجي" to dosageText,
                "بلد المنشأ" to originText,
                "الكمية المتوفرة" to FormatUtils.formatQuantity(p.quantity),
                "السعر والعملة" to "${item.currencyFlag} ${FormatUtils.formatPrice(p.price, p.currencyCode)}".trim(),
                "تاريخ انتهاء الصلاحية" to expiryText,
                "تاريخ عرض السعر" to quotationText
            )

            y = drawKeyValueTable(canvas, paint, specRows, y, titleTypeface, bodyTypeface)
            y += 16f

            // 4. Section: Supplier Information Table
            y = drawSectionHeader(canvas, paint, "بيانات المورد", y, titleTypeface)
            val supplierRows = buildList {
                add("اسم المورد" to item.supplierName.ifBlank { "—" })
                if (item.supplierPhone.isNotBlank()) add("رقم الهاتف" to FormatUtils.ltr(item.supplierPhone))
                if (item.supplierEmail.isNotBlank()) add("البريد الإلكتروني" to FormatUtils.ltr(item.supplierEmail))
                if (item.supplierAddress.isNotBlank()) add("العنوان" to item.supplierAddress)
            }
            y = drawKeyValueTable(canvas, paint, supplierRows, y, titleTypeface, bodyTypeface)

            // 5. Optional Notes Section
            if (p.notes.isNotBlank() && y < PAGE_HEIGHT - 120f) {
                y += 16f
                y = drawSectionHeader(canvas, paint, "ملاحظات إضافية", y, titleTypeface)
                val noteLayout = buildLayout(
                    text = p.notes.trim(),
                    width = (CONTENT_WIDTH - 24f).toInt().coerceAtLeast(100),
                    typeface = bodyTypeface,
                    sizeSp = 10f,
                    color = COLOR_TEXT_MAIN,
                    isBold = false,
                    align = Layout.Alignment.ALIGN_NORMAL,
                    rtl = true
                )
                val noteH = noteLayout.height + 20f
                val noteRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, (y + noteH).coerceAtMost(PAGE_HEIGHT - 56f))
                paint.color = COLOR_BG_ALT
                canvas.drawRoundRect(noteRect, 10f, 10f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 0.9f
                paint.color = COLOR_BORDER
                canvas.drawRoundRect(noteRect, 10f, 10f, paint)
                paint.style = Paint.Style.FILL
                canvas.save()
                canvas.clipRect(noteRect)
                canvas.translate(noteRect.left + 12f, noteRect.top + 10f)
                noteLayout.draw(canvas)
                canvas.restore()
            }

            // 6. Footer
            val footerY = PAGE_HEIGHT - 38f
            paint.color = COLOR_BORDER
            canvas.drawLine(MARGIN, footerY, PAGE_WIDTH - MARGIN, footerY, paint)
            drawRtlParagraph(
                canvas = canvas,
                text = "تم إنشاء هذا التقرير تلقائيًا عبر تطبيق نهبل فارما • صفحة 1 من 1",
                x = MARGIN,
                y = footerY + 8f,
                width = CONTENT_WIDTH,
                typeface = bodyTypeface,
                sizeSp = 8.5f,
                color = COLOR_TEXT_MUTED,
                align = Layout.Alignment.ALIGN_CENTER
            )

            document.finishPage(page)

            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
            outFile
        } finally {
            document.close()
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun drawSectionHeader(
        canvas: Canvas,
        paint: Paint,
        title: String,
        startY: Float,
        typeface: Typeface
    ): Float {
        val h = 26f
        val rect = RectF(MARGIN, startY, PAGE_WIDTH - MARGIN, startY + h)
        paint.color = COLOR_SLATE
        canvas.drawRoundRect(rect, 6f, 6f, paint)
        // Right emerald accent strip
        paint.color = COLOR_PRIMARY
        canvas.drawRoundRect(RectF(rect.right - 6f, rect.top, rect.right, rect.bottom), 3f, 3f, paint)
        drawRtlParagraph(
            canvas = canvas,
            text = title,
            x = rect.left + 10f,
            y = rect.top + 5f,
            width = rect.width() - 24f,
            typeface = typeface,
            sizeSp = 10.5f,
            color = COLOR_WHITE,
            isBold = true
        )
        return startY + h + 4f
    }

    private fun drawKeyValueTable(
        canvas: Canvas,
        paint: Paint,
        rows: List<Pair<String, String>>,
        startY: Float,
        labelTypeface: Typeface,
        valueTypeface: Typeface
    ): Float {
        var y = startY
        val labelColW = 165f
        val valueColW = CONTENT_WIDTH - labelColW
        val tableRight = PAGE_WIDTH - MARGIN
        val labelLeft = tableRight - labelColW
        val valueLeft = MARGIN
        val padH = 10f
        val padV = 7f

        val tableTop = y
        rows.forEachIndexed { idx, (label, value) ->
            val labelLayout = buildLayout(
                text = label,
                width = (labelColW - padH * 2f).toInt().coerceAtLeast(40),
                typeface = labelTypeface,
                sizeSp = 9.5f,
                color = COLOR_TEXT_MAIN,
                isBold = true,
                rtl = true
            )
            val valLayout = buildLayout(
                text = value,
                width = (valueColW - padH * 2f).toInt().coerceAtLeast(40),
                typeface = valueTypeface,
                sizeSp = 9.5f,
                color = COLOR_TEXT_MAIN,
                isBold = false,
                rtl = true
            )
            val rowH = maxOf(labelLayout.height, valLayout.height) + padV * 2f

            // Alternating row background
            paint.color = if (idx % 2 == 0) COLOR_WHITE else COLOR_BG_ALT
            canvas.drawRect(MARGIN, y, tableRight, y + rowH, paint)

            // Label column soft tint
            paint.color = if (idx % 2 == 0) COLOR_PRIMARY_LIGHT else Color.parseColor("#DAEBE4")
            canvas.drawRect(labelLeft, y, tableRight, y + rowH, paint)

            // Draw label
            canvas.save()
            canvas.translate(labelLeft + padH, y + (rowH - labelLayout.height) / 2f)
            labelLayout.draw(canvas)
            canvas.restore()

            // Draw value
            canvas.save()
            canvas.translate(valueLeft + padH, y + (rowH - valLayout.height) / 2f)
            valLayout.draw(canvas)
            canvas.restore()

            // Horizontal divider
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.7f
            canvas.drawLine(MARGIN, y + rowH, tableRight, y + rowH, paint)

            y += rowH
        }

        // Outer border & vertical column divider
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f
        paint.color = COLOR_BORDER
        canvas.drawRect(MARGIN, tableTop, tableRight, y, paint)
        canvas.drawLine(labelLeft, tableTop, labelLeft, y, paint)
        paint.style = Paint.Style.FILL

        return y
    }

    private fun drawRtlParagraph(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        typeface: Typeface,
        sizeSp: Float,
        color: Int,
        isBold: Boolean = false,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        maxLines: Int = Int.MAX_VALUE
    ): Float {
        val layout = buildLayout(text, width.toInt().coerceAtLeast(20), typeface, sizeSp, color, isBold, align, rtl = true, maxLines = maxLines)
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }

    private fun drawTextInRect(
        canvas: Canvas,
        text: String,
        rect: RectF,
        typeface: Typeface,
        sizeSp: Float,
        color: Int,
        isBold: Boolean,
        align: Layout.Alignment,
        rtl: Boolean
    ) {
        val layout = buildLayout(text, rect.width().toInt().coerceAtLeast(20), typeface, sizeSp, color, isBold, align, rtl)
        canvas.save()
        canvas.translate(rect.left, rect.top)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun buildLayout(
        text: String,
        width: Int,
        typeface: Typeface,
        sizeSp: Float,
        color: Int,
        isBold: Boolean = false,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        rtl: Boolean = true,
        maxLines: Int = Int.MAX_VALUE
    ): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = sizeSp
            this.typeface = if (isBold) Typeface.create(typeface, Typeface.BOLD) else typeface
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width)
            .setAlignment(align)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setIncludePad(false)
            .setLineSpacing(1.5f, 1.05f)
            .setMaxLines(maxLines)
            .build()
    }

    private fun drawBitmapFitCenter(canvas: Canvas, bitmap: Bitmap, bounds: RectF) {
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(bounds.width() / bw, bounds.height() / bh)
        val dw = bw * scale
        val dh = bh * scale
        val left = bounds.left + (bounds.width() - dw) / 2f
        val top = bounds.top + (bounds.height() - dh) / 2f
        canvas.drawBitmap(bitmap, null, RectF(left, top, left + dw, top + dh), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun statusColors(level: AlertLevel): Pair<Int, Int> = when (level) {
        AlertLevel.VALID -> Color.parseColor("#0E7A56") to Color.parseColor("#E3F5EE")
        AlertLevel.EARLY -> Color.parseColor("#9A5B00") to Color.parseColor("#FFF3DC")
        AlertLevel.IMPORTANT -> Color.parseColor("#C24E08") to Color.parseColor("#FFEAE0")
        AlertLevel.URGENT, AlertLevel.CRITICAL -> Color.parseColor("#B3261E") to Color.parseColor("#FDECEB")
        AlertLevel.EXPIRED -> Color.parseColor("#7D1119") to Color.parseColor("#F8DCE0")
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9\u0600-\u06FF_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return cleaned.take(32).ifBlank { "product" }
    }
}
