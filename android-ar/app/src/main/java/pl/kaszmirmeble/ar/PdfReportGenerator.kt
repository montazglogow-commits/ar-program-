package pl.kaszmirmeble.ar

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

object PdfReportGenerator {
    fun generateA4(context: Context, m: SavedMeasurement): Result<String> {
        return try {
            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = doc.startPage(pageInfo)
            val c = page.canvas

            val margin = 36f
            val maxW = (595 - 72)

            val bgHeader = Paint().apply { color = Color.parseColor("#171716") }
            c.drawRect(0f, 0f, 595f, 92f, bgHeader)

            val goldLine = Paint().apply {
                color = Color.parseColor("#C8A96E")
                strokeWidth = 2.5f
            }
            c.drawLine(0f, 92f, 595f, 92f, goldLine)

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E8CF9D")
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F5F1EB")
                textSize = 10.5f
                typeface = Typeface.DEFAULT
            }
            c.drawText("KASZMIR MEBLE — KARTA POMIARU AR (v2.3)", margin, 42f, titlePaint)
            c.drawText("Lubin / Dolny Slask · tel. 500 310 600 · info@kaszmir-meble.pl", margin, 68f, subPaint)

            val headPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#171716")
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#222220")
                textSize = 11f
                typeface = Typeface.DEFAULT
            }
            val monoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#374151")
                textSize = 9.5f
                typeface = Typeface.MONOSPACE
            }

            var y = 118f
            y = drawWrapped(c, "Projekt: ${m.name} (${m.date})", headPaint, margin, y, maxW) + 8f
            y = drawWrapped(c, "Zabudowa: ${m.kind} · Uklad: ${m.layout} · Wysokosc: ${m.heightMm} mm · Glebokosc: ${m.depthMm} mm", bodyPaint, margin, y, maxW) + 6f

            val wallsStr = m.wallsMm.mapIndexed { idx, w -> "Sciana ${('A' + idx)}: $w mm" }.joinToString(" | ")
            y = drawWrapped(c, "Wymiary scian: $wallsStr", bodyPaint, margin, y, maxW) + 6f

            val netMeters = String.format(java.util.Locale.US, "%.2f", m.netMm / 1000.0)
            y = drawWrapped(c, "Dlugosc netto zabudowy (po odjeciu zakladki naroznika): ${m.netMm} mm ($netMeters mb)", bodyPaint, margin, y, maxW) + 6f

            if (m.anglesDeg.isNotEmpty()) {
                val angStr = m.anglesDeg.mapIndexed { i, deg ->
                    val gapMm = (kotlin.math.abs(kotlin.math.tan(Math.toRadians(90.0 - deg))) * m.depthMm).let { kotlin.math.round(it).toInt() }
                    val degStr = String.format(java.util.Locale("pl", "PL"), "%.1f", deg)
                    "Naroznik ${i + 1}: $degStr\u00B0, szczelina blatu (${m.depthMm / 10} cm): ~$gapMm mm"
                }.joinToString(" | ")
                y = drawWrapped(c, "Katy naroznikow: $angStr", bodyPaint, margin, y, maxW) + 6f
            }

            y = drawWrapped(c, "Dekor: ${m.decorLabel} (${m.decorCode}) · Oswietlenie: ${m.ledLabel}", bodyPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, "Logika stolarska DRC: ${m.drcSummary}", bodyPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, "Orientacyjny koszt (zgodny z kaszmir-meble.pl): ${m.priceRange}", headPaint, margin, y, maxW) + 14f

            c.drawLine(margin, y, 595f - margin, y, goldLine)
            y += 14f

            y = drawWrapped(c, "Kod techniczny KM1| (do WhatsApp / Rozrys PRO):", headPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, m.token, monoPaint, margin, y, maxW) + 18f

            val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5A544C")
                textSize = 9.5f
                typeface = Typeface.DEFAULT
            }
            drawWrapped(
                c,
                "Uwaga: Pomiar z aplikacji Kaszmir AR ma charakter orientacyjny (+-15-20 mm). Finalny projekt i ciecie plyt 18 mm (obrzeze PUR, okucia GTV Axis Pro / Silento Pro lub opcja Blum) realizujemy po pomiarze laserowym Hilti PR 30-HVS (200 zl, 100% odliczane przy umowie).",
                footPaint,
                margin,
                755f,
                maxW
            )

            doc.finishPage(page)

            val safeName = m.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifEmpty { "pomiar" }
            val fileName = "KaszmirAR_${safeName}_${System.currentTimeMillis() % 100000}.pdf"
            val savedPath: String

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KaszmirAR")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Nie mozna utworzyc pliku PDF w Downloads")
                resolver.openOutputStream(uri)?.use { doc.writeTo(it) }
                    ?: throw IllegalStateException("Brak strumienia zapisu PDF")
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                savedPath = "Pobrane/KaszmirAR/$fileName"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "KaszmirAR")
                dir.mkdirs()
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { doc.writeTo(it) }
                savedPath = outFile.absolutePath
            }
            doc.close()
            Result.success(savedPath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun drawWrapped(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Int
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return y + layout.height
    }
}
