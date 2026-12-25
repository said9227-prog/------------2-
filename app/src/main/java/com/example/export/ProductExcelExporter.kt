package com.example.export

import android.content.Context
import android.graphics.Bitmap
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a genuine, standards-compliant Microsoft Excel (.xlsx / OOXML) workbook
 * with zero bloated third-party JARs:
 *  - Native RTL sheet view (`rightToLeft="1"`) for flawless Arabic display
 *  - Branded emerald title banner, section headers, borders, zebra rows, wrapText
 *  - Color-coded expiry status cell
 *  - Auto-fitted column widths and row heights based on content length & line count
 *  - Embedded compressed product JPEG image inside `xl/media/product_image.jpg` anchored cleanly via DrawingML
 *  - Safe XML escaping & spreadsheet formula-injection protection
 */
object ProductExcelExporter {

    private const val EMU_PER_PIXEL = 9525L

    private data class CellSpec(
        val col: Int, // 0-based
        val text: String,
        val styleId: Int,
        val isNumeric: Boolean = false
    )

    private data class RowSpec(
        val cells: List<CellSpec>,
        val heightPt: Double
    )

    suspend fun exportProductExcel(
        context: Context,
        item: ProductListItem,
        settings: ExpiryAlertSettingsEntity,
        mediaStorage: MediaStorageManager
    ): File = withContext(Dispatchers.IO) {
        mediaStorage.cleanupExportsCache()

        val p = item.product
        val eval = ExpiryEvaluator.evaluate(p.expiryDateEpochDay, settings)
        val safeName = sanitizeFileName(p.nameEn.ifBlank { p.nameAr }.ifBlank { "product_${p.id}" })
        val outFile = File(mediaStorage.exportsDir, "nahbal_${safeName}_${p.id}.xlsx")

        // Prepare embedded product image (JPEG)
        val imgBmp = mediaStorage.decodeImageForExport(p.imagePath, maxDim = 900)
        var imageBytes: ByteArray? = null
        var imgWidthPx = 0
        var imgHeightPx = 0
        if (imgBmp != null) {
            val baos = ByteArrayOutputStream()
            if (imgBmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)) {
                imageBytes = baos.toByteArray()
                imgWidthPx = imgBmp.width
                imgHeightPx = imgBmp.height
            }
            imgBmp.recycle()
        }
        val hasImage = imageBytes != null && imageBytes.isNotEmpty()

        val strengthText = FormatUtils.formatStrength(p.strengthValue, p.strengthUnit)
            .replace("\u2066", "").replace("\u2069", "")
            .ifBlank { "غير محدد" }
        val ingredientText = buildString {
            if (p.ingredientAr.isNotBlank()) append(p.ingredientAr)
            if (p.ingredientAr.isNotBlank() && p.ingredientEn.isNotBlank()) append(" — ")
            if (p.ingredientEn.isNotBlank()) append(p.ingredientEn)
            if (p.isCompoundIngredient && p.compoundComponents.isNotBlank()) {
                append("\nالمكونات: ")
                append(p.compoundComponents.replace("|", " + "))
            }
        }.ifBlank { "غير محدد" }
        val dosageText = buildString {
            if (p.dosageFormAr.isNotBlank()) append(p.dosageFormAr)
            if (p.dosageFormAr.isNotBlank() && p.dosageFormEn.isNotBlank()) append(" — ")
            if (p.dosageFormEn.isNotBlank()) append(p.dosageFormEn)
        }.ifBlank { "غير محدد" }
        val originText = p.countryOfOrigin.trim().let {
            if (it.isEmpty()) "غير محدد"
            else "${OriginCountries.flagFor(it)} $it".trim()
        }
        val expiryDateStr = p.expiryDateEpochDay?.let { DateUtils.formatFullDate(it) } ?: "غير محدد"
        val expiryStatusStr = if (eval.daysRemaining == null) {
            "بدون تاريخ محدد"
        } else {
            "${eval.level.labelAr} — ${DateUtils.formatRemainingArabic(eval.daysRemaining)}"
        }
        val quotationDateStr = p.quotationDateEpochDay?.let { DateUtils.formatFullDate(it) } ?: "غير محدد"
        val generatedAt = DateUtils.formatDateTime(System.currentTimeMillis())

        val expiryStyleId = when (eval.level) {
            AlertLevel.VALID -> 7
            AlertLevel.EARLY, AlertLevel.IMPORTANT -> 8
            AlertLevel.URGENT, AlertLevel.CRITICAL, AlertLevel.EXPIRED -> 9
        }

        // Columns: A = البيان (Field), B = القيمة (Value), C = صورة الصنف (Image Column if image exists)
        val dataPairs = mutableListOf<Triple<String, String, Int>>()
        dataPairs += Triple("اسم الصنف (عربي)", p.nameAr.ifBlank { "—" }, 5)
        dataPairs += Triple("اسم الصنف (إنجليزي)", p.nameEn.ifBlank { "—" }, 5)
        dataPairs += Triple("المادة العلمية", ingredientText, 5)
        dataPairs += Triple("تركيز العلاج والوحدة", strengthText, 5)
        dataPairs += Triple("الشكل العلاجي", dosageText, 5)
        dataPairs += Triple("بلد المنشأ", originText, 5)
        dataPairs += Triple("الكمية المتوفرة", FormatUtils.formatNumber(p.quantity), 10)
        dataPairs += Triple("السعر", FormatUtils.formatNumber(p.price), 11)
        dataPairs += Triple("العملة", "${item.currencyFlag} ${p.currencyCode}".trim(), 5)
        dataPairs += Triple("تاريخ انتهاء الصلاحية", expiryDateStr, 12)
        dataPairs += Triple("حالة الصلاحية", expiryStatusStr, expiryStyleId)
        dataPairs += Triple("تاريخ عرض السعر", quotationDateStr, 12)

        val supplierPairs = mutableListOf<Pair<String, String>>()
        supplierPairs += "اسم المورد" to item.supplierName.ifBlank { "—" }
        if (item.supplierPhone.isNotBlank()) supplierPairs += "رقم الهاتف" to item.supplierPhone
        if (item.supplierEmail.isNotBlank()) supplierPairs += "البريد الإلكتروني" to item.supplierEmail
        if (item.supplierAddress.isNotBlank()) supplierPairs += "العنوان" to item.supplierAddress

        val notesText = p.notes.trim()

        // Build rows (1-based indexing in XML)
        val rows = mutableListOf<RowSpec>()
        // Row 1: Title Banner (merged A1:C1 or A1:B1)
        rows += RowSpec(
            cells = listOf(CellSpec(0, "نهبل فارما — بطاقة بيانات الصنف الدوائي", 1)),
            heightPt = 36.0
        )
        // Row 2: Subtitle / timestamp (merged)
        rows += RowSpec(
            cells = listOf(CellSpec(0, "تاريخ التقرير: $generatedAt", 2)),
            heightPt = 22.0
        )
        // Row 3: Section Header — Pharmaceutical Specs
        rows += RowSpec(
            cells = buildList {
                add(CellSpec(0, "المواصفات الدوائية والمخزون", 3))
                if (hasImage) add(CellSpec(2, "صورة الصنف", 3))
            },
            heightPt = 26.0
        )

        // Rows 4..(3 + dataPairs.size)
        dataPairs.forEachIndexed { idx, (label, value, valueStyle) ->
            val alt = idx % 2 == 1
            val labelStyle = if (alt) 4 else 4
            val effectiveValStyle = when (valueStyle) {
                5 -> if (alt) 6 else 5
                else -> valueStyle
            }
            val isNum = valueStyle == 10 || valueStyle == 11
            val lineCount = maxOf(countLines(label, 24), countLines(value, 38))
            rows += RowSpec(
                cells = listOf(
                    CellSpec(0, label, labelStyle),
                    CellSpec(1, value, effectiveValStyle, isNumeric = isNum)
                ),
                heightPt = (lineCount * 19.0 + 10.0).coerceAtLeast(24.0)
            )
        }

        // Supplier Section Header
        val supplierHeaderRowIdx = rows.size + 1
        rows += RowSpec(
            cells = listOf(CellSpec(0, "بيانات المورد", 3)),
            heightPt = 26.0
        )
        supplierPairs.forEachIndexed { idx, (label, value) ->
            val lineCount = maxOf(countLines(label, 24), countLines(value, 38))
            rows += RowSpec(
                cells = listOf(
                    CellSpec(0, label, 4),
                    CellSpec(1, value, if (idx % 2 == 1) 6 else 5)
                ),
                heightPt = (lineCount * 19.0 + 10.0).coerceAtLeast(24.0)
            )
        }

        // Optional Notes Section
        var notesHeaderRowIdx = -1
        if (notesText.isNotEmpty()) {
            notesHeaderRowIdx = rows.size + 1
            rows += RowSpec(
                cells = listOf(CellSpec(0, "ملاحظات إضافية", 3)),
                heightPt = 26.0
            )
            val lines = countLines(notesText, 64)
            rows += RowSpec(
                cells = listOf(CellSpec(0, notesText, 5)),
                heightPt = (lines * 19.0 + 14.0).coerceAtLeast(32.0)
            )
        }

        // Auto-fit column widths (in Excel character units)
        val colAWidth = (dataPairs.maxOf { it.first.length } + 8).coerceIn(24, 34).toDouble()
        val colBWidth = (maxOf(
            dataPairs.maxOf { longestLineLength(it.second) },
            supplierPairs.maxOf { longestLineLength(it.second) }
        ) + 10).coerceIn(30, 56).toDouble()
        val colCWidth = if (hasImage) 36.0 else 0.0

        val lastColLetter = if (hasImage) "C" else "B"

        // Merge regions
        val merges = mutableListOf<String>()
        merges += "A1:${lastColLetter}1"
        merges += "A2:${lastColLetter}2"
        merges += "A3:B3"
        merges += "A$supplierHeaderRowIdx:${lastColLetter}$supplierHeaderRowIdx"
        if (notesHeaderRowIdx > 0) {
            merges += "A$notesHeaderRowIdx:${lastColLetter}$notesHeaderRowIdx"
            val noteBodyRow = notesHeaderRowIdx + 1
            merges += "A$noteBodyRow:${lastColLetter}$noteBodyRow"
        }
        val imageEndRow = 3 + dataPairs.size // 1-based inclusive row covering spec table height
        if (hasImage) {
            merges += "C4:C$imageEndRow"
        }

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(hasImage))
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zip, "docProps/app.xml", buildAppXml())
            writeZipEntry(zip, "docProps/core.xml", buildCoreXml(p.nameAr.ifBlank { p.nameEn }))
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml())
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
            writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
            writeZipEntry(
                zip,
                "xl/worksheets/sheet1.xml",
                buildSheetXml(rows, colAWidth, colBWidth, colCWidth, merges, hasImage)
            )
            if (hasImage) {
                writeZipEntry(zip, "xl/worksheets/_rels/sheet1.xml.rels", buildSheetRelsXml())
                writeZipEntry(zip, "xl/drawings/drawing1.xml", buildDrawingXml(imgWidthPx, imgHeightPx, imageEndRow))
                writeZipEntry(zip, "xl/drawings/_rels/drawing1.xml.rels", buildDrawingRelsXml())
                zip.putNextEntry(ZipEntry("xl/media/product_image.jpg"))
                zip.write(imageBytes!!)
                zip.closeEntry()
            }
        }

        outFile
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(hasImage: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (hasImage) append("""<Default Extension="jpg" ContentType="image/jpeg"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        if (hasImage) {
            append("""<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
        }
        append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
        append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        append("""</Types>""")
    }

    private fun buildRootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
</Relationships>"""

    private fun buildAppXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">
  <Application>Nahbal Pharma</Application>
</Properties>"""

    private fun buildCoreXml(title: String): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
  <dc:title>${xmlEscape(title)}</dc:title>
  <dc:creator>نهبل فارما</dc:creator>
</cp:coreProperties>"""

    private fun buildWorkbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="بيانات الصنف" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

    private fun buildWorkbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    /**
     * Styles index map:
     * 0: default
     * 1: title banner (white bold 15pt on #006B5E, center)
     * 2: subtitle (dark teal italic 10pt on #E3F5EE, center)
     * 3: section header (white bold 11pt on #2B5B6C, right RTL)
     * 4: field label (dark bold 10.5pt on #E7EFED, right RTL, bordered)
     * 5: value normal (dark 10.5pt on #FFFFFF, right RTL, wrap, bordered)
     * 6: value zebra (dark 10.5pt on #F4F7F6, right RTL, wrap, bordered)
     * 7: expiry valid (green bold on #E3F5EE, center, bordered)
     * 8: expiry warning (amber bold on #FFF3DC, center, bordered)
     * 9: expiry urgent/expired (red bold on #FDECEB, center, bordered)
     * 10: quantity numeric (bold center, bordered)
     * 11: price numeric (#,##0.00 bold emerald center, bordered)
     * 12: date text (center bold, bordered)
     */
    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1">
    <numFmt numFmtId="164" formatCode="#,##0.##"/>
  </numFmts>
  <fonts count="8">
    <font><sz val="11"/><name val="Arial"/></font>
    <font><b/><sz val="15"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><sz val="10"/><color rgb="FF004D43"/><name val="Arial"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="10.5"/><color rgb="FF141D1B"/><name val="Arial"/></font>
    <font><sz val="10.5"/><color rgb="FF141D1B"/><name val="Arial"/></font>
    <font><b/><sz val="10.5"/><color rgb="FF0E7A56"/><name val="Arial"/></font>
    <font><b/><sz val="10.5"/><color rgb="FFB3261E"/><name val="Arial"/></font>
  </fonts>
  <fills count="8">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF006B5E"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE3F5EE"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF2B5B6C"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE7EFED"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF4F7F6"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFDECEB"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFBECBC7"/></left>
      <right style="thin"><color rgb="FFBECBC7"/></right>
      <top style="thin"><color rgb="FFBECBC7"/></top>
      <bottom style="thin"><color rgb="FFBECBC7"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="13">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="5" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="6" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="4" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="0" fontId="7" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1" readingOrder="2"/>
    </xf>
    <xf numFmtId="164" fontId="4" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center"/>
    </xf>
    <xf numFmtId="164" fontId="6" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" readingOrder="1"/>
    </xf>
  </cellXfs>
</styleSheet>"""

    private fun buildSheetXml(
        rows: List<RowSpec>,
        colAWidth: Double,
        colBWidth: Double,
        colCWidth: Double,
        merges: List<String>,
        hasImage: Boolean
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        // Native Right-To-Left view for Arabic Excel sheets!
        append("""<sheetViews><sheetView workbookViewId="0" rightToLeft="1" showGridLines="1"/></sheetViews>""")
        append("""<cols>""")
        append("""<col min="1" max="1" width="$colAWidth" customWidth="1"/>""")
        append("""<col min="2" max="2" width="$colBWidth" customWidth="1"/>""")
        if (hasImage) {
            append("""<col min="3" max="3" width="$colCWidth" customWidth="1"/>""")
        }
        append("""</cols>""")
        append("""<sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            append("""<row r="$rNum" ht="${row.heightPt}" customHeight="1">""")
            row.cells.forEach { cell ->
                val ref = "${colName(cell.col)}$rNum"
                if (cell.isNumeric && cell.text.toDoubleOrNull() != null) {
                    append("""<c r="$ref" s="${cell.styleId}"><v>${cell.text}</v></c>""")
                } else {
                    val safeText = sanitizeFormulaInjection(cell.text)
                    append("""<c r="$ref" s="${cell.styleId}" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(safeText)}</t></is></c>""")
                }
            }
            append("""</row>""")
        }
        append("""</sheetData>""")
        if (merges.isNotEmpty()) {
            append("""<mergeCells count="${merges.size}">""")
            merges.forEach { append("""<mergeCell ref="$it"/>""") }
            append("""</mergeCells>""")
        }
        if (hasImage) {
            append("""<drawing r:id="rId1"/>""")
        }
        append("""</worksheet>""")
    }

    private fun buildSheetRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>
</Relationships>"""

    private fun buildDrawingRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/product_image.jpg"/>
</Relationships>"""

    private fun buildDrawingXml(imgW: Int, imgH: Int, endRowOneBased: Int): String {
        val targetW = 240.0
        val ratio = if (imgW > 0 && imgH > 0) imgH.toDouble() / imgW.toDouble() else 1.0
        val targetH = (targetW * ratio).coerceIn(140.0, 290.0)
        val finalW = if (ratio > 0) (targetH / ratio).coerceAtMost(targetW) else targetW
        val cx = (finalW * EMU_PER_PIXEL).toLong()
        val cy = (targetH * EMU_PER_PIXEL).toLong()
        // Anchor neatly inside column C (index 2), row 4 (index 3)
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <xdr:oneCellAnchor>
    <xdr:from>
      <xdr:col>2</xdr:col>
      <xdr:colOff>114300</xdr:colOff>
      <xdr:row>3</xdr:row>
      <xdr:rowOff>114300</xdr:rowOff>
    </xdr:from>
    <xdr:ext cx="$cx" cy="$cy"/>
    <xdr:pic>
      <xdr:nvPicPr>
        <xdr:cNvPr id="2" name="ProductImage"/>
        <xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr>
      </xdr:nvPicPr>
      <xdr:blipFill>
        <a:blip r:embed="rId1"/>
        <a:stretch><a:fillRect/></a:stretch>
      </xdr:blipFill>
      <xdr:spPr>
        <a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>
        <a:prstGeom prst="roundRect"><a:avLst><a:gd name="adj" fmla="val 6000"/></a:avLst></a:prstGeom>
        <a:ln w="9525"><a:solidFill><a:srgbClr val="CFDAD6"/></a:solidFill></a:ln>
      </xdr:spPr>
    </xdr:pic>
    <xdr:clientData/>
  </xdr:oneCellAnchor>
</xdr:wsDr>"""
    }

    private fun colName(zeroBased: Int): String = ('A' + zeroBased).toString()

    private fun countLines(text: String, approxCharsPerLine: Int): Int {
        if (text.isEmpty()) return 1
        return text.split('\n').sumOf { line ->
            ((line.length + approxCharsPerLine - 1) / approxCharsPerLine).coerceAtLeast(1)
        }
    }

    private fun longestLineLength(text: String): Int =
        text.split('\n').maxOfOrNull { it.length } ?: 1

    private fun sanitizeFormulaInjection(text: String): String {
        val t = text
        return if (t.isNotEmpty() && t[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$t"
        } else {
            t
        }
    }

    private fun xmlEscape(raw: String): String = buildString(raw.length + 16) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\n', '\r', '\t' -> append(ch)
                else -> if (ch.code >= 0x20) append(ch)
            }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9\u0600-\u06FF_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return cleaned.take(32).ifBlank { "product" }
    }
}
