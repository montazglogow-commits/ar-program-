package pl.kaszmirmeble.ar

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object PdfReportGenerator {
    fun generateA4(context: Context, m: SavedMeasurement): Result<String> {
        val doc = PdfDocument()
        var pendingUri: android.net.Uri? = null
        return try {
            val margin = 36f
            val maxW = 595 - 72
            var pageNumber = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            var c = page.canvas

            val gold = Color.parseColor("#C8A96E")
            val goldLine = Paint().apply { color = gold; strokeWidth = 2.5f }
            val headPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#171716"); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#222220"); textSize = 11f; typeface = Typeface.DEFAULT
            }
            val monoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#374151"); textSize = 9.5f; typeface = Typeface.MONOSPACE
            }
            val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5A544C"); textSize = 9.5f; typeface = Typeface.DEFAULT
            }

            fun header() {
                c.drawRect(0f, 0f, 595f, 92f, Paint().apply { color = Color.parseColor("#171716") })
                c.drawLine(0f, 92f, 595f, 92f, goldLine)
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E8CF9D"); textSize = 20f; typeface = Typeface.DEFAULT_BOLD
                }
                val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#F5F1EB"); textSize = 10.5f; typeface = Typeface.DEFAULT
                }
                c.drawText("KASZMIR MEBLE — KARTA POMIARU AR (v${BuildConfig.VERSION_NAME})", margin, 42f, titlePaint)
                c.drawText("Lubin / Dolny Śląsk · tel. 500 310 600 · info@kaszmir-meble.pl", margin, 68f, subPaint)
            }
            fun newPage() {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                c = page.canvas
                header()
            }

            header()
            var y = 118f
            y = drawWrapped(c, "Projekt: ${m.name} (${m.date})", headPaint, margin, y, maxW) + 8f
            val ceilingNote = m.ceilingMm?.let { " · Sufit: $it mm (zabudowa z luzem montażowym)" } ?: ""
            y = drawWrapped(
                c,
                "Zabudowa: ${m.kind} · Układ: ${m.layout} · Wysokość zabudowy: ${m.heightMm} mm$ceilingNote · Głębokość: ${m.depthMm} mm",
                bodyPaint, margin, y, maxW
            ) + 6f

            val wallsStr = m.wallsMm.mapIndexed { idx, w ->
                "Ściana ${('A' + idx)}: $w mm" + if (m.manualWallsMm.containsKey(idx)) " (z miarki)" else ""
            }.joinToString(" | ")
            y = drawWrapped(c, "Wymiary ścian: $wallsStr", bodyPaint, margin, y, maxW) + 6f
            val netMeters = String.format(java.util.Locale.US, "%.2f", m.netMm / 1000.0)
            y = drawWrapped(c, "Długość netto zabudowy (po odjęciu zakładki narożnika): ${m.netMm} mm ($netMeters mb)", bodyPaint, margin, y, maxW) + 6f

            if (m.anglesDeg.isNotEmpty()) {
                val angStr = m.anglesDeg.mapIndexedNotNull { i, deg ->
                    if (!deg.isFinite()) null else {
                        val dev = MeasurementMath.countertopDeviationMm(deg, m.depthMm)
                        val devText = when {
                            dev > 4 -> "szczelina ~$dev mm"
                            dev < -4 -> "zakładka/docinka ~${abs(dev)} mm"
                            else -> "praktycznie prosto (~$dev mm)"
                        }
                        "Narożnik ${i + 1}: ${String.format(java.util.Locale("pl", "PL"), "%.1f", deg)}°, $devText"
                    }
                }.joinToString(" | ")
                y = drawWrapped(c, "Kąty narożników: $angStr", bodyPaint, margin, y, maxW) + 6f
            }
            if (m.curvatures.isNotEmpty()) {
                val curvStr = m.curvatures.joinToString(" | ") { cv ->
                    "Ściana ${('A' + cv.wallIndex)}: odchyłka ${cv.deviationMm} mm na ${cv.alongMm} mm (${cv.percent}% długości)"
                }
                y = drawWrapped(c, "Krzywizna ścian (punkty pośrednie): $curvStr", bodyPaint, margin, y, maxW) + 6f
            }
            if (m.controlSummary.isNotBlank()) {
                y = drawWrapped(c, "Pomiar kontrolny: ${m.controlSummary}", bodyPaint, margin, y, maxW) + 6f
            }
            y = drawWrapped(c, "Dekor: ${m.decorLabel} (${m.decorCode}) · Oświetlenie: ${m.ledLabel}", bodyPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, "Logika stolarska DRC: ${m.drcSummary}", bodyPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, "Orientacyjny koszt (zgodny z kaszmir-meble.pl): ${m.priceRange}", headPaint, margin, y, maxW) + 14f
            c.drawLine(margin, y, 595f - margin, y, goldLine)
            y += 14f
            y = drawWrapped(c, "Kod techniczny KM1| (do WhatsApp / Rozrys PRO):", headPaint, margin, y, maxW) + 6f
            y = drawWrapped(c, m.token, monoPaint, margin, y, maxW) + 18f

            // 2.5 / nr 10: rzut z góry z surowych punktów.
            if (m.rawPointsMm.size >= 2) {
                if (y + 270f > 735f) { newPage(); y = 118f }
                y = drawWrapped(c, "Rzut z góry (punkty pomiaru, wymiary ścian w mm):", headPaint, margin, y, maxW) + 8f
                y = drawTopView(c, m, margin, y, maxW.toFloat(), 235f) + 14f
            }

            // 2.5 / nr 10: zdjęcie z pomiaru, jeśli zostało zrobione przyciskiem Zrzut.
            val photo = if (m.photoPath.isNotBlank()) File(m.photoPath) else null
            if (photo != null && photo.isFile) {
                val bmp = try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(photo.absolutePath, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
                    BitmapFactory.decodeFile(
                        photo.absolutePath,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                } catch (_: Throwable) { null }
                if (bmp != null) {
                  try {
                    if (y + 320f > 735f) { newPage(); y = 118f }
                    y = drawWrapped(c, "Zdjęcie z pomiaru AR:", headPaint, margin, y, maxW) + 8f
                    val maxH = min(430f, 735f - y)
                    val scale = min(maxW.toFloat() / bmp.width, maxH / bmp.height)
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    c.drawBitmap(bmp, null, RectF(margin, y, margin + dw, y + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                    y += dh + 14f
                  } finally {
                    bmp.recycle()
                  }
                }
            }

            if (y > 700f) { newPage(); y = 118f }
            drawWrapped(
                c,
                "Uwaga: Pomiar z aplikacji Kaszmir AR ma charakter orientacyjny (±15–20 mm). Finalny projekt i cięcie płyt 18 mm (obrzeże PUR, okucia GTV Axis Pro / Silento Pro lub opcja Blum) realizujemy po pomiarze laserowym Hilti PR 30-HVS (200 zł, 100% odliczane przy umowie).",
                footPaint, margin, max(y, 700f), maxW
            )
            doc.finishPage(page)

            val safeName = m.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifEmpty { "pomiar" }
            val fileName = "KaszmirAR_${safeName}_${System.currentTimeMillis()}.pdf"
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
                    ?: throw IllegalStateException("Nie można utworzyć pliku PDF w Downloads")
                pendingUri = uri
                val out = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Brak strumienia zapisu PDF")
                out.use { doc.writeTo(it) }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                pendingUri = null
                savedPath = "Pobrane/KaszmirAR/$fileName"
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IllegalStateException("Brak katalogu Downloads")
                val dir = File(baseDir, "KaszmirAR")
                dir.mkdirs()
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { doc.writeTo(it) }
                savedPath = outFile.absolutePath
            }
            Result.success(savedPath)
        } catch (e: Exception) {
            // Nie zostawiaj osieroconego wpisu IS_PENDING po błędzie zapisu.
            pendingUri?.let { uri ->
                try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
            }
            Result.failure(e)
        } finally {
            try { doc.close() } catch (_: Exception) { }
        }
    }

    private fun drawTopView(canvas: Canvas, m: SavedMeasurement, x: Float, y: Float, width: Float, height: Float): Float {
        val pts = m.rawPointsMm
        val minX = pts.minOf { it[0] }.toFloat()
        val maxX = pts.maxOf { it[0] }.toFloat()
        val minZ = pts.minOf { it[2] }.toFloat()
        val maxZ = pts.maxOf { it[2] }.toFloat()
        val spanX = max(1f, maxX - minX)
        val spanZ = max(1f, maxZ - minZ)
        // Pad uwzględnia linię frontu (głębokość) i etykiety; rzut wyśrodkowany,
        // także dla jednej ściany (span ~0 w jednej osi).
        val pad = 44f
        val scale = min(
            (width - pad * 2) / max(spanX, m.depthMm.toFloat()),
            (height - pad * 2) / max(spanZ, m.depthMm.toFloat())
        )
        val offsetX = x + (width - spanX * scale) / 2f
        val offsetY = y + (height - spanZ * scale) / 2f
        fun px(p: List<Int>) = offsetX + (p[0] - minX) * scale
        fun py(p: List<Int>) = offsetY + (p[2] - minZ) * scale

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D8D2C4"); style = Paint.Style.STROKE; strokeWidth = 1.2f
        }
        canvas.drawRect(x, y, x + width, y + height, framePaint)
        canvas.save()
        canvas.clipRect(x, y, x + width, y + height)
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#171716"); style = Paint.Style.STROKE; strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        val frontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C8A96E"); style = Paint.Style.STROKE; strokeWidth = 2f
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222220"); textSize = 11f; typeface = Typeface.DEFAULT_BOLD
        }
        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B45309") }

        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            canvas.drawLine(px(a), py(a), px(b), py(b), wallPaint)
            // Linia frontu przesunięta o głębokość zabudowy (prostopadle do ściany).
            val dx = (b[0] - a[0]).toFloat()
            val dz = (b[2] - a[2]).toFloat()
            val len = kotlin.math.sqrt(dx * dx + dz * dz).coerceAtLeast(1f)
            val sign = if (m.interiorSign == 0) 1f else m.interiorSign.toFloat()
            val nx = -dz / len * m.depthMm * scale * sign
            val nz = dx / len * m.depthMm * scale * sign
            canvas.drawLine(px(a) + nx, py(a) + nz, px(b) + nx, py(b) + nz, frontPaint)
            val label = "${('A' + i)}: ${m.wallsMm.getOrElse(i) { 0 }}"
            canvas.drawText(label, (px(a) + px(b)) / 2f - 22f, (py(a) + py(b)) / 2f - 8f, labelPaint)
        }
        pts.forEachIndexed { i, p ->
            canvas.drawCircle(px(p), py(p), 5f, pointPaint)
            canvas.drawText("P${i + 1}", px(p) + 8f, py(p) - 8f, labelPaint)
        }
        m.anglesDeg.forEachIndexed { i, deg ->
            if (!deg.isFinite()) return@forEachIndexed
            val p = pts.getOrNull(i + 1) ?: return@forEachIndexed
            canvas.drawText(
                "${String.format(java.util.Locale("pl", "PL"), "%.1f", deg)}°",
                px(p) + 10f, py(p) + 18f, labelPaint
            )
        }
        canvas.restore()
        return y + height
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
