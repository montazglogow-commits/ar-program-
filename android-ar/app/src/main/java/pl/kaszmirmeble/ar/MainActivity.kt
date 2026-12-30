package pl.kaszmirmeble.ar

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), GLSurfaceView.Renderer {

    private data class DecorSpec(val label: String, val code: String)

    private val decors = listOf(
        DecorSpec("Kaszmir", "5981_BS"),
        DecorSpec("Craft", "K003_PW"),
        DecorSpec("Biały", "8685_BS"),
        DecorSpec("Szałwia", "U638_ST9"),
        DecorSpec("Antracyt", "0164_PE")
    )
    private val heightsCm = listOf(240, 260, 280)
    private val depthsCm = listOf(45, 55, 60, 65)
    private val ledLabels = listOf("LED Brak", "LED 3K", "LED 4K")
    private val ledTokens = listOf("brak", "3000K", "4000K")
    private val viewLabels = listOf("Pomiar", "X-Ray", "3D")

    private lateinit var surfaceView: GLSurfaceView
    private lateinit var txtStatus: TextView
    private lateinit var txtMeasure: TextView
    private lateinit var txtPrice: TextView
    private lateinit var btnViewMode: Button
    private lateinit var btnKind: Button
    private lateinit var btnHeight: Button
    private lateinit var btnDepth: Button
    private lateinit var btnDecor: Button
    private lateinit var btnLed: Button

    private lateinit var projectStore: ProjectStore
    private val backgroundRenderer = BackgroundRenderer()
    private val furnitureRenderer = XRayFurnitureRenderer()

    private var session: Session? = null
    private var installRequested = false
    private var glReady = false
    private var textureBound = false
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var viewportChanged = false

    private val anchorsGl = mutableListOf<Anchor>()
    private val addPointRequested = AtomicBoolean(false)
    private val undoRequested = AtomicBoolean(false)
    private val clearRequested = AtomicBoolean(false)

    @Volatile private var lastPointsSnapshot: List<FloatArray> = emptyList()
    @Volatile private var lastErrorMs: Long = 0L

    private var viewMode = 1
    private var isWardrobe = false
    private var heightIdx = 1
    private var depthIdx = 2
    private var decorIdx = 0
    private var ledIdx = 1

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val camPos = FloatArray(3)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        projectStore = ProjectStore(this)
        try {
            ArCoreApk.getInstance().checkAvailability(this)
        } catch (_: Throwable) { }

        surfaceView = findViewById(R.id.surfaceView)
        txtStatus = findViewById(R.id.txtStatus)
        txtMeasure = findViewById(R.id.txtMeasure)
        txtPrice = findViewById(R.id.txtPrice)
        btnViewMode = findViewById(R.id.btnViewMode)
        btnKind = findViewById(R.id.btnKind)
        btnHeight = findViewById(R.id.btnHeight)
        btnDepth = findViewById(R.id.btnDepth)
        btnDecor = findViewById(R.id.btnDecor)
        btnLed = findViewById(R.id.btnLed)

        surfaceView.preserveEGLContextOnPause = true
        surfaceView.setEGLContextClientVersion(2)
        surfaceView.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        surfaceView.setRenderer(this)
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        syncRendererConfig()
        bindButtons()
        updateMeasurementUi(emptyList())
    }

    private fun syncRendererConfig() {
        furnitureRenderer.viewMode = viewMode
        furnitureRenderer.isWardrobe = isWardrobe
        furnitureRenderer.heightM = heightsCm[heightIdx] / 100f
        furnitureRenderer.depthM = depthsCm[depthIdx] / 100f
        furnitureRenderer.decorIndex = decorIdx
        furnitureRenderer.ledMode = ledIdx
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.btnAddPoint).setOnClickListener {
            if (lastPointsSnapshot.size >= 4) {
                AlertDialog.Builder(this)
                    .setTitle("Nowy pomiar?")
                    .setMessage("Masz już 4 punkty (układ U). Wyczyścić obecny pomiar i zacząć nowy?")
                    .setPositiveButton("Wyczyść") { _, _ ->
                        clearRequested.set(true)
                        addPointRequested.set(true)
                    }
                    .setNegativeButton("Anuluj", null)
                    .show()
            } else {
                addPointRequested.set(true)
            }
        }

        findViewById<Button>(R.id.btnUndo).setOnClickListener {
            undoRequested.set(true)
        }

        btnViewMode.setOnClickListener {
            viewMode = (viewMode + 1) % 3
            btnViewMode.text = viewLabels[viewMode]
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        btnKind.setOnClickListener {
            isWardrobe = !isWardrobe
            btnKind.text = if (isWardrobe) "Szafa" else "Kuchnia"
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        btnHeight.setOnClickListener {
            heightIdx = (heightIdx + 1) % heightsCm.size
            btnHeight.text = "W: ${heightsCm[heightIdx]}"
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        btnDepth.setOnClickListener {
            depthIdx = (depthIdx + 1) % depthsCm.size
            btnDepth.text = "Gł: ${depthsCm[depthIdx]}"
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        btnDecor.setOnClickListener {
            decorIdx = (decorIdx + 1) % decors.size
            btnDecor.text = decors[decorIdx].label
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        btnLed.setOnClickListener {
            ledIdx = (ledIdx + 1) % ledLabels.size
            btnLed.text = ledLabels[ledIdx]
            syncRendererConfig()
            updateMeasurementUi(lastPointsSnapshot)
        }

        findViewById<Button>(R.id.btnPhoto).setOnClickListener {
            captureArScreenshot()
        }

        findViewById<Button>(R.id.btnFolders).setOnClickListener {
            openFoldersDialog()
        }

        findViewById<Button>(R.id.btnPdf).setOnClickListener {
            val snap = buildSnapshotOrWarn("Najpierw postaw minimum 2 punkty pomiaru.") ?: return@setOnClickListener
            val res = PdfReportGenerator.generateA4(this, snap)
            res.onSuccess { path ->
                Toast.makeText(this, "Zapisano PDF: $path", Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(this, "Błąd PDF: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btnCopyKm).setOnClickListener {
            val snap = buildSnapshotOrWarn("Najpierw postaw minimum 2 punkty pomiaru.") ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("KM1", snap.token))
            Toast.makeText(this, "Skopiowano: ${snap.token}", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnWa).setOnClickListener {
            val snap = buildSnapshotOrWarn("Najpierw postaw minimum 2 punkty przed wysyłką.") ?: return@setOnClickListener
            val wallsText = snap.wallsMm.mapIndexed { i, w -> "${('A' + i)}=${w}mm" }.joinToString(", ")
            val msg = "Kaszmir Meble AR v2.1\nZabudowa: ${snap.kind} (${snap.layout})\nŚciany: $wallsText (netto ${snap.netMm} mm)\nWysokość: ${snap.heightMm} mm | Głębokość: ${snap.depthMm} mm\nDekor: ${snap.decorLabel} (${snap.decorCode}) | ${snap.ledLabel}\nDRC: ${snap.drcSummary}\nOrientacyjnie: ${snap.priceRange}\n${snap.token}"
            val url = "https://wa.me/48500310600?text=${URLEncoder.encode(msg, "UTF-8")}"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1001)
            return
        }
        startOrResumeArSession()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startOrResumeArSession()
            } else {
                txtStatus.text = "Bez dostępu do kamery pomiar AR nie zadziała — włącz uprawnienie Kamery w ustawieniach aplikacji"
                Toast.makeText(this, "Bez dostępu do kamery pomiar AR nie zadziała", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startOrResumeArSession() {
        try {
            if (session == null) {
                when (ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                    ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                        installRequested = true
                        return
                    }
                    ArCoreApk.InstallStatus.INSTALLED -> Unit
                }
                session = Session(this).apply {
                    configure(Config(this).apply {
                        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                        focusMode = Config.FocusMode.AUTO
                    })
                }
                textureBound = false
            }
            session?.resume()
            surfaceView.onResume()
        } catch (e: UnavailableArcoreNotInstalledException) {
            showArError("Zainstaluj Usługi Google Play dla AR, potem otwórz aplikację jeszcze raz")
        } catch (e: UnavailableDeviceNotCompatibleException) {
            showArError("To urządzenie nie obsługuje ARCore — pomiar AR niedostępny")
        } catch (e: UnavailableSdkTooOldException) {
            showArError("Zaktualizuj Usługi Google Play dla AR, potem otwórz aplikację jeszcze raz")
        } catch (e: Exception) {
            showArError("ARCore niedostępny na tym telefonie: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun showArError(message: String) {
        txtStatus.text = message
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onPause() {
        super.onPause()
        surfaceView.onPause()
        session?.pause()
    }

    override fun onDestroy() {
        surfaceView.queueEvent {
            anchorsGl.forEach { try { it.detach() } catch (_: Throwable) {} }
            anchorsGl.clear()
        }
        try { session?.close() } catch (_: Throwable) {}
        session = null
        super.onDestroy()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.07f, 0.07f, 0.07f, 1.0f)
        backgroundRenderer.createOnGlThread()
        furnitureRenderer.createOnGlThread()
        glReady = true
        textureBound = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width
        viewportHeight = height
        viewportChanged = true
    }

    @Suppress("DEPRECATION")
    private fun currentRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display?.rotation ?: 0
        else windowManager.defaultDisplay.rotation

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val activeSession = session ?: return
        if (!glReady || backgroundRenderer.textureId == -1) return

        try {
            if (!textureBound) {
                activeSession.setCameraTextureName(backgroundRenderer.textureId)
                textureBound = true
            }
            if (viewportChanged) {
                activeSession.setDisplayGeometry(currentRotation(), viewportWidth, viewportHeight)
                viewportChanged = false
            }

            val frame = activeSession.update()
            backgroundRenderer.draw(frame)

            var pointsChanged = false

            if (clearRequested.compareAndSet(true, false)) {
                anchorsGl.forEach { try { it.detach() } catch (_: Throwable) {} }
                anchorsGl.clear()
                pointsChanged = true
            }

            if (undoRequested.compareAndSet(true, false)) {
                if (anchorsGl.isNotEmpty()) {
                    try { anchorsGl.removeAt(anchorsGl.lastIndex).detach() } catch (_: Throwable) {}
                    pointsChanged = true
                }
            }

            if (frame.camera.trackingState == TrackingState.TRACKING && addPointRequested.compareAndSet(true, false)) {
                val hits = frame.hitTest(viewportWidth / 2f, viewportHeight / 2f)
                val validHit = hits.firstOrNull { h ->
                    val t = h.trackable
                    t is Plane && t.isPoseInPolygon(h.hitPose)
                } ?: hits.firstOrNull()
                if (validHit != null) {
                    if (anchorsGl.size < 4) {
                        anchorsGl.add(validHit.createAnchor())
                        pointsChanged = true
                    }
                } else {
                    runOnUiThread { txtStatus.text = "Poruszaj powoli telefonem, aby wykryć podłogę przy ścianie" }
                }
            }

            val pts = ArrayList<FloatArray>(anchorsGl.size)
            for (a in anchorsGl) {
                val p = a.pose
                pts.add(floatArrayOf(p.tx(), p.ty(), p.tz()))
            }

            if (pointsChanged) {
                lastPointsSnapshot = pts
                updateMeasurementUi(pts)
            } else if (pts.isNotEmpty()) {
                lastPointsSnapshot = pts
            }

            if (frame.camera.trackingState == TrackingState.TRACKING && pts.isNotEmpty()) {
                frame.camera.getViewMatrix(viewMatrix, 0)
                frame.camera.getProjectionMatrix(projMatrix, 0, 0.1f, 50.0f)
                val cp = frame.camera.displayOrientedPose
                camPos[0] = cp.tx()
                camPos[1] = cp.ty()
                camPos[2] = cp.tz()
                furnitureRenderer.drawScene(pts, camPos, viewMatrix, projMatrix)
            }
        } catch (e: Throwable) {
            val now = System.currentTimeMillis()
            if (now - lastErrorMs > 2000L) {
                lastErrorMs = now
                runOnUiThread {
                    txtStatus.text = "Klatka AR: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }

    private fun computeMetrics(pts: List<FloatArray>): Triple<List<Int>, Int, List<Int>> {
        val walls = mutableListOf<Int>()
        for (i in 0 until pts.size - 1) {
            val dx = pts[i + 1][0] - pts[i][0]
            val dz = pts[i + 1][2] - pts[i][2]
            walls.add((sqrt(dx * dx + dz * dz) * 1000f).roundToInt())
        }
        val depthMm = depthsCm[depthIdx] * 10
        val corners = max(0, walls.size - 1)
        val grossMm = walls.sum()
        val netMm = max(0, grossMm - corners * depthMm)

        val angles = mutableListOf<Int>()
        for (i in 1 until pts.size - 1) {
            val v1x = pts[i - 1][0] - pts[i][0]
            val v1z = pts[i - 1][2] - pts[i][2]
            val v2x = pts[i + 1][0] - pts[i][0]
            val v2z = pts[i + 1][2] - pts[i][2]
            val l1 = sqrt(v1x * v1x + v1z * v1z)
            val l2 = sqrt(v2x * v2x + v2z * v2z)
            if (l1 > 0.05f && l2 > 0.05f) {
                val cosA = ((v1x * v2x + v1z * v2z) / (l1 * l2)).coerceIn(-1f, 1f)
                val deg = Math.toDegrees(acos(cosA.toDouble())).roundToInt()
                angles.add(deg)
            }
        }
        return Triple(walls, netMm, angles)
    }

    private fun calcDrcSummary(wallsMm: List<Int>): String {
        if (wallsMm.isEmpty()) return "Brak ścian"
        val depthMm = depthsCm[depthIdx] * 10
        val parts = wallsMm.mapIndexed { idx, w ->
            val effW = if (idx > 0) max(300, w - depthMm) else w
            if (isWardrobe) {
                val doors = max(2, ceil(effW / 650.0).toInt())
                val leaf = max(1, (effW - (doors + 1) * 3) / doors)
                "${('A' + idx)}: $doors skrz. × ${leaf}mm (≤650)"
            } else {
                val mods = max(2, ceil(effW / 600.0).toInt())
                "${('A' + idx)}: $mods mod. (≤600, GTV)"
            }
        }
        return parts.joinToString(" | ")
    }

    private fun calcPriceRange(netMm: Int): String {
        if (netMm <= 0) return "-- zł"
        val mb = netMm / 1000.0
        val baseRate = if (isWardrobe) 2400.0 else 4400.0
        val hMult = if (heightsCm[heightIdx] >= 280) 1.07 else 1.0
        val est = mb * baseRate * hMult
        val minP = (Math.round((est * 0.95) / 50.0) * 50).toInt()
        val maxP = (Math.round((est * 1.10) / 50.0) * 50).toInt()
        return String.format(Locale("pl", "PL"), "%,d – %,d zł", minP, maxP)
    }

    private fun layoutCode(wallCount: Int): String = when (wallCount) {
        0, 1 -> "I"
        2 -> "L"
        else -> "U"
    }

    private fun buildSnapshotOrWarn(warnMsg: String): SavedMeasurement? {
        val pts = lastPointsSnapshot
        if (pts.size < 2) {
            Toast.makeText(this, warnMsg, Toast.LENGTH_SHORT).show()
            return null
        }
        val (walls, netMm, angles) = computeMetrics(pts)
        val layout = layoutCode(walls.size)
        val kindLabel = if (isWardrobe) "Szafa" else "Kuchnia"
        val kindToken = if (isWardrobe) "szafa" else "kuchnia"
        val hMm = heightsCm[heightIdx] * 10
        val dMm = depthsCm[depthIdx] * 10
        val dec = decors[decorIdx]
        val drc = calcDrcSummary(walls)
        val price = calcPriceRange(netMm)
        val wPart = walls.mapIndexed { i, w -> "w${('A' + i)}=$w" }.joinToString("|")
        val angPart = if (angles.isNotEmpty()) "|ang=${angles.joinToString(",")}" else ""
        val token = "KM1|src=ar_apk_v15|typ=$kindToken|uklad=$layout|$wPart|net=$netMm|h=$hMm|d=$dMm|decor=${dec.code}|led=${ledTokens[ledIdx]}$angPart"

        return SavedMeasurement(
            id = "m_${System.currentTimeMillis()}",
            date = ProjectStore.nowStamp(),
            name = "$kindLabel $layout (${netMm}mm)",
            kind = kindLabel,
            layout = layout,
            wallsMm = walls,
            netMm = netMm,
            anglesDeg = angles,
            heightMm = hMm,
            depthMm = dMm,
            decorLabel = dec.label,
            decorCode = dec.code,
            ledLabel = ledLabels[ledIdx],
            drcSummary = drc,
            priceRange = price,
            token = token
        )
    }

    private fun updateMeasurementUi(pts: List<FloatArray>) {
        val (walls, netMm, angles) = computeMetrics(pts)
        val kindLabel = if (isWardrobe) "Szafa" else "Kuchnia"
        val layout = layoutCode(walls.size)
        val dec = decors[decorIdx]
        val infoLine = "W: ${heightsCm[heightIdx]} cm · Gł: ${depthsCm[depthIdx]} cm · ${dec.label} (${dec.code}) · ${ledLabels[ledIdx]}"

        runOnUiThread {
            if (walls.isEmpty()) {
                txtStatus.text = if (pts.size == 1) "Punkt P1 zapisany — wyceluj w P2 i kliknij + Punkt"
                else "Kaszmir AR v2.1 · Wyceluj w róg przy podłodze i kliknij + Punkt"
                txtMeasure.text = "0 mm · Punkty: ${pts.size} · $kindLabel ($layout)"
                txtPrice.text = infoLine
            } else {
                val wallsText = walls.mapIndexed { i, w -> "${('A' + i)}:${w}" }.joinToString(" + ")
                val angText = if (angles.isNotEmpty()) " · Kąt: ${angles.joinToString("/")}\u00B0" else ""
                val drc = calcDrcSummary(walls)
                val price = calcPriceRange(netMm)
                txtStatus.text = "DRC: $drc"
                txtMeasure.text = "$wallsText mm (netto $netMm)$angText"
                txtPrice.text = "$price · $infoLine"
            }
        }
    }

    private fun openFoldersDialog() {
        val items = projectStore.loadAll()
        val labels = ArrayList<String>()
        labels.add("+ Zapisz bieżący pomiar w folderze")
        for (it in items) {
            labels.add("${it.name} · ${it.date} (${it.priceRange})")
        }

        AlertDialog.Builder(this)
            .setTitle("Foldery pomiarów (${items.size})")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    val snap = buildSnapshotOrWarn("Postaw min. 2 punkty, aby zapisać pomiar.") ?: return@setItems
                    val input = EditText(this).apply { setText(snap.name) }
                    AlertDialog.Builder(this)
                        .setTitle("Nazwa folderu / klienta")
                        .setView(input)
                        .setPositiveButton("Zapisz") { _, _ ->
                            val customName = input.text.toString().trim().ifEmpty { snap.name }
                            projectStore.save(snap.copy(name = customName))
                            Toast.makeText(this, "Zapisano: $customName", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Anuluj", null)
                        .show()
                } else {
                    val selIdx = which - 1
                    val sel = items[selIdx]
                    AlertDialog.Builder(this)
                        .setTitle(sel.name)
                        .setMessage("Data: ${sel.date}\nUkład: ${sel.kind} ${sel.layout}\nNetto: ${sel.netMm} mm | W: ${sel.heightMm} | Gł: ${sel.depthMm}\nDekor: ${sel.decorLabel} (${sel.decorCode})\nDRC: ${sel.drcSummary}\nCena: ${sel.priceRange}\n\n${sel.token}")
                        .setPositiveButton("PDF A4") { _, _ ->
                            PdfReportGenerator.generateA4(this, sel).onSuccess { p ->
                                Toast.makeText(this, "Zapisano PDF: $p", Toast.LENGTH_LONG).show()
                            }.onFailure { e ->
                                Toast.makeText(this, "Błąd PDF: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                        .setNeutralButton("Kopiuj KM1|") { _, _ ->
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("KM1", sel.token))
                            Toast.makeText(this, "Skopiowano KM1|", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Usuń") { _, _ ->
                            projectStore.deleteAt(selIdx)
                            Toast.makeText(this, "Usunięto z folderów", Toast.LENGTH_SHORT).show()
                        }
                        .show()
                }
            }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    private fun captureArScreenshot() {
        if (surfaceView.width <= 0 || surfaceView.height <= 0) return
        val bmp = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surfaceView, bmp, { copyResult ->
            if (copyResult != PixelCopy.SUCCESS) {
                Toast.makeText(this, "Nie udało się zapisać kadru AR (kod $copyResult)", Toast.LENGTH_SHORT).show()
                return@request
            }
            val canvas = Canvas(bmp)
            val barPaint = Paint().apply { color = Color.parseColor("#CC171716") }
            canvas.drawRect(0f, 0f, bmp.width.toFloat(), 110f, barPaint)
            val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E8CF9D")
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
            }
            val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
            }
            canvas.drawText("KASZMIR MEBLE AR · 500 310 600", 24f, 44f, tPaint)
            canvas.drawText(txtMeasure.text.toString(), 24f, 84f, sPaint)

            val saved = saveJpegToGallery(bmp)
            Toast.makeText(this, saved, Toast.LENGTH_LONG).show()
        }, Handler(Looper.getMainLooper()))
    }

    private fun saveJpegToGallery(bitmap: Bitmap): String {
        return try {
            val fileName = "KaszmirAR_${System.currentTimeMillis() % 1000000}.jpg"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KaszmirAR")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return "Błąd zapisu zdjęcia"
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                "Zapisano zdjęcie: Pictures/KaszmirAR/$fileName"
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "KaszmirAR")
                dir.mkdirs()
                val f = File(dir, fileName)
                FileOutputStream(f).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
                "Zapisano zdjęcie: ${f.absolutePath}"
            }
        } catch (e: Exception) {
            "Błąd zapisu zdjęcia: ${e.message}"
        }
    }
}
