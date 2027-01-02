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
        var photoBmp: android.graphics.Bitmap? = null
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

            // Paginacja tekstu: długie pola (nazwa, DRC, KM1) nie wypadają poza stronę.
            fun wrapped(text: String, paint: TextPaint, yIn: Float): Float {
                var yy = yIn
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.15f).setIncludePad(false).build()
                var line = 0
                while (line < layout.lineCount) {
                    val lineH = layout.getLineBottom(line) - layout.getLineTop(line)
                    if (yy + lineH > 790f) { newPage(); yy = 118f }
                    c.save()
                    c.clipRect(margin, yy, margin + maxW.toFloat(), yy + lineH + 4f)
                    c.translate(margin, yy - layout.getLineTop(line))
                    layout.draw(c)
                    c.restore()
                    yy += lineH
                    line++
                }
                return yy
            }

            header()
            var y = 118f
            y = wrapped("Projekt: ${m.name} (${m.date})", headPaint, y) + 8f
            val ceilingNote = m.ceilingMm?.let { " · Sufit: $it mm (zabudowa z luzem montażowym)" } ?: ""
            y = wrapped("Zabudowa: ${m.kind} · Układ: ${m.layout} · Wysokość zabudowy: ${m.heightMm} mm$ceilingNote · Głębokość: ${m.depthMm} mm",
                bodyPaint, y) + 6f

            val wallsStr = m.wallsMm.mapIndexed { idx, w ->
                "Ściana ${('A' + idx)}: $w mm" + if (m.manualWallsMm.containsKey(idx)) " (z miarki)" else ""
            }.joinToString(" | ")
            y = wrapped("Wymiary ścian: $wallsStr", bodyPaint, y) + 6f
            val netMeters = String.format(java.util.Locale("pl", "PL"), "%.2f", m.netMm / 1000.0)
            y = wrapped("Długość netto zabudowy (po odjęciu zakładki narożnika): ${m.netMm} mm ($netMeters mb)", bodyPaint, y) + 6f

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
                y = wrapped("Kąty narożników: $angStr", bodyPaint, y) + 6f
            }
            if (m.curvatures.isNotEmpty()) {
                val curvStr = m.curvatures.joinToString(" | ") { cv ->
                    "Ściana ${('A' + cv.wallIndex)}: odchyłka ${cv.deviationMm} mm na ${cv.alongMm} mm (${cv.percent}% długości)"
                }
                y = wrapped("Krzywizna ścian (punkty pośrednie): $curvStr", bodyPaint, y) + 6f
            }
            if (m.controlSummary.isNotBlank()) {
                y = wrapped("Pomiar kontrolny: ${m.controlSummary}", bodyPaint, y) + 6f
            }
            y = wrapped("Dekor: ${m.decorLabel} (${m.decorCode}) · Oświetlenie: ${m.ledLabel}", bodyPaint, y) + 6f
            y = wrapped("Logika stolarska DRC: ${m.drcSummary}", bodyPaint, y) + 6f
            y = wrapped("Orientacyjny koszt (zgodny z kaszmir-meble.pl): ${m.priceRange}", headPaint, y) + 14f
            c.drawLine(margin, y, 595f - margin, y, goldLine)
            y += 14f
            y = wrapped("Kod techniczny KM1| (do WhatsApp / Rozrys PRO):", headPaint, y) + 6f
            y = wrapped(m.token, monoPaint, y) + 18f

            // 2.5 / nr 10: rzut z góry z surowych punktów.
            if (m.rawPointsMm.size >= 2) {
                if (y + 270f > 735f) { newPage(); y = 118f }
                y = wrapped("Rzut z góry (punkty pomiaru, wymiary ścian w mm):", headPaint, y) + 8f
                y = drawTopView(c, m, margin, y, maxW.toFloat(), 235f) + 14f
            }

            // 2.5 / nr 10: zdjęcie z pomiaru, jeśli zostało zrobione przyciskiem Zrzut.
            val photoCandidate = if (m.photoPath.isNotBlank()) File(m.photoPath) else null
            val photo = photoCandidate?.takeIf {
                try {
                    it.isFile && it.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator)
                } catch (_: Exception) { false }
            }
            if (photo != null) {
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
                  photoBmp = bmp // recykling dopiero po writeTo (serializacja PDF)
                  run {
                    if (y + 320f > 735f) { newPage(); y = 118f }
                    y = wrapped("Zdjęcie z pomiaru AR:", headPaint, y) + 8f
                    val maxH = min(430f, 735f - y)
                    val scale = min(maxW.toFloat() / bmp.width, maxH / bmp.height)
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    c.drawBitmap(bmp, null, RectF(margin, y, margin + dw, y + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                    y += dh + 14f
                  }
                }
            }

            if (y > 700f) { newPage(); y = 118f }
            wrapped("Uwaga: Pomiar z aplikacji Kaszmir AR ma charakter orientacyjny (±15–20 mm). Finalny projekt i cięcie płyt 18 mm (obrzeże PUR, okucia GTV Axis Pro / Silento Pro lub opcja Blum) realizujemy po pomiarze laserowym Hilti PR 30-HVS (200 zł, 100% odliczane przy umowie).",
                footPaint, max(y, 700f)
            )
            doc.finishPage(page)

            val translit = mapOf('ą' to "a", 'ć' to "c", 'ę' to "e", 'ł' to "l", 'ń' to "n",
                'ó' to "o", 'ś' to "s", 'ź' to "z", 'ż' to "z", 'Ą' to "A", 'Ć' to "C",
                'Ę' to "E", 'Ł' to "L", 'Ń' to "N", 'Ó' to "O", 'Ś' to "S", 'Ź' to "Z", 'Ż' to "Z")
            val asciiName = m.name.map { ch -> translit[ch] ?: ch.toString() }.joinToString("")
            val safeName = asciiName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).trim('_').ifEmpty { "pomiar" }
            val fileName = "KaszmirAR_${safeName}_${System.currentTimeMillis()}_${(System.nanoTime() and 0xFFFF).toString(16)}.pdf"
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
                val updated = resolver.update(uri, done, null, null)
                if (updated == 0) throw IllegalStateException("PDF zapisany, ale niewidoczny w Pobranych")
                pendingUri = null
                savedPath = "Pobrane/KaszmirAR/$fileName"
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IllegalStateException("Brak katalogu Downloads")
                val dir = File(baseDir, "KaszmirAR")
                if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("Nie można utworzyć katalogu PDF")
                val outFile = File(dir, fileName)
                val tmpFile = File(dir, "$fileName.tmp")
                try {
                    FileOutputStream(tmpFile).use { doc.writeTo(it) }
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true); tmpFile.delete()
                    }
                } catch (e: Exception) {
                    tmpFile.delete(); throw e
                }
                savedPath = outFile.absolutePath
            }
            Result.success(savedPath)
        } catch (e: Throwable) {
            // Nie zostawiaj osieroconego wpisu IS_PENDING po błędzie zapisu.
            pendingUri?.let { uri ->
                try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
            }
            Result.failure(if (e is Exception) e else RuntimeException(e.message ?: "Błąd PDF", e))
        } finally {
            try { doc.close() } catch (_: Exception) { }
            try { photoBmp?.recycle() } catch (_: Exception) { }
        }
    }

    private fun drawTopView(canvas: Canvas, m: SavedMeasurement, x: Float, y: Float, width: Float, height: Float): Float {
        val pts = m.rawPointsMm.filter { it.size >= 3 }
        if (pts.size < 2) return y
        val depth = m.depthMm.coerceIn(250, 1000).toFloat()
        // Znak wnętrza: z pomiaru, a dla importu (0) ze skrętu punktów.
        val sign = when {
            m.interiorSign > 0 -> 1f
            m.interiorSign < 0 -> -1f
            pts.size >= 3 -> {
                val ax = (pts[1][0] - pts[0][0]).toFloat(); val az = (pts[1][2] - pts[0][2]).toFloat()
                val bx = (pts[2][0] - pts[1][0]).toFloat(); val bz = (pts[2][2] - pts[1][2]).toFloat()
                val la = kotlin.math.sqrt(ax * ax + az * az); val lb = kotlin.math.sqrt(bx * bx + bz * bz)
                if (la > 1f && lb > 1f) {
                    val dot = (-az / la) * (bx / lb) + (ax / la) * (bz / lb)
                    if (dot >= 0f) 1f else -1f
                } else 1f
            }
            else -> 1f
        }
        // Bounding box łącznie z punktami frontu — front nie wychodzi poza ramkę.
        val allX = ArrayList<Float>(); val allZ = ArrayList<Float>()
        pts.forEach { allX.add(it[0].toFloat()); allZ.add(it[2].toFloat()) }
        for (i in 0 until pts.size - 1) {
            val a = pts[i]; val b = pts[i + 1]
            val dx = (b[0] - a[0]).toFloat(); val dz = (b[2] - a[2]).toFloat()
            val len = kotlin.math.sqrt(dx * dx + dz * dz).coerceAtLeast(1f)
            val nx = -dz / len * depth * sign; val nz = dx / len * depth * sign
            allX.add(a[0] + nx); allZ.add(a[2] + nz)
            allX.add(b[0] + nx); allZ.add(b[2] + nz)
        }
        val minX = allX.min(); val maxX = allX.max()
        val minZ = allZ.min(); val maxZ = allZ.max()
        val spanX = max(1f, maxX - minX)
        val spanZ = max(1f, maxZ - minZ)
        val pad = 36f
        val scale = min((width - pad * 2) / spanX, (height - pad * 2) / spanZ)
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
            val nx = -dz / len * depth * scale * sign
            val nz = dx / len * depth * scale * sign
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

}
