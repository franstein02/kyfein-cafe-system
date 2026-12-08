package com.example.kyfein_frontend.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.kyfein_frontend.data.model.PrintableOrderData
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

/**
 * Native Android PDF & Thermal Print Service (58mm / 80mm Customer Bill, Kitchen Checker,
 * and A4 4-up Table QR Cards) via Android PrintManager + ZXing QR generator.
 */
object ThermalPrintService {

    private val idrFmt = NumberFormat.getNumberInstance(Locale("id", "ID"))
    private val dateTimeFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    private fun rp(amount: Double): String = "Rp ${idrFmt.format(amount.toLong())}"

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    fun printCustomerBill(context: Context, data: PrintableOrderData, paperMm: Int = 58) {
        val bytes = buildCustomerBillPdf(data, paperMm)
        dispatchPrint(context, "Bill_${data.nomorTransaksi}", bytes)
    }

    fun printKitchenChecker(
        context: Context,
        data: PrintableOrderData,
        paperMm: Int = 58,
        kitchenOnly: Boolean = true
    ) {
        val bytes = buildKitchenCheckerPdf(data, paperMm, kitchenOnly)
        dispatchPrint(context, "Checker_${data.nomorTransaksi}", bytes)
    }

    fun printTableQrCodes(context: Context, tables: List<String>, serverOrigin: String) {
        val bytes = buildTableQrPdf(tables, serverOrigin)
        dispatchPrint(context, "QR_Meja_Kyfein", bytes)
    }

    private fun dispatchPrint(context: Context, jobName: String, pdfBytes: ByteArray) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileOutputStream(destination.fileDescriptor).use { it.write(pdfBytes) }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }

    private fun buildCustomerBillPdf(data: PrintableOrderData, paperMm: Int): ByteArray {
        // 1 mm = 2.83465 pt
        val widthPt = if (paperMm == 80) 227 else 164
        val margin = 11f
        val baseSize = if (paperMm == 80) 9.5f else 8f
        val smallSize = if (paperMm == 80) 8.2f else 7f
        val lineHeight = baseSize + 4.5f
        val estimatedHeight = (240 + data.items.size * 38 + (if (!data.catatanPesanan.isNullOrBlank()) 30 else 0))

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, estimatedHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val centerBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = if (paperMm == 80) 14f else 12f
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
        }
        val centerSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = smallSize
            color = Color.DKGRAY
            textAlign = Paint.Align.CENTER
        }
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = baseSize
            color = Color.BLACK
        }
        val leftBold = Paint(leftPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rightPaint = Paint(leftPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBold = Paint(leftBold).apply { textAlign = Paint.Align.RIGHT }
        val dashPaint = Paint().apply {
            color = Color.GRAY
            strokeWidth = 0.7f
            pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
        }

        var y = margin + 12f
        val cx = widthPt / 2f
        val rightX = widthPt - margin

        fun drawDash() {
            y += 4f
            c.drawLine(margin, y, rightX, y, dashPaint)
            y += 10f
        }

        fun drawKv(label: String, value: String, boldVal: Boolean = false) {
            c.drawText(label, margin, y, leftPaint)
            c.drawText(value, rightX, y, if (boldVal) rightBold else rightPaint)
            y += lineHeight
        }

        c.drawText("KYFEIN CAFE", cx, y, centerBold)
        y += lineHeight
        c.drawText("BILL CUSTOMER", cx, y, centerSub)
        y += 4f
        drawDash()

        val dt = RtdbClient.parseLocalDateTime(data.waktuTransaksi)
        drawKv("No. Bill", data.nomorTransaksi)
        drawKv("Tanggal", dt?.format(dateTimeFmt) ?: data.waktuTransaksi.take(16))
        drawKv(
            "No. Meja",
            if (data.nomorMeja.isNullOrBlank()) "Takeaway / Kasir" else "Meja ${data.nomorMeja}",
            boldVal = true
        )
        drawKv("Kasir", data.namaKasir)
        drawDash()

        for (item in data.items) {
            c.drawText(item.namaMenu.take(if (paperMm == 80) 34 else 24), margin, y, leftBold)
            y += lineHeight
            c.drawText("${item.qty} x ${rp(item.hargaSatuan)}", margin, y, leftPaint)
            c.drawText(rp(item.subtotal), rightX, y, rightPaint)
            y += lineHeight
            if (!item.catatan.isNullOrBlank()) {
                val notePaint = Paint(leftPaint).apply { textSize = smallSize; color = Color.DKGRAY }
                c.drawText("  * ${item.catatan.take(if (paperMm == 80) 36 else 25)}", margin, y, notePaint)
                y += smallSize + 3.5f
            }
        }
        drawDash()

        drawKv("Subtotal", rp(data.subtotalHarga))
        if (data.diskon > 0) {
            drawKv("Diskon", "- ${rp(data.diskon)}")
        }
        val totalPaintL = Paint(leftBold).apply { textSize = baseSize + 1.5f }
        val totalPaintR = Paint(rightBold).apply { textSize = baseSize + 1.5f }
        c.drawText("TOTAL", margin, y, totalPaintL)
        c.drawText(rp(data.totalHarga), rightX, y, totalPaintR)
        y += lineHeight + 2f
        drawDash()

        drawKv("Metode Bayar", data.metodeBayarLabel, boldVal = true)
        if (data.metodeBayar.equals("cash", ignoreCase = true)) {
            if (data.uangDiterima != null) drawKv("Tunai", rp(data.uangDiterima))
            if (data.kembalian != null) drawKv("Kembalian", rp(data.kembalian), boldVal = true)
        } else {
            drawKv("Status", "LUNAS (Terkonfirmasi)", boldVal = true)
        }
        if (!data.catatanPesanan.isNullOrBlank()) {
            c.drawText("Catatan: ${data.catatanPesanan.take(30)}", margin, y, leftPaint)
            y += lineHeight
        }
        drawDash()

        c.drawText("Terima kasih telah berkunjung!", cx, y, centerSub)
        y += smallSize + 3f
        c.drawText("Selamat menikmati pesanan Anda.", cx, y, centerSub)

        doc.finishPage(page)
        return ByteArrayOutputStream().use { bos ->
            doc.writeTo(bos)
            doc.close()
            bos.toByteArray()
        }
    }

    private fun buildKitchenCheckerPdf(
        data: PrintableOrderData,
        paperMm: Int,
        kitchenOnly: Boolean
    ): ByteArray {
        val items = if (kitchenOnly && data.kitchenItems.isNotEmpty()) data.kitchenItems else data.items
        val isKitchen = kitchenOnly && data.kitchenItems.isNotEmpty()
        val widthPt = if (paperMm == 80) 227 else 164
        val margin = 11f
        val baseSize = if (paperMm == 80) 9.5f else 8f
        val lineHeight = baseSize + 5f
        val estimatedHeight = (200 + items.size * 34 + (if (!data.catatanPesanan.isNullOrBlank()) 44 else 0))

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, estimatedHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val boxPaint = Paint().apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
            strokeWidth = 1.2f
        }
        val centerBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = if (paperMm == 80) 13f else 11f
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
        }
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = baseSize
            color = Color.BLACK
        }
        val leftBold = Paint(leftPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rightPaint = Paint(leftPaint).apply { textAlign = Paint.Align.RIGHT }
        val cx = widthPt / 2f
        val rightX = widthPt - margin

        var y = margin
        val boxRect = RectF(margin, y, rightX, y + 36f)
        c.drawRect(boxRect, boxPaint)
        c.drawText(if (isKitchen) "CHECKER KITCHEN" else "CHECKER PESANAN", cx, y + 14f, Paint(centerBold).apply { textSize = baseSize })
        val mejaLabel = if (data.nomorMeja.isNullOrBlank()) "TAKEAWAY / KASIR" else "MEJA ${data.nomorMeja.uppercase()}"
        c.drawText(mejaLabel, cx, y + 30f, centerBold)
        y += 48f

        val dt = RtdbClient.parseLocalDateTime(data.waktuTransaksi)
        fun kv(l: String, v: String) {
            c.drawText(l, margin, y, leftPaint)
            c.drawText(v, rightX, y, rightPaint)
            y += lineHeight
        }
        kv("No. Pesanan", data.nomorTransaksi)
        kv("Tanggal", dt?.format(dateFmt) ?: data.waktuTransaksi.take(10))
        kv("Jam", dt?.format(timeFmt) ?: data.waktuTransaksi.drop(11).take(5))
        kv("Jumlah Menu", "${items.size} menu (${items.sumOf { it.qty }} porsi)")

        c.drawLine(margin, y, rightX, y, boxPaint)
        y += 12f

        for (item in items) {
            c.drawText("${item.qty}x ${item.namaMenu.take(if (paperMm == 80) 28 else 20)}", margin, y, leftBold)
            y += lineHeight
            if (!item.catatan.isNullOrBlank()) {
                c.drawText("  NOTE: ${item.catatan.take(if (paperMm == 80) 30 else 21)}", margin, y, leftPaint)
                y += lineHeight
            }
            c.drawLine(margin, y - 4f, rightX, y - 4f, Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f })
            y += 4f
        }

        if (!data.catatanPesanan.isNullOrBlank()) {
            y += 4f
            c.drawRect(RectF(margin, y, rightX, y + 28f), boxPaint)
            c.drawText("NOTE PESANAN:", margin + 4f, y + 11f, leftBold)
            c.drawText(data.catatanPesanan.take(28), margin + 4f, y + 23f, leftPaint)
            y += 38f
        }

        c.drawLine(margin, y, rightX, y, boxPaint)
        y += 12f
        c.drawText("Kasir: ${data.namaKasir}", cx, y, Paint(centerBold).apply { textSize = baseSize - 1f })

        doc.finishPage(page)
        return ByteArrayOutputStream().use { bos ->
            doc.writeTo(bos)
            doc.close()
            bos.toByteArray()
        }
    }

    private fun buildTableQrPdf(tables: List<String>, serverOrigin: String): ByteArray {
        val doc = PdfDocument()
        // A4 in points: 595 x 842
        val pageW = 595
        val pageH = 842
        val cardW = 255f
        val cardH = 360f
        val marginX = 32f
        val marginY = 44f
        val gapX = 21f
        val gapY = 34f
        val pageCount = ceil(tables.size / 4.0).toInt().coerceAtLeast(1)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#1B4332")
            strokeWidth = 2f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 18f
            color = Color.parseColor("#1B4332")
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            color = Color.DKGRAY
            textAlign = Paint.Align.CENTER
        }
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8EFEA")
        }
        val mejaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 16f
            color = Color.parseColor("#1B4332")
            textAlign = Paint.Align.CENTER
        }

        for (p in 0 until pageCount) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, p + 1).create())
            val canvas: Canvas = page.canvas
            val chunk = tables.drop(p * 4).take(4)
            chunk.forEachIndexed { idx, meja ->
                val col = idx % 2
                val row = idx / 2
                val left = marginX + col * (cardW + gapX)
                val top = marginY + row * (cardH + gapY)
                val cx = left + cardW / 2f

                canvas.drawRoundRect(RectF(left, top, left + cardW, top + cardH), 12f, 12f, borderPaint)
                canvas.drawText("KYFEIN CAFE", cx, top + 34f, titlePaint)
                canvas.drawText("SCAN QR UNTUK LIHAT & PESAN MENU", cx, top + 52f, subPaint)

                val url = "${serverOrigin.trimEnd('/')}/order?meja=$meja"
                val qrBmp = generateQrBitmap(url, 350)
                val qrRect = RectF(cx - 88f, top + 66f, cx + 88f, top + 242f)
                canvas.drawBitmap(qrBmp, null, qrRect, null)
                qrBmp.recycle()

                canvas.drawRoundRect(RectF(cx - 72f, top + 258f, cx + 72f, top + 290f), 16f, 16f, pillBg)
                canvas.drawText("MEJA ${meja.uppercase()}", cx, top + 280f, mejaPaint)

                canvas.drawText("Pembayaran dilakukan di Kasir", cx, top + 318f, subPaint)
                canvas.drawText("dengan menyebutkan nomor meja", cx, top + 332f, subPaint)
            }
            doc.finishPage(page)
        }

        return ByteArrayOutputStream().use { bos ->
            doc.writeTo(bos)
            doc.close()
            bos.toByteArray()
        }
    }
}
