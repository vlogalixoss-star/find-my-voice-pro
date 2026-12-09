package com.example.core.card

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.core.crypto.RecoveryCrypto
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PrintableRecoveryCardData(
    val appName: String = "Find My Voice Pro",
    val deviceName: String,
    val deviceId: String,
    val recoveryCode: String,
    val createdAtEpochMs: Long,
    val wakeWordLabel: String
)

/**
 * Renders a high-contrast, black-and-white friendly A4 Recovery Sheet + Cut-Out Wallet Card
 * as a real PDF document for saving via SAF, printing via Android PrintManager, or secure sharing.
 */
object RecoveryCardPdfPrinter {

    // Standard A4 in 72 DPI PostScript points: 595 x 842
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842

    fun createPdfDocument(data: PrintableRecoveryCardData): PdfDocument {
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, 1).create()
        val page = pdf.startPage(pageInfo)
        drawA4RecoverySheet(page.canvas, data)
        pdf.finishPage(page)
        return pdf
    }

    fun writePdfToStream(data: PrintableRecoveryCardData, outputStream: OutputStream) {
        val pdf = createPdfDocument(data)
        try {
            pdf.writeTo(outputStream)
        } finally {
            pdf.close()
        }
    }

    fun createShareablePdfFile(context: Context, data: PrintableRecoveryCardData): Uri {
        val dir = File(context.cacheDir, "recovery_cards").apply { mkdirs() }
        val file = File(dir, "FindMyVoicePro_RecoveryCard_${data.deviceId}.pdf")
        FileOutputStream(file).use { out ->
            writePdfToStream(data, out)
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun launchSharePdfIntent(context: Context, uri: Uri, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun printRecoveryCard(context: Context, data: PrintableRecoveryCardData): Boolean {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = "${data.appName} - ${data.deviceName}"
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
                val info = PrintDocumentInfo.Builder("RecoveryCard_${data.deviceId}.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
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
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        writePdfToStream(data, out)
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                    } else {
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
        return true
    }

    private fun drawA4RecoverySheet(canvas: Canvas, data: PrintableRecoveryCardData) {
        canvas.drawColor(Color.WHITE)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 12f
        }
        val sectionHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f
        }
        val monoCodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 18f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        val warningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(data.createdAtEpochMs))

        // Header
        canvas.drawText("FIND MY VOICE PRO — PHONE IDENTITY & RECOVERY CARD", 40f, 52f, titlePaint)
        canvas.drawText("بطاقة تعريف الهاتف واسترداده عن بُعد | Keep offline in a safe place", 40f, 72f, subtitlePaint)
        canvas.drawLine(40f, 84f, 555f, 84f, borderPaint)

        // Main Info Box
        canvas.drawRect(40f, 100f, 555f, 305f, borderPaint)
        canvas.drawText("Device Name / اسم الجهاز:  ${data.deviceName}", 56f, 128f, sectionHeaderPaint)
        canvas.drawText("Device ID:  ${data.deviceId}", 56f, 150f, bodyPaint)
        canvas.drawText("Wake Word / كلمة النداء:  ${data.wakeWordLabel}", 56f, 168f, bodyPaint)
        canvas.drawText("Created / تاريخ الإنشاء:  $dateStr", 56f, 186f, bodyPaint)

        canvas.drawText("SECRET RECOVERY CODE / كود الاسترداد السري:", 56f, 218f, sectionHeaderPaint)
        canvas.drawRect(56f, 226f, 365f, 260f, borderPaint)
        canvas.drawText(RecoveryCrypto.formatCodeForDisplay(data.recoveryCode), 68f, 249f, monoCodePaint)

        canvas.drawText("⚠ هذا الكود سري. لا تشاركه مع أي شخص.", 56f, 282f, warningPaint)
        canvas.drawText("SECRET CODE — Do not share with anyone.", 56f, 297f, bodyPaint)

        // QR Code on right side of Main Info Box
        val qrPayload = RecoveryCrypto.buildQrPayload(data.deviceId, data.recoveryCode)
        val qrBmp: Bitmap = QrCodeHelper.generateQrBitmap(qrPayload, 260, Color.BLACK, Color.WHITE)
        canvas.drawBitmap(qrBmp, null, Rect(395, 114, 539, 258), null)
        canvas.drawText("Scan + Sign In to Recover", 402f, 274f, bodyPaint)

        // Instructions Section
        canvas.drawText("IMPORTANT RECOVERY INSTRUCTIONS / تعليمات الحفظ والاستخدام", 40f, 338f, sectionHeaderPaint)
        val instructions = listOf(
            "• Keep this sheet outside your phone (paper safe / locked drawer).",
            "• احتفظ بهذا الكود في مكان آمن خارج هاتفك واكتبه على ورقة لا تضيع.",
            "• To recover a lost phone from another phone:",
            "  1. Open Find My Voice Pro on another phone & sign in with your username.",
            "  2. Select 'Recover My Phone' (استعادة هاتفي المفقود).",
            "  3. Enter the Recovery Code above or scan the QR Code.",
            "  4. View last known GPS location & send remote sound alerts if online.",
            "• Warning: Anyone who obtains this code may attempt recovery access.",
            "  Revoke and rotate the code immediately inside the app if compromised."
        )
        var y = 360f
        for (line in instructions) {
            canvas.drawText(line, 44f, y, bodyPaint)
            y += 18f
        }

        // Cut-out Wallet Card at bottom
        canvas.drawText("✂ CUT-OUT WALLET CARD / بطاقة جيب صغيرة قابلة للقص", 40f, 548f, subtitlePaint)
        canvas.drawRect(40f, 560f, 380f, 770f, dashedPaint)
        canvas.drawRect(48f, 568f, 372f, 762f, borderPaint)

        canvas.drawText(data.appName, 60f, 592f, sectionHeaderPaint)
        canvas.drawText("Device: ${data.deviceName.take(28)}", 60f, 612f, bodyPaint)
        canvas.drawText("ID: ${data.deviceId}", 60f, 628f, bodyPaint)
        canvas.drawText("Recovery Code:", 60f, 652f, sectionHeaderPaint)
        canvas.drawText(RecoveryCrypto.formatCodeForDisplay(data.recoveryCode), 60f, 672f, Paint(monoCodePaint).apply { textSize = 13.5f })
        canvas.drawText("هذا الكود سري. لا تشاركه مع أي شخص.", 60f, 700f, warningPaint)
        canvas.drawText("Keep outside phone • Use on Recover My Phone", 60f, 718f, bodyPaint)
        canvas.drawText("Created: $dateStr", 60f, 738f, bodyPaint)

        canvas.drawBitmap(qrBmp, null, Rect(276, 652, 362, 738), null)
    }
}
