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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.acos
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
    private lateinit var txtTracking: TextView
    private lateinit var txtPreview: TextView
    private lateinit var btnViewMode: Button
    private lateinit var btnKind: Button
    private lateinit var btnHeight: Button
    private lateinit var btnDepth: Button
    private lateinit var btnDecor: Button
    private lateinit var btnLed: Button
    private lateinit var btnCurve: Button
    private lateinit var btnControl: Button

    private lateinit var projectStore: ProjectStore
    private val backgroundRenderer = BackgroundRenderer()
    private val furnitureRenderer = XRayFurnitureRenderer()

    @Volatile private var session: Session? = null
    private var installRequested = false
    private var glReady = false
    @Volatile private var textureBound = false
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var viewportChanged = false

    private val anchorsGl = mutableListOf<Anchor>()
    private val addPointRequested = AtomicBoolean(false)
    private val heightPointRequested = AtomicBoolean(false)
    private val undoRequested = AtomicBoolean(false)
    private val clearRequested = AtomicBoolean(false)
    private val cancelCollectRequested = AtomicBoolean(false)
    private val clearControlRequested = AtomicBoolean(false)
    private val clearHeightAnchorRequested = AtomicBoolean(false)
    private val screenshotInProgress = AtomicBoolean(false)
    @Volatile private var loadedPersisted = false
    @Volatile private var draftSuppressed = false
    private var cameraPermissionAsked = false

    private enum class CaptureMode { LAYOUT, HEIGHT, CURVATURE, CONTROL }
    @Volatile private var captureMode = CaptureMode.LAYOUT
    @Volatile private var curvatureWallIdx = 0
    @Volatile private var controlWallIdx = 0
    @Volatile private var controlSummary = ""
    @Volatile private var curvatureSnapshot: List<CurvatureMeasurement> = emptyList()
    private val curvatureAnchors = mutableMapOf<Int, MutableList<Anchor>>()
    private val controlAnchors = mutableListOf<Anchor>()
    private var heightFloorAnchor: Anchor? = null
    @Volatile private var heightFloorPoint: FloatArray? = null

    // 2.5 / nr 2: zbieranie próbek punktu (mediana) — tylko wątek GL.
    private var collecting = false
    private var collectStartMs = 0L
    private var collectMode = CaptureMode.LAYOUT
    private var collectHeightStage = 0
    private var collectWallIdx = 0
    @Volatile private var collectingUi = false
    @Volatile private var lastStatusMs = 0L
    @Volatile private var lastStaleUi = false
    private val collectSamples = mutableListOf<FloatArray>() // x,y,z,qx,qy,qz,qw,distCam
    private var collectLastSampleMs = 0L
    @Volatile private var lastPreviewMs = 0L
    @Volatile private var lastPreviewText = ""
    private var lastUiRefreshMs = 0L
    private var lastUiSignature = ""

    // 2.5 / nr 9: pomiar wczytany z folderu (edycja bez anchorów AR).
    @Volatile private var loadedMode = false
    @Volatile private var loadedId: String? = null
    @Volatile private var loadedName: String? = null
    @Volatile private var loadedPhotoPath = ""
    @Volatile private var measurementStartedMs = 0L
    @Volatile private var lastPhotoMs = 0L
    @Volatile private var anchorsStale = false

    // 2.2 / nr 1 + 2.5: jakość śledzenia. trackingOk = stabilne śledzenie
    // (ta sama definicja w UI i wątku GL).
    @Volatile private var trackingOk = false
    @Volatile private var wasTracking = false
    @Volatile private var trackingGoodSinceMs = 0L
    @Volatile private var lastTrackingUi = ""

    // 2.2 / nr 3: ręczne korekty ścian z miarki (indeks ściany -> mm)
    private val manualWallsMm = ConcurrentHashMap<Int, Int>()

    // 2.2 / nr 6 + 2.5: zmierzona wysokość sufitu. Zabudowa = sufit - luz 30 mm.
    @Volatile private var measuredCeilingMm: Int? = null
    @Volatile private var heightStage = 0 // 0=wył., 1=czekam na podłogę, 2=czekam na sufit

    @Volatile private var lastPointsSnapshot: List<FloatArray> = emptyList()
    @Volatile private var lastErrorMs: Long = 0L

    // 2.6: wysokość/głębokość spoza listy (import projektu). Wybór z listy je kasuje.
    @Volatile private var customHeightMm: Int? = null
    @Volatile private var customDepthMm: Int? = null

    @Volatile private var viewMode = 1
    @Volatile private var isWardrobe = false
    @Volatile private var heightIdx = 1
    @Volatile private var depthIdx = 2
    @Volatile private var decorIdx = 0
    @Volatile private var ledIdx = 1

    // 2.6: wybór pliku projektu/kopii i zapis kopii (systemowy selektor, bez uprawnień).
    private val openProjectFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readTextFileAsync(uri, MAX_PROJECT_FILE_BYTES) { text -> handleImportedProjectText(text) }
    }
    private val openBackupFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importBackupFromUri(uri)
    }
    private val createBackupFile = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) exportBackupToUri(uri)
    }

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
        txtTracking = findViewById(R.id.txtTracking)
        txtPreview = findViewById(R.id.txtPreview)
        btnViewMode = findViewById(R.id.btnViewMode)
        btnKind = findViewById(R.id.btnKind)
        btnHeight = findViewById(R.id.btnHeight)
        btnDepth = findViewById(R.id.btnDepth)
        btnDecor = findViewById(R.id.btnDecor)
        btnLed = findViewById(R.id.btnLed)
        btnCurve = findViewById(R.id.btnCurve)
        btnControl = findViewById(R.id.btnControl)

        surfaceView.preserveEGLContextOnPause = true
        surfaceView.setEGLContextClientVersion(2)
        surfaceView.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        surfaceView.setRenderer(this)
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        syncRendererConfig()
        bindButtons()
        updateMeasurementUi(emptyList())
        // Odzysk szkicu po zabiciu procesu / odtworzeniu Activity (anchory AR nieaktywne).
        projectStore.loadDraft()?.let { draft ->
            if (draft.wallsMm.isNotEmpty()) {
                loadMeasurement(draft, persisted = projectStore.draftPersisted(), confirmed = true)
                txtStatus.text = "Odzyskano niezapisany pomiar „${draft.name}” — anchory AR nieaktywne, edytuj Miarką albo rozpocznij nowy pomiar"
            }
        }
    }

    private fun syncRendererConfig() {
        furnitureRenderer.viewMode = viewMode
        furnitureRenderer.isWardrobe = isWardrobe
        furnitureRenderer.heightM = effectiveHeightMm() / 1000f
        furnitureRenderer.depthM = effectiveDepthMm() / 1000f
        furnitureRenderer.decorIndex = decorIdx
        furnitureRenderer.ledMode = ledIdx
    }

    /** Wysokość zabudowy: przy pomiarze sufitu odejmujemy 30 mm luzu montażowego. */
    private fun effectiveHeightMm(): Int =
        customHeightMm
            ?: measuredCeilingMm?.let { minOf(it - 30, 2800).coerceAtLeast(1800) }
            ?: (heightsCm[heightIdx] * 10)

    /** Głębokość zabudowy: z listy albo spoza listy (import projektu). */
    private fun effectiveDepthMm(): Int = customDepthMm ?: (depthsCm[depthIdx] * 10)

    private fun heightLabel(): String = when {
        customHeightMm != null -> "${customHeightMm} mm (import)"
        measuredCeilingMm != null -> "sufit $measuredCeilingMm / zabudowa ${effectiveHeightMm()} mm"
        else -> "${heightsCm[heightIdx]} cm"
    }

    private fun depthLabel(): String =
        customDepthMm?.let { "$it mm (import)" } ?: "${depthsCm[depthIdx]} cm"

    /** mm -> cm bez gubienia końcówki: 2570 -> "257", 2575 -> "257,5". */
    private fun cmLabel(mm: Int): String =
        if (mm % 10 == 0) "${mm / 10}" else "${mm / 10},${kotlin.math.abs(mm % 10)}"

    private fun refreshHeightButton() {
        btnHeight.text = when {
            customHeightMm != null -> "W: ${cmLabel(customHeightMm!!)}*"
            measuredCeilingMm != null -> "W: ${cmLabel(effectiveHeightMm())}*"
            else -> "W: ${heightsCm[heightIdx]}"
        }
    }

    private fun refreshDepthButton() {
        btnDepth.text = customDepthMm?.let { "Gł: ${cmLabel(it)}*" } ?: "Gł: ${depthsCm[depthIdx]}"
    }

    private fun refreshModeButtons() {
        btnCurve.text = if (captureMode == CaptureMode.CURVATURE) "Krzyw. ${'A' + curvatureWallIdx} ✓" else "Krzyw."
        btnControl.text = if (captureMode == CaptureMode.CONTROL) "Kontrola ${'A' + controlWallIdx} ✓" else "Kontrola"
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.btnAddPoint).setOnClickListener {
            if (loadedMode && captureMode == CaptureMode.LAYOUT) {
                AlertDialog.Builder(this)
                    .setTitle("Nowy pomiar AR?")
                    .setMessage("Edytujesz pomiar z folderu. Rozpocząć nowy pomiar AR? Zapisany folder zostanie bez zmian, dopóki nie zapiszesz zmian.")
                    .setPositiveButton("Nowy pomiar") { _, _ ->
                        exitLoadedMode()
                        clearRequested.set(true)
                        txtStatus.text = "Nowy pomiar — wyceluj w róg przy podłodze i kliknij + Punkt"
                    }
                    .setNegativeButton("Anuluj", null)
                    .show()
                return@setOnClickListener
            }
            if (!trackingOk) {
                txtStatus.text = "Śledzenie słabe albo dopiero wraca — poruszaj powoli telefonem. Punkt zablokowany, żeby nie zapisać pomiaru z powietrza"
                Toast.makeText(this, "Śledzenie słabe — punkt zablokowany", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (captureMode == CaptureMode.LAYOUT && lastPointsSnapshot.size >= 4) {
                AlertDialog.Builder(this)
                    .setTitle("Nowy pomiar?")
                    .setMessage("Masz już 4 punkty (układ U). Wyczyścić obecny pomiar? Pierwszy punkt nowego postawisz osobnym kliknięciem.")
                    .setPositiveButton("Wyczyść") { _, _ ->
                        manualWallsMm.clear()
                        measuredCeilingMm = null
                        customHeightMm = null
                        customDepthMm = null
                        refreshDepthButton()
                        heightStage = 0
                        controlSummary = ""
                        curvatureSnapshot = emptyList()
                        refreshHeightButton(); syncRendererConfig()
                        clearRequested.set(true)
                        txtStatus.text = "Wyczyszczono — wyceluj w róg przy podłodze i kliknij + Punkt"
                    }
                    .setNegativeButton("Anuluj", null)
                    .show()
            } else {
                // 2.5 / nr 2: punkt zbiera próbki przez ~0,45 s i bierze medianę.
                txtPreview.text = "Zbieram próbki punktu — trzymaj telefon nieruchomo…"
                collectingUi = true
                addPointRequested.set(true)
            }
        }

        findViewById<Button>(R.id.btnUndo).setOnClickListener {
            if (loadedMode) {
                Toast.makeText(this, "Pomiar z folderu: poprawiaj Miarką albo rozpocznij nowy pomiar przyciskiem + Punkt", Toast.LENGTH_LONG).show()
            } else {
                undoRequested.set(true)
            }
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

        btnHeight.setOnClickListener { showHeightDialog() }

        findViewById<Button>(R.id.btnCorrect).setOnClickListener { showWallCorrectionDialog() }

        btnCurve.setOnClickListener { toggleCurvatureMode() }
        btnControl.setOnClickListener { toggleControlMode() }

        btnDepth.setOnClickListener {
            depthIdx = (depthIdx + 1) % depthsCm.size
            customDepthMm = null
            refreshDepthButton()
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
            generatePdfAsync(snap)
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
            val angLine = if (snap.anglesDeg.any { it.isFinite() }) {
                val parts = snap.anglesDeg.filter { it.isFinite() }.map { deg ->
                    "${formatAnglePl(deg)}\u00B0 (odchyłka blatu ${countertopDeviationMm(deg, snap.depthMm)} mm)"
                }
                "\nKąt narożnika: " + parts.joinToString(" / ")
            } else ""
            val extraLines = buildString {
                if (snap.curvatures.isNotEmpty()) append("\nKrzywizna: " + snap.curvatures.joinToString(" | ") { "${'A' + it.wallIndex}: ${it.deviationMm} mm na ${it.alongMm} mm" })
                if (snap.controlSummary.isNotBlank()) append("\nPomiar kontrolny: ${snap.controlSummary}")
                if (snap.manualWallsMm.isNotEmpty()) append("\nKorekta z miarki: " + snap.manualWallsMm.entries.sortedBy { it.key }.joinToString(", ") { "${'A' + it.key}=${it.value} mm" })
                snap.ceilingMm?.let { append("\nSufit: $it mm (zabudowa ${snap.heightMm} mm z luzem)") }
                append("\n" + completenessOf(snap).summary)
            }
            val msg = "Kaszmir Meble AR v${BuildConfig.VERSION_NAME}\nZabudowa: ${snap.kind} (${snap.layout})\nŚciany: $wallsText (netto ${snap.netMm} mm)$angLine\nWysokość: ${snap.heightMm} mm | Głębokość: ${snap.depthMm} mm\nDekor: ${snap.decorLabel} (${snap.decorCode}) | ${snap.ledLabel}\nDRC: ${snap.drcSummary}\nOrientacyjnie: ${snap.priceRange}$extraLines\n${snap.token}"
            val url = "https://wa.me/48500310600?text=${URLEncoder.encode(msg, "UTF-8")}"
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Kaszmir AR", msg))
                Toast.makeText(this, "Brak WhatsApp/przeglądarki — treść skopiowana do schowka", Toast.LENGTH_LONG).show()
            }
        }
    }


    private fun resetMeasurementState() {
        manualWallsMm.clear()
        measuredCeilingMm = null
        customHeightMm = null
        customDepthMm = null
        cancelHeightMeasurement()
        captureMode = CaptureMode.LAYOUT
        controlSummary = ""
        curvatureSnapshot = emptyList()
        measurementStartedMs = 0L
        anchorsStale = false
        furnitureRenderer.resetInteriorSign()
    }

    private fun exitLoadedMode() {
        loadedMode = false
        loadedPersisted = false
        loadedId = null
        loadedName = null
        loadedPhotoPath = ""
        lastPointsSnapshot = emptyList()
        resetMeasurementState()
        refreshHeightButton()
        refreshDepthButton()
        refreshModeButtons()
        syncRendererConfig()
    }

    /** Jedna ścieżka wyjścia z pomiaru sufitu — stary anchor podłogi nie może zostać. */
    private fun cancelHeightMeasurement() {
        heightStage = 0
        heightFloorPoint = null
        clearHeightAnchorRequested.set(true)
    }

    private fun chooseWall(title: String, onChosen: (Int) -> Unit) {
        val walls = computeMetrics(lastPointsSnapshot).first
        if (walls.isEmpty()) {
            Toast.makeText(this, "Najpierw postaw minimum 2 punkty pomiaru", Toast.LENGTH_SHORT).show()
            return
        }
        if (walls.size == 1) { onChosen(0); return }
        val labels = walls.mapIndexed { i, w -> "Ściana ${'A' + i}: $w mm" }.toTypedArray()
        AlertDialog.Builder(this).setTitle(title).setItems(labels) { _, which -> onChosen(which) }
            .setNegativeButton("Anuluj", null).show()
    }

    // 2.5 / nr 7: punkty pośrednie krzywizny wybranej ściany.
    private fun toggleCurvatureMode() {
        if (captureMode == CaptureMode.CURVATURE) {
            captureMode = CaptureMode.LAYOUT
            cancelCollectRequested.set(true)
            refreshModeButtons()
            txtStatus.text = "Krzywizna zapisana. Możesz stawiać kolejne punkty albo eksportować pomiar"
            return
        }
        if (loadedMode) {
            Toast.makeText(this, "Krzywiznę mierzymy na żywo w AR — rozpocznij nowy pomiar", Toast.LENGTH_LONG).show()
            return
        }
        chooseWall("Krzywizna — wybierz ścianę") { wall ->
            cancelCollectRequested.set(true)
            clearControlRequested.set(true)
            curvatureWallIdx = wall
            captureMode = CaptureMode.CURVATURE
            cancelHeightMeasurement()
            refreshModeButtons()
            txtStatus.text = "Krzywizna ściany ${'A' + wall}: wyceluj w środek ściany przy podłodze i kliknij + Punkt (maks. 3 punkty). Ponowne Krzyw. kończy tryb"
        }
    }

    // 2.5 / nr 8: powtórny pomiar kontrolny wybranej ściany (2 punkty).
    private fun toggleControlMode() {
        if (captureMode == CaptureMode.CONTROL) {
            captureMode = CaptureMode.LAYOUT
            cancelCollectRequested.set(true)
            clearControlRequested.set(true)
            refreshModeButtons()
            txtStatus.text = "Pomiar kontrolny anulowany"
            return
        }
        if (loadedMode) {
            Toast.makeText(this, "Pomiar kontrolny robimy na żywo w AR — rozpocznij nowy pomiar", Toast.LENGTH_LONG).show()
            return
        }
        chooseWall("Pomiar kontrolny — wybierz ścianę") { wall ->
            cancelCollectRequested.set(true)
            clearControlRequested.set(true)
            controlWallIdx = wall
            captureMode = CaptureMode.CONTROL
            cancelHeightMeasurement()
            refreshModeButtons()
            val ref = computeMetrics(lastPointsSnapshot).first.getOrNull(wall)
            txtStatus.text = "Kontrola ściany ${'A' + wall} (obecnie $ref mm): postaw 2 punkty na końcach tej ściany przyciskiem + Punkt"
        }
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!cameraPermissionAsked) {
                cameraPermissionAsked = true
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1001)
            } else if (!ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) {
                txtStatus.text = "Kamera zablokowana — włącz ją w ustawieniach aplikacji, inaczej pomiar AR nie zadziała"
            }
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
                AlertDialog.Builder(this)
                    .setTitle("Brak dostępu do kamery")
                    .setMessage("Pomiar AR potrzebuje kamery. Włącz uprawnienie w ustawieniach aplikacji.")
                    .setPositiveButton("Ustawienia aplikacji") { _, _ ->
                        try {
                            startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        } catch (_: Exception) {
                            Toast.makeText(this, "Otwórz ustawienia aplikacji ręcznie", Toast.LENGTH_LONG).show()
                        }
                    }
                    .setNegativeButton("Później", null)
                    .show()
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
        // Żądania punktu nie mogą wykonać się po wznowieniu w innym miejscu.
        addPointRequested.set(false)
        heightPointRequested.set(false)
        undoRequested.set(false)
        cancelCollectRequested.set(true)
        collectingUi = false
        trackingOk = false
        saveDraftQuietly()
        surfaceView.onPause()
        session?.pause()
    }

    override fun onDestroy() {
        // Detach na wątku GL; sesję zamykamy dopiero po opróżnieniu kolejki,
        // żeby nie zamknąć jej równolegle z rysowaniem klatki.
        surfaceView.queueEvent {
            detachAllAnchorsGl()
            try { session?.close() } catch (_: Throwable) {}
            session = null
        }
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

            if (cancelCollectRequested.compareAndSet(true, false)) {
                collecting = false
                collectingUi = false
                collectSamples.clear()
            }
            if (clearHeightAnchorRequested.compareAndSet(true, false)) {
                try { heightFloorAnchor?.detach() } catch (_: Throwable) {}
                heightFloorAnchor = null
                heightFloorPoint = null
            }
            if (clearControlRequested.compareAndSet(true, false)) {
                controlAnchors.forEach { try { it.detach() } catch (_: Throwable) {} }
                controlAnchors.clear()
            }

            if (clearRequested.compareAndSet(true, false)) {
                detachAllAnchorsGl()
                collecting = false
                collectSamples.clear()
                furnitureRenderer.resetInteriorSign()
                if (!loadedMode) {
                    captureMode = CaptureMode.LAYOUT
                    controlSummary = ""
                    curvatureSnapshot = emptyList()
                    measurementStartedMs = 0L
                    lastPointsSnapshot = emptyList()
                    pointsChanged = true
                    runOnUiThread { refreshModeButtons() }
                }
            }

            if (undoRequested.compareAndSet(true, false)) {
                when {
                    heightStage > 0 -> {
                        heightStage = 0
                        captureMode = CaptureMode.LAYOUT
                        try { heightFloorAnchor?.detach() } catch (_: Throwable) {}
                        heightFloorAnchor = null
                        heightFloorPoint = null
                        runOnUiThread { refreshModeButtons() }
                        statusUi("Pomiar sufitu anulowany")
                    }
                    collecting -> {
                        collecting = false
                        collectSamples.clear()
                        statusUi("Zbieranie próbek punktu anulowane")
                    }
                    controlAnchors.isNotEmpty() -> {
                        try { controlAnchors.removeAt(controlAnchors.lastIndex).detach() } catch (_: Throwable) {}
                        statusUi("Cofnięto punkt pomiaru kontrolnego")
                    }
                    curvatureAnchors.values.any { it.isNotEmpty() } -> {
                        val wall = curvatureAnchors.entries.lastOrNull { it.value.isNotEmpty() }?.key ?: -1
                        val list = curvatureAnchors.getValue(wall)
                        try { list.removeAt(list.lastIndex).detach() } catch (_: Throwable) {}
                        pointsChanged = true
                        statusUi("Cofnięto punkt krzywizny ściany ${'A' + wall}")
                    }
                    anchorsGl.isNotEmpty() -> {
                        try { anchorsGl.removeAt(anchorsGl.lastIndex).detach() } catch (_: Throwable) {}
                        val wallCount = max(0, anchorsGl.size - 1)
                        manualWallsMm.keys.removeAll { it >= wallCount }
                        curvatureAnchors.keys.filter { it >= wallCount }.forEach { wall ->
                            curvatureAnchors.remove(wall)?.forEach { try { it.detach() } catch (_: Throwable) {} }
                        }
                        if (anchorsGl.isEmpty()) measurementStartedMs = 0L
                        pointsChanged = true
                    }
                }
            }

            // Jakość śledzenia: jedna definicja stabilności dla UI i GL.
            val nowMs = System.currentTimeMillis()
            val isTracking = frame.camera.trackingState == TrackingState.TRACKING
            if (isTracking && !wasTracking) trackingGoodSinceMs = nowMs
            if (!isTracking) trackingGoodSinceMs = 0L
            wasTracking = isTracking
            val trackingStable = isTracking && nowMs - trackingGoodSinceMs >= 400L
            trackingOk = trackingStable
            val trackingLabel = when {
                trackingStable -> "Śledzenie: OK — możesz stawiać punkt"
                isTracking -> "Śledzenie: wraca… poczekaj chwilę"
                else -> "Śledzenie: SŁABE (${trackingReasonPl(frame.camera.trackingFailureReason)}) — poruszaj powoli telefonem"
            }
            if (trackingLabel != lastTrackingUi) {
                lastTrackingUi = trackingLabel
                val okNow = trackingStable
                runOnUiThread {
                    txtTracking.text = trackingLabel
                    txtTracking.setTextColor(Color.parseColor(if (okNow) "#8FE388" else "#FFB86B"))
                }
            }

            // 2.5 / nr 2: start zbierania próbek punktu.
            if (addPointRequested.compareAndSet(true, false)) {
                if (!trackingStable) {
                    collectingUi = false
                    statusUi("Śledzenie słabe albo dopiero wróciło — poczekaj chwilę i kliknij + Punkt jeszcze raz")
                } else if (captureMode != CaptureMode.HEIGHT && heightStage == 0 &&
                    anchorsGl.isNotEmpty() && anchorsGl.any { it.trackingState != TrackingState.TRACKING }
                ) {
                    collectingUi = false
                    statusUi("Poprzednie punkty nie odzyskały śledzenia — poruszaj powoli telefonem po pomieszczeniu albo zacznij pomiar od nowa", toast = true)
                } else if (!collecting) {
                    collecting = true
                    collectStartMs = nowMs
                    collectLastSampleMs = nowMs
                    collectMode = if (heightStage > 0) CaptureMode.HEIGHT else captureMode
                    collectHeightStage = heightStage
                    collectWallIdx = when (collectMode) {
                        CaptureMode.CURVATURE -> curvatureWallIdx
                        CaptureMode.CONTROL -> controlWallIdx
                        else -> 0
                    }
                    collectSamples.clear()
                }
            }
            heightPointRequested.set(false)

            if (collecting) {
                if (!trackingStable) {
                    collecting = false
                    collectingUi = false
                    collectSamples.clear()
                    statusUi("Śledzenie zniknęło podczas zbierania próbek — punkt anulowany")
                } else {
                    val hit = findDesiredHit(frame)
                    if (hit != null) {
                        val hp = hit.hitPose
                        val cp = frame.camera.pose
                        val distCam = sqrt(
                            (hp.tx() - cp.tx()) * (hp.tx() - cp.tx()) +
                                (hp.ty() - cp.ty()) * (hp.ty() - cp.ty()) +
                                (hp.tz() - cp.tz()) * (hp.tz() - cp.tz())
                        )
                        val q = hp.rotationQuaternion
                        collectSamples.add(
                            floatArrayOf(hp.tx(), hp.ty(), hp.tz(), q[0], q[1], q[2], q[3], distCam)
                        )
                        collectLastSampleMs = nowMs
                    }
                    val elapsed = nowMs - collectStartMs
                    if (elapsed >= 450L && collectSamples.size >= 3 && nowMs - collectLastSampleMs <= 200L) {
                        collecting = false
                        collectingUi = false
                        val samples = collectSamples.toList()
                        collectSamples.clear()
                        pointsChanged = finalizeCollectedPoint(activeSession, samples) || pointsChanged
                    } else if (elapsed > 1500L) {
                        collecting = false
                        collectingUi = false
                        collectSamples.clear()
                        statusUi("Nie widzę pewnej płaszczyzny — poruszaj powoli telefonem, aby wykryć ${desiredSurfaceName()}")
                    }
                }
            } else if (trackingStable && (!loadedMode || heightStage > 0) && nowMs - lastPreviewMs >= 120L) {
                // Podgląd kandydującego punktu przed kliknięciem.
                lastPreviewMs = nowMs
                val text = previewText(frame)
                if (text != lastPreviewText) {
                    lastPreviewText = text
                    runOnUiThread { txtPreview.text = text }
                }
            }

            val pts = ArrayList<FloatArray>(anchorsGl.size)
            for (a in anchorsGl) {
                val p = a.pose
                pts.add(floatArrayOf(p.tx(), p.ty(), p.tz()))
            }
            val anchorsTracking = anchorsGl.all { it.trackingState == TrackingState.TRACKING }
            anchorsStale = pts.isNotEmpty() && (!isTracking || !anchorsTracking)
            if (!loadedMode && pts.isNotEmpty() && isTracking && anchorsTracking) {
                // Snapshot eksportu = to, co widać; przy utracie śledzenia zamrażamy ostatni dobry.
                lastPointsSnapshot = pts
            }
            if (anchorsStale != lastStaleUi && pts.isNotEmpty()) {
                lastStaleUi = anchorsStale
                updateMeasurementUi(lastPointsSnapshot)
            }
            if (pointsChanged) {
                recomputeCurvatureSnapshot(pts)
                lastUiRefreshMs = nowMs
                lastUiSignature = uiSignature(pts)
                updateMeasurementUi(if (loadedMode) lastPointsSnapshot else pts)
            } else if (!loadedMode && pts.isNotEmpty() && isTracking && anchorsTracking &&
                nowMs - lastUiRefreshMs >= 250L
            ) {
                // Anchor drift ARCore ma być widoczny na ekranie tak samo jak w eksporcie.
                val sig = uiSignature(pts)
                if (sig != lastUiSignature) {
                    lastUiSignature = sig
                    lastUiRefreshMs = nowMs
                    recomputeCurvatureSnapshot(pts)
                    updateMeasurementUi(pts)
                }
            }

            if (isTracking && pts.isNotEmpty()) {
                frame.camera.getViewMatrix(viewMatrix, 0)
                frame.camera.getProjectionMatrix(projMatrix, 0, 0.1f, 50.0f)
                val cp = frame.camera.displayOrientedPose
                camPos[0] = cp.tx()
                camPos[1] = cp.ty()
                camPos[2] = cp.tz()
                val extra = mutableListOf<FloatArray>()
                curvatureAnchors.values.forEach { list ->
                    list.forEach { a -> val p = a.pose; extra.add(floatArrayOf(p.tx(), p.ty(), p.tz())) }
                }
                controlAnchors.forEach { a -> val p = a.pose; extra.add(floatArrayOf(p.tx(), p.ty(), p.tz())) }
                furnitureRenderer.drawScene(pts, camPos, viewMatrix, projMatrix, extra)
            }
        } catch (e: Throwable) {
            trackingOk = false
            collecting = false
            collectingUi = false
            collectSamples.clear()
            val now = System.currentTimeMillis()
            if (now - lastErrorMs > 2000L) {
                lastErrorMs = now
                runOnUiThread {
                    txtStatus.text = "Klatka AR: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }

    private fun statusUi(message: String, toast: Boolean = false) {
        lastStatusMs = System.currentTimeMillis()
        runOnUiThread {
            txtStatus.text = message
            if (toast) Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun detachAllAnchorsGl() {
        anchorsGl.forEach { try { it.detach() } catch (_: Throwable) {} }
        anchorsGl.clear()
        curvatureAnchors.values.forEach { list -> list.forEach { try { it.detach() } catch (_: Throwable) {} } }
        curvatureAnchors.clear()
        controlAnchors.forEach { try { it.detach() } catch (_: Throwable) {} }
        controlAnchors.clear()
        try { heightFloorAnchor?.detach() } catch (_: Throwable) {}
        heightFloorAnchor = null
        heightFloorPoint = null
    }

    private fun effectiveHeightStage(): Int = if (collecting) collectHeightStage else heightStage

    private fun desiredPlaneType(): Plane.Type =
        if (effectiveHeightStage() == 2) Plane.Type.HORIZONTAL_DOWNWARD_FACING
        else Plane.Type.HORIZONTAL_UPWARD_FACING

    private fun desiredSurfaceName(): String =
        if (effectiveHeightStage() == 2) "sufit przy ścianie" else "podłogę przy ścianie"

    /**
     * Najpierw filtrujemy pożądaną płaszczyznę. Wcześniej brany był najbliższy hit
     * (zwykle ściana pionowa przed podłogą) i punkt był odrzucany, mimo że dalej
     * na liście była poprawna podłoga.
     */
    private fun findDesiredHit(frame: com.google.ar.core.Frame): com.google.ar.core.HitResult? {
        val wanted = desiredPlaneType()
        return frame.hitTest(viewportWidth / 2f, viewportHeight / 2f).firstOrNull { h ->
            val t = h.trackable
            t is Plane && t.type == wanted && t.isPoseInPolygon(h.hitPose)
        }
    }

    private fun anyPlaneHit(frame: com.google.ar.core.Frame): com.google.ar.core.HitResult? =
        frame.hitTest(viewportWidth / 2f, viewportHeight / 2f).firstOrNull { h ->
            val t = h.trackable
            t is Plane && t.isPoseInPolygon(h.hitPose)
        }

    private fun previewText(frame: com.google.ar.core.Frame): String {
        val hit = findDesiredHit(frame)
        if (hit == null) {
            val any = anyPlaneHit(frame)
            val anyType = (any?.trackable as? Plane)?.type
            return when {
                anyType == Plane.Type.VERTICAL -> "Podgląd: celujesz w ścianę pionową — opuść celownik na ${desiredSurfaceName()}"
                anyType == Plane.Type.HORIZONTAL_DOWNWARD_FACING && effectiveHeightStage() != 2 ->
                    "Podgląd: to sufit — wyceluj w podłogę przy ścianie"
                anyType == Plane.Type.HORIZONTAL_UPWARD_FACING && effectiveHeightStage() == 2 ->
                    "Podgląd: to podłoga/blat — wyceluj w sufit nad zabudową"
                else -> "Podgląd: nie widzę pewnej płaszczyzny — poruszaj powoli telefonem"
            }
        }
        val hp = hit.hitPose
        val candidate = floatArrayOf(hp.tx(), hp.ty(), hp.tz())
        val pts = lastPointsSnapshot
        return when {
            heightStage == 1 -> "Podgląd: podłoga wykryta — kliknij + Punkt, potem zmierz sufit"
            heightStage == 2 -> {
                val floor = heightFloorPoint
                if (floor == null) "Podgląd: sufit wykryty — kliknij + Punkt"
                else {
                    val hMm = (abs(candidate[1] - floor[1]) * 1000f).roundToInt()
                    val xzMm = MeasurementMath.distanceMm(floor, candidate)
                    "Podgląd wysokości: sufit $hMm mm, zabudowa ${minOf(hMm - 30, 2800)} mm" +
                        if (xzMm > 1200) " — za daleko od punktu podłogi ($xzMm mm)" else ""
                }
            }
            captureMode == CaptureMode.CURVATURE && pts.size > curvatureWallIdx + 1 -> {
                val c = MeasurementMath.curvature(
                    curvatureWallIdx, pts[curvatureWallIdx], pts[curvatureWallIdx + 1], candidate
                )
                if (c == null) "Podgląd krzywizny: ściana za krótka"
                else "Podgląd krzywizny ${'A' + curvatureWallIdx}: odchyłka ${c.deviationMm} mm na ${c.alongMm} mm (${c.percent}%)"
            }
            captureMode == CaptureMode.CONTROL -> {
                if (controlAnchors.isEmpty()) "Podgląd kontroli ${'A' + controlWallIdx}: postaw pierwszy koniec ściany"
                else {
                    val first = controlAnchors.first().pose
                    val len = MeasurementMath.distanceMm(
                        floatArrayOf(first.tx(), first.ty(), first.tz()), candidate
                    )
                    val ref = computeMetrics(pts).first.getOrNull(controlWallIdx)
                    "Podgląd kontroli ${'A' + controlWallIdx}: $len mm" +
                        if (ref != null) " (obecnie $ref mm, różnica ${abs(len - ref)} mm)" else ""
                }
            }
            pts.isEmpty() -> "Podgląd: podłoga wykryta — kliknij + Punkt, aby postawić P1"
            pts.size >= 4 -> "Podgląd: masz 4 punkty (układ U) — Krzyw./Kontrola albo nowy pomiar"
            else -> {
                val len = MeasurementMath.distanceMm(pts.last(), candidate)
                val hDiffCm = ((candidate[1] - pts.last()[1]) * 100f).roundToInt()
                val warn = when {
                    len < 300 -> " — za blisko (min. 300 mm)"
                    len > 10000 -> " — za daleko (maks. 10 m)"
                    abs(hDiffCm) > 20 -> " — inna wysokość niż poprzedni punkt (${hDiffCm} cm)"
                    else -> ""
                }
                "Podgląd ściany ${'A' + pts.size - 1}: $len mm$warn"
            }
        }
    }

    /** Finalizacja punktu z mediany próbek. Zwraca true, gdy zmienił się pomiar. */
    private fun finalizeCollectedPoint(session: Session, samples: List<FloatArray>): Boolean {
        val translations = samples.map { floatArrayOf(it[0], it[1], it[2]) }
        val median = MeasurementMath.medianPoint(translations) ?: return false
        val spread = MeasurementMath.maxSpreadMm(translations, median)
        val yRange = MeasurementMath.yRangeMm(translations)
        if (yRange > 30) {
            statusUi("Punkt odrzucony: próbki z różnych wysokości (zakres Y $yRange mm) — celownik na granicy płaszczyzn. Wyceluj jednoznacznie w ${desiredSurfaceName()}", toast = true)
            return false
        }
        if (spread > 35) {
            statusUi("Punkt odrzucony: telefon poruszył się podczas zbierania (rozrzut $spread mm). Trzymaj nieruchomo i kliknij jeszcze raz", toast = true)
            return false
        }
        val closest = samples.minByOrNull {
            MeasurementMath.distanceMm(median, floatArrayOf(it[0], it[1], it[2]))
        } ?: return false
        val distCamM = samples.map { it[7] }.average().toFloat()
        if (distCamM > 6f) {
            statusUi(
                "Punkt odrzucony: za daleko (${String.format(Locale("pl", "PL"), "%.1f", distCamM)} m). Podejdź bliżej — maks. ok. 6 m",
                toast = true
            )
            return false
        }
        fun createAnchor(): Anchor = session.createAnchor(
            Pose(median, floatArrayOf(closest[3], closest[4], closest[5], closest[6]))
        )

        return when (collectMode) {
            CaptureMode.HEIGHT -> finalizeHeightPoint(median) { createAnchor() }
            CaptureMode.CURVATURE -> finalizeCurvaturePoint(median) { createAnchor() }
            CaptureMode.CONTROL -> finalizeControlPoint(median) { createAnchor() }
            CaptureMode.LAYOUT -> finalizeLayoutPoint(median) { createAnchor() }
        }
    }

    private fun finalizeLayoutPoint(point: FloatArray, createAnchor: () -> Anchor): Boolean {
        val last = anchorsGl.lastOrNull()?.pose
        if (last != null) {
            val lastPoint = floatArrayOf(last.tx(), last.ty(), last.tz())
            val distMm = MeasurementMath.distanceMm(lastPoint, point)
            val heightDiffCm = ((point[1] - lastPoint[1]) * 100f).roundToInt()
            val reject = when {
                distMm < 300 -> "Punkt odrzucony: za blisko poprzedniego ($distMm mm, minimum 300 mm). Wyceluj w następny róg"
                distMm > 10000 -> "Punkt odrzucony: ściana $distMm mm wygląda błędnie (maks. 10 m). Sprawdź celownik"
                abs(heightDiffCm) > 20 -> "Punkt odrzucony: jest ${abs(heightDiffCm)} cm ${if (heightDiffCm > 0) "wyżej" else "niżej"} niż poprzedni. Celuj przy podłodze, na tej samej wysokości"
                else -> null
            }
            if (reject != null) {
                statusUi(reject, toast = true)
                return false
            }
        }
        if (anchorsGl.size >= 4) {
            statusUi("Masz już 4 punkty (układ U) — Krzyw./Kontrola albo nowy pomiar", toast = true)
            return false
        }
        anchorsGl.add(createAnchor())
        if (anchorsGl.size == 1) measurementStartedMs = System.currentTimeMillis()
        statusUi("Punkt P${anchorsGl.size} zapisany (mediana próbek)")
        return true
    }

    private fun finalizeCurvaturePoint(point: FloatArray, createAnchor: () -> Anchor): Boolean {
        val wall = collectWallIdx
        if (anchorsGl.size <= wall + 1) {
            statusUi("Krzywizna: najpierw postaw punkty końców ściany ${'A' + wall}", toast = true)
            return false
        }
        val existing = curvatureAnchors[wall].orEmpty()
        if (existing.size >= 3) {
            statusUi("Krzywizna ściany ${'A' + wall}: masz już 3 punkty. Zakończ tryb przyciskiem Krzyw.", toast = true)
            return false
        }
        val aPose = anchorsGl[wall].pose
        val bPose = anchorsGl[wall + 1].pose
        val a = floatArrayOf(aPose.tx(), aPose.ty(), aPose.tz())
        val b = floatArrayOf(bPose.tx(), bPose.ty(), bPose.tz())
        val c = MeasurementMath.curvature(wall, a, b, point)
        val heightDiffCm = ((point[1] - (a[1] + b[1]) / 2f) * 100f).roundToInt()
        val reject = when {
            c == null -> "Krzywizna: ściana za krótka do pomiaru odchyłki"
            c.percent !in 5..95 -> "Punkt krzywizny odrzucony: celuj między końcami ściany (5–95% długości), nie przy samym rogu"
            abs(c.deviationMm) > 300 -> "Punkt krzywizny odrzucony: odchyłka ${c.deviationMm} mm wygląda błędnie — celuj w ścianę przy podłodze"
            abs(heightDiffCm) > 20 -> "Punkt krzywizny odrzucony: inna wysokość niż końce ściany (${heightDiffCm} cm)"
            existing.any { anchor ->
                val p = anchor.pose
                val old = MeasurementMath.curvature(wall, a, b, floatArrayOf(p.tx(), p.ty(), p.tz()))
                old != null && abs(old.alongMm - c.alongMm) < 300
            } -> "Punkt krzywizny odrzucony: za blisko poprzedniego punktu krzywizny (min. 300 mm wzdłuż ściany)"
            else -> null
        }
        if (reject != null) {
            statusUi(reject, toast = true)
            return false
        }
        curvatureAnchors.getOrPut(wall) { mutableListOf() }.add(createAnchor())
        statusUi("Krzywizna ${'A' + wall}: odchyłka ${c!!.deviationMm} mm na ${c.alongMm} mm (${c.percent}%). Dodaj kolejny albo zakończ Krzyw.")
        return true
    }

    private fun finalizeControlPoint(point: FloatArray, createAnchor: () -> Anchor): Boolean {
        if (controlAnchors.size >= 2) {
            statusUi("Kontrola: wynik już policzony — wybierz opcję w oknie albo wyłącz Kontrolę", toast = true)
            return false
        }
        if (controlAnchors.size == 1) {
            val first = controlAnchors.first().pose
            val firstPoint = floatArrayOf(first.tx(), first.ty(), first.tz())
            val lenMm = MeasurementMath.distanceMm(firstPoint, point)
            val heightDiffCm = ((point[1] - firstPoint[1]) * 100f).roundToInt()
            val reject = when {
                lenMm < 300 -> "Kontrola odrzucona: za blisko pierwszego końca ($lenMm mm)"
                lenMm > 10000 -> "Kontrola odrzucona: $lenMm mm wygląda błędnie (maks. 10 m)"
                abs(heightDiffCm) > 20 -> "Kontrola odrzucona: końce na innej wysokości (${heightDiffCm} cm)"
                else -> null
            }
            if (reject != null) {
                statusUi(reject, toast = true)
                return false
            }
            controlAnchors.add(createAnchor())
            val wall = collectWallIdx
            val reference = computeMetrics(lastPointsSnapshot, applyManual = false).first.getOrNull(wall)
            if (reference == null) {
                clearControlRequested.set(true)
                captureMode = CaptureMode.LAYOUT
                runOnUiThread { refreshModeButtons() }
                statusUi("Kontrola: brak ściany odniesienia", toast = true)
                return false
            }
            val verdict = MeasurementMath.controlVerdict(reference, lenMm)
            val average = (reference + lenMm) / 2
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val builder = AlertDialog.Builder(this@MainActivity)
                    .setTitle("Pomiar kontrolny ściany ${'A' + wall}")
                    .setMessage("Pomiar AR: $reference mm\nKontrola: $lenMm mm\nWynik: $verdict\n\nŚrednia: $average mm (zapisze się jako korekta z miarki).")
                    .setOnCancelListener {
                        clearControlRequested.set(true)
                        txtStatus.text = "Kontrola ściany ${'A' + wall}: postaw 2 punkty na końcach ściany"
                    }
                if (!verdict.startsWith("DUŻY")) builder.setPositiveButton("Użyj średniej") { _, _ ->
                        manualWallsMm[wall] = average
                        controlSummary = "ściana ${'A' + wall}: $reference vs $lenMm mm, użyto średniej $average mm"
                        clearControlRequested.set(true)
                        captureMode = CaptureMode.LAYOUT
                        refreshModeButtons()
                        updateMeasurementUi(lastPointsSnapshot)
                    }
                    .setNeutralButton("Zostaw obecny") { _, _ ->
                        controlSummary = "ściana ${'A' + wall}: $reference vs $lenMm mm, zostawiono $reference mm"
                        clearControlRequested.set(true)
                        captureMode = CaptureMode.LAYOUT
                        refreshModeButtons()
                        updateMeasurementUi(lastPointsSnapshot)
                    }
                builder.setNegativeButton("Zmierz jeszcze raz") { _, _ ->
                        clearControlRequested.set(true)
                        txtStatus.text = "Kontrola ściany ${'A' + wall}: postaw 2 punkty na końcach ściany"
                    }
                    .show()
            }
            return true
        }
        controlAnchors.add(createAnchor())
        statusUi("Kontrola ${'A' + collectWallIdx}: pierwszy koniec zapisany — postaw drugi koniec ściany")
        return false
    }

    private fun finalizeHeightPoint(point: FloatArray, createAnchor: () -> Anchor): Boolean {
        return if (collectHeightStage == 1) {
            try { heightFloorAnchor?.detach() } catch (_: Throwable) {}
            heightFloorAnchor = createAnchor()
            heightFloorPoint = point.copyOf()
            heightStage = 2
            statusUi("Podłoga zapisana. Teraz wyceluj w sufit nad tym miejscem i kliknij + Punkt")
            false
        } else if (collectHeightStage == 2) {
            val floor = heightFloorAnchor?.pose?.let {
                floatArrayOf(it.tx(), it.ty(), it.tz())
            } ?: heightFloorPoint
            if (floor == null) {
                heightStage = 1
                statusUi("Brak punktu podłogi — wyceluj w podłogę przy ścianie i kliknij + Punkt", toast = true)
                return false
            }
            val xzMm = run {
                val wallPts = lastPointsSnapshot
                if (wallPts.size >= 2 && heightFloorAnchor == null) {
                    // Odległość od łamanej zabudowy, nie od jej środka —
                    // sufit nad narożnikiem długiej ściany jest poprawny.
                    var best = Int.MAX_VALUE
                    for (i in 0 until wallPts.size - 1) {
                        val c = MeasurementMath.curvature(i, wallPts[i], wallPts[i + 1], point)
                        if (c != null) best = minOf(best, kotlin.math.abs(c.deviationMm))
                    }
                    if (best == Int.MAX_VALUE) MeasurementMath.distanceMm(floor, point) else best
                } else {
                    MeasurementMath.distanceMm(floor, point)
                }
            }
            val ceilingMm = (abs(point[1] - floor[1]) * 1000f).roundToInt()
            when {
                xzMm > 1200 -> {
                    statusUi("Punkt sufitu odrzucony: $xzMm mm od zabudowy w poziomie. Celuj w sufit nad zabudową", toast = true)
                    false
                }
                ceilingMm !in 1800..3500 -> {
                    statusUi("Wynik $ceilingMm mm wygląda błędnie — wyceluj dokładniej w sufit i kliknij + Punkt jeszcze raz", toast = true)
                    false
                }
                else -> {
                    measuredCeilingMm = ceilingMm
                    heightStage = 0
                    captureMode = CaptureMode.LAYOUT
                    try { heightFloorAnchor?.detach() } catch (_: Throwable) {}
                    heightFloorAnchor = null
                    heightFloorPoint = null
                    syncRendererConfig()
                    runOnUiThread {
                        refreshHeightButton()
                        txtStatus.text = "Sufit: $ceilingMm mm — zabudowa ${effectiveHeightMm()} mm (30 mm luzu montażowego)"
                        Toast.makeText(this@MainActivity, "Sufit: $ceilingMm mm", Toast.LENGTH_LONG).show()
                    }
                    updateMeasurementUi(lastPointsSnapshot)
                    true
                }
            }
        } else false
    }

    private fun recomputeCurvatureSnapshot(pts: List<FloatArray>) {
        if (loadedMode) return
        val out = mutableListOf<CurvatureMeasurement>()
        curvatureAnchors.entries.sortedBy { it.key }.forEach { (wall, anchors) ->
            if (pts.size <= wall + 1) return@forEach
            anchors.forEach { anchor ->
                val p = anchor.pose
                MeasurementMath.curvature(
                    wall, pts[wall], pts[wall + 1], floatArrayOf(p.tx(), p.ty(), p.tz())
                )?.let { out.add(CurvatureMeasurement(it.wallIndex, it.deviationMm, it.alongMm, it.percent)) }
            }
        }
        curvatureSnapshot = out
    }

    private fun uiSignature(pts: List<FloatArray>): String =
        pts.joinToString(";") { p -> p.joinToString(",") { (it * 1000f).roundToInt().toString() } } +
            "|" + curvatureSnapshot.joinToString(",") { "${it.wallIndex}:${it.deviationMm}@${it.alongMm}" } +
            "|$controlSummary"

    private fun trackingReasonPl(reason: TrackingFailureReason?): String = when (reason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> "za ciemno"
        TrackingFailureReason.EXCESSIVE_MOTION -> "za szybki ruch"
        TrackingFailureReason.INSUFFICIENT_FEATURES -> "za mało szczegółów w kadrze"
        TrackingFailureReason.CAMERA_UNAVAILABLE -> "kamera niedostępna"
        TrackingFailureReason.BAD_STATE -> "AR się restartuje"
        else -> "brak pozycji"
    }

    // 2.3 / nr 4: format kąta i szczelina blatu przy odchyleniu od 90°
    private fun formatAnglePl(deg: Double): String =
        String.format(Locale("pl", "PL"), "%.1f", deg)

    private fun countertopDeviationMm(angleDeg: Double, depthMm: Int): Int =
        MeasurementMath.countertopDeviationMm(angleDeg, depthMm)

    private fun angleInfoText(angles: List<Double>): String {
        if (angles.isEmpty()) return ""
        val depthMm = effectiveDepthMm()
        val parts = angles.filter { it.isFinite() }.map { deg ->
            val dev = countertopDeviationMm(deg, depthMm)
            val note = when {
                deg < 75.0 || deg > 105.0 -> "kąt wygląda błędnie — sprawdź punkty narożnika"
                dev > 4 -> "szczelina blatu (${depthLabel()}): ~$dev mm — docinać pod kątem"
                dev < -4 -> "zakładka/docinka blatu: ~${abs(dev)} mm — docinać pod kątem"
                else -> "odchyłka blatu: ~$dev mm — praktycznie prosto"
            }
            "${formatAnglePl(deg)}\u00B0, $note"
        }
        return " · Kąt: " + parts.joinToString(" / ")
    }

    private fun computeMetrics(pts: List<FloatArray>, applyManual: Boolean = true): Triple<List<Int>, Int, List<Double>> {
        val walls = MeasurementMath.wallsMm(pts, if (applyManual) manualWallsMm else emptyMap())
        val netMm = MeasurementMath.netMm(walls, effectiveDepthMm())
        return Triple(walls, netMm, MeasurementMath.anglesDeg(pts))
    }

    private fun calcDrcSummary(wallsMm: List<Int>): String =
        MeasurementMath.drcSummary(wallsMm, effectiveDepthMm(), isWardrobe)

    private fun calcPriceRange(netMm: Int): String =
        MeasurementMath.priceRange(netMm, isWardrobe, effectiveHeightMm())

    private fun completenessOf(snap: SavedMeasurement): MeasurementMath.Completeness =
        MeasurementMath.completeness(
            wallsMm = snap.wallsMm,
            depthMm = snap.depthMm,
            anglesDeg = snap.anglesDeg,
            hasCeiling = snap.ceilingMm != null,
            hasControl = snap.controlSummary.isNotBlank() && !snap.controlSummary.startsWith("Import"),
            curvatureCount = snap.curvatures.size,
            manualCount = snap.manualWallsMm.size,
            stale = anchorsStale && !loadedMode
        )

    private fun layoutCode(wallCount: Int): String = when (wallCount) {
        0, 1 -> "I"
        2 -> "L"
        else -> "U"
    }

    private fun buildSnapshotOrWarn(warnMsg: String, silent: Boolean = false): SavedMeasurement? {
        if (collectingUi && !silent) {
            Toast.makeText(this, "Poczekaj — zbieram próbki punktu", Toast.LENGTH_SHORT).show()
            return null
        }
        if (anchorsStale && !loadedMode && !silent) {
            Toast.makeText(
                this,
                "UWAGA: śledzenie utracone — eksportuję ostatni dobry pomiar, sprawdź wymiary",
                Toast.LENGTH_LONG
            ).show()
        }
        val pts = lastPointsSnapshot
        if (pts.size < 2) {
            if (!silent) Toast.makeText(this, warnMsg, Toast.LENGTH_SHORT).show()
            return null
        }
        val (walls, netMm, angles) = computeMetrics(pts)
        val layout = layoutCode(walls.size)
        val kindLabel = if (isWardrobe) "Szafa" else "Kuchnia"
        val hMm = effectiveHeightMm()
        val dMm = effectiveDepthMm()
        val dec = decors[decorIdx]
        val drc = calcDrcSummary(walls)
        val price = calcPriceRange(netMm)
        val src = "ar_apk_v" + BuildConfig.VERSION_NAME.replace(".", "")
        val token = ProjectCodec.buildToken(
            source = src,
            isWardrobe = isWardrobe,
            wallsMm = walls,
            netMm = netMm,
            heightMm = hMm,
            depthMm = dMm,
            decorCode = dec.code,
            ledToken = ledTokens[ledIdx],
            anglesDeg = angles,
            manualWallsMm = manualWallsMm,
            curvatures = curvatureSnapshot,
            ceilingMm = measuredCeilingMm
        )
        val origin = pts.first()
        val rawPoints = pts.map { point ->
            listOf(
                ((point[0] - origin[0]) * 1000f).roundToInt(),
                ((point[1] - origin[1]) * 1000f).roundToInt(),
                ((point[2] - origin[2]) * 1000f).roundToInt()
            )
        }
        val photoPath = when {
            loadedMode -> loadedPhotoPath
            lastPhotoMs > 0L && measurementStartedMs > 0L && lastPhotoMs >= measurementStartedMs ->
                File(filesDir, "last_ar.jpg").absolutePath
            else -> ""
        }
        return SavedMeasurement(
            id = loadedId ?: "m_${System.currentTimeMillis()}",
            date = ProjectStore.nowStamp(),
            name = loadedName ?: "$kindLabel $layout (${netMm}mm)",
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
            token = token,
            rawPointsMm = rawPoints,
            manualWallsMm = manualWallsMm.toMap(),
            curvatures = curvatureSnapshot,
            controlSummary = controlSummary,
            ceilingMm = measuredCeilingMm,
            photoPath = photoPath,
            isWardrobe = isWardrobe,
            heightIdx = heightIdx,
            depthIdx = depthIdx,
            decorIdx = decorIdx,
            ledIdx = ledIdx,
            interiorSign = furnitureRenderer.interiorSign(),
            customHeightMm = customHeightMm,
            customDepthMm = customDepthMm
        )
    }

    /** Autosave w onPause: niezapisany pomiar przeżyje zabicie procesu i zmianę motywu. */
    private fun saveDraftQuietly() {
        try {
            if (lastPointsSnapshot.size >= 2) {
                if (!draftSuppressed) buildSnapshotOrWarn("", silent = true)?.let { projectStore.saveDraft(it, loadedPersisted) }
            }
        } catch (_: Exception) { }
    }

    private fun updateMeasurementUi
(pts: List<FloatArray>) {
        draftSuppressed = false
        val (walls, netMm, angles) = computeMetrics(pts)
        val kindLabel = if (isWardrobe) "Szafa" else "Kuchnia"
        val layout = layoutCode(walls.size)
        val dec = decors[decorIdx]
        val manualNote = if (manualWallsMm.isNotEmpty()) " · * z miarki" else ""
        val infoLine = "W: ${heightLabel()} · Gł: ${depthLabel()} · ${dec.label} (${dec.code}) · ${ledLabels[ledIdx]}$manualNote"

        runOnUiThread {
            if (walls.isEmpty()) {
                txtStatus.text = if (pts.size == 1) "Punkt P1 zapisany — wyceluj w P2 i kliknij + Punkt"
                else "Kaszmir AR v${BuildConfig.VERSION_NAME} · Wyceluj w róg przy podłodze i kliknij + Punkt"
                txtMeasure.text = "0 mm · Punkty: ${pts.size} · $kindLabel ($layout)"
                txtPrice.text = infoLine
            } else {
                val wallsText = walls.mapIndexed { i, w -> "${('A' + i)}:${w}${if (manualWallsMm.containsKey(i)) "*" else ""}" }.joinToString(" + ")
                val angText = angleInfoText(angles)
                val drc = calcDrcSummary(walls)
                val price = calcPriceRange(netMm)
                val curvNote = if (curvatureSnapshot.isNotEmpty()) {
                    " · Krzyw.: " + curvatureSnapshot.joinToString(", ") {
                        "${('A' + it.wallIndex)} ${it.deviationMm} mm"
                    }
                } else ""
                val staleNote = if (anchorsStale && !loadedMode) " · UWAGA: śledzenie utracone, pokazuję ostatni dobry pomiar" else ""
                if (System.currentTimeMillis() - lastStatusMs > 4000L) {
                    val completeness = MeasurementMath.completeness(
                        wallsMm = walls, depthMm = effectiveDepthMm(), anglesDeg = angles,
                        hasCeiling = measuredCeilingMm != null,
                        hasControl = controlSummary.isNotBlank() && !controlSummary.startsWith("Import"),
                        curvatureCount = curvatureSnapshot.size,
                        manualCount = manualWallsMm.size,
                        stale = anchorsStale && !loadedMode
                    )
                    txtStatus.text = "DRC: $drc$curvNote$staleNote · Kompletność ${completeness.scorePercent}%"
                }
                txtMeasure.text = "$wallsText mm (netto $netMm)$angText"
                txtPrice.text = "$price · $infoLine"
            }
        }
    }


    // 2.2 / nr 3: ręczna korekta ściany z miarki
    private fun showWallCorrectionDialog() {
        val pts = lastPointsSnapshot
        val (walls, _, _) = computeMetrics(pts)
        if (walls.isEmpty()) {
            Toast.makeText(this, "Najpierw postaw minimum 2 punkty, potem poprawisz ścianę z miarki", Toast.LENGTH_SHORT).show()
            return
        }
        val (rawWalls, _, _) = computeMetrics(pts, applyManual = false)
        val labels = walls.mapIndexed { i, w ->
            val src = if (manualWallsMm.containsKey(i)) "z miarki, AR: ${rawWalls[i]} mm" else "z AR"
            "Ściana ${('A' + i)}: $w mm ($src)"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Korekta z miarki — wybierz ścianę")
            .setItems(labels) { _, which -> showWallValueDialog(which, walls[which], rawWalls[which]) }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun showWallValueDialog(wallIdx: Int, currentMm: Int, rawMm: Int) {
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(currentMm.toString())
            setSelection(text.length)
            hint = "np. 3050"
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("Ściana ${('A' + wallIdx)} — wymiar z miarki (mm)")
            .setMessage("Pomiar AR: $rawMm mm. Wpisz wymiar z miarki/lasera — netto, moduły i cena przeliczą się od razu.")
            .setView(input)
            .setPositiveButton("Zapisz") { _, _ ->
                val value = input.text.toString().trim().toIntOrNull()
                if (value == null || value !in 300..10000) {
                    Toast.makeText(this, "Wpisz wymiar w mm, np. 3050 (zakres 300–10000)", Toast.LENGTH_LONG).show()
                } else {
                    manualWallsMm[wallIdx] = value
                    updateMeasurementUi(lastPointsSnapshot)
                    Toast.makeText(this, "Ściana ${('A' + wallIdx)}: $value mm (z miarki)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Anuluj", null)
        if (manualWallsMm.containsKey(wallIdx)) {
            builder.setNeutralButton("Usuń korektę") { _, _ ->
                manualWallsMm.remove(wallIdx)
                updateMeasurementUi(lastPointsSnapshot)
                Toast.makeText(this, "Ściana ${('A' + wallIdx)} wraca do pomiaru AR: $rawMm mm", Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    // 2.2 / nr 6: pomiar wysokości do sufitu albo wybór z listy
    private fun showHeightDialog() {
        val options = mutableListOf<String>()
        options.add("Zmierz wysokość AR (podłoga → sufit)")
        heightsCm.forEach { options.add("$it cm (z listy)") }
        if (measuredCeilingMm != null) options.add("Usuń zmierzony sufit (${measuredCeilingMm} mm)")
        if (customHeightMm != null) options.add("Usuń wysokość z importu (${customHeightMm} mm)")
        if (heightStage > 0) options.add("Anuluj pomiar wysokości")
        AlertDialog.Builder(this)
            .setTitle("Wysokość zabudowy — teraz: ${heightLabel()}")
            .setItems(options.toTypedArray()) { _, which ->
                when {
                    which == 0 -> startHeightMeasurement()
                    which in 1..heightsCm.size -> {
                        heightIdx = which - 1
                        measuredCeilingMm = null
                        customHeightMm = null
                        cancelHeightMeasurement()
                        captureMode = CaptureMode.LAYOUT
                        refreshModeButtons()
                        refreshHeightButton()
                        syncRendererConfig()
                        updateMeasurementUi(lastPointsSnapshot)
                    }
                    options[which].startsWith("Usuń wysokość z importu") -> {
                        customHeightMm = null
                        refreshHeightButton()
                        syncRendererConfig()
                        updateMeasurementUi(lastPointsSnapshot)
                        Toast.makeText(this, "Wysokość wraca do listy: ${heightsCm[heightIdx]} cm", Toast.LENGTH_SHORT).show()
                    }
                    options[which].startsWith("Usuń zmierzony sufit") -> {
                        measuredCeilingMm = null
                        cancelHeightMeasurement()
                        captureMode = CaptureMode.LAYOUT
                        refreshModeButtons()
                        refreshHeightButton()
                        syncRendererConfig()
                        updateMeasurementUi(lastPointsSnapshot)
                        Toast.makeText(this, "Wysokość wraca do listy: ${heightsCm[heightIdx]} cm", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        cancelHeightMeasurement()
                        captureMode = CaptureMode.LAYOUT
                        refreshModeButtons()
                        txtStatus.text = "Pomiar wysokości anulowany"
                    }
                }
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun startHeightMeasurement() {
        cancelHeightMeasurement()
        customHeightMm = null
        refreshHeightButton()
        cancelCollectRequested.set(true)
        clearControlRequested.set(true)
        captureMode = CaptureMode.HEIGHT
        refreshModeButtons()
        val pts = lastPointsSnapshot
        if (pts.isNotEmpty() && !loadedMode) {
            heightFloorPoint = floatArrayOf(
                pts.map { it[0] }.average().toFloat(),
                pts.map { it[1] }.average().toFloat(),
                pts.map { it[2] }.average().toFloat()
            )
            heightStage = 2
            txtStatus.text = "Mierzę sufit: wyceluj w sufit nad zabudową i kliknij + Punkt"
        } else {
            heightFloorPoint = null
            heightStage = 1
            txtStatus.text = "Mierzę wysokość: najpierw wyceluj w podłogę przy ścianie i kliknij + Punkt"
        }
        Toast.makeText(this, "Pomiar sufitu: celuj i klikaj + Punkt", Toast.LENGTH_LONG).show()
    }

    private fun openFoldersDialog() {
        val items = projectStore.loadAll()
        val labels = ArrayList<String>()
        labels.add("+ Zapisz bieżący pomiar w folderze")
        labels.add("Importuj projekt (KM1 / JSON)…")
        labels.add("Eksportuj kopię zapasową folderów…")
        labels.add("Importuj kopię zapasową folderów…")
        for (it in items) {
            labels.add("${it.name} · ${it.date} (${it.priceRange})")
        }
        AlertDialog.Builder(this)
            .setTitle("Foldery pomiarów (${items.size})")
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    0 -> saveCurrentMeasurementDialog()
                    1 -> showImportProjectDialog()
                    2 -> startExportBackup()
                    3 -> launchPicker { openBackupFile.launch(arrayOf("*/*")) }
                    else -> showSavedMeasurementDialog(items[which - 4])
                }
            }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    // ------------------------------------------ import projektu i kopia (2.6)

    private fun launchPicker(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            Toast.makeText(this, "Brak systemowego wyboru plików na tym telefonie — wklej projekt ze schowka", Toast.LENGTH_LONG).show()
        }
    }

    private fun showImportProjectDialog() {
        AlertDialog.Builder(this)
            .setTitle("Importuj projekt")
            .setMessage("Wczytaj wymiary z konfiguratora lub szkicu: token KM1| albo JSON. Projekt otworzy się do edycji (Miarka, PDF, WhatsApp) i będzie można zapisać go w folderach.")
            .setItems(arrayOf("Wklej KM1 / JSON ze schowka", "Wybierz plik (.json / .txt)", "Wpisz / wklej ręcznie")) { _, which ->
                when (which) {
                    0 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                        if (text.isBlank()) {
                            Toast.makeText(this, "Schowek jest pusty — najpierw skopiuj token KM1| albo JSON", Toast.LENGTH_LONG).show()
                        } else {
                            handleImportedProjectText(text)
                        }
                    }
                    1 -> launchPicker { openProjectFile.launch(arrayOf("*/*")) }
                    2 -> showPasteProjectDialog()
                }
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun showPasteProjectDialog() {
        val input = EditText(this).apply {
            hint = "KM1|typ=kuchnia|wA=3000|wB=2000|h=2600|d=600|…  albo  {\"scianyMm\":[3000,2000]}"
            minLines = 4
            gravity = android.view.Gravity.TOP
        }
        AlertDialog.Builder(this)
            .setTitle("Wklej projekt (KM1 / JSON)")
            .setView(input)
            .setPositiveButton("Wczytaj") { _, _ -> handleImportedProjectText(input.text.toString()) }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun handleImportedProjectText(text: String) {
        if (text.length > MAX_PROJECT_FILE_BYTES) {
            Toast.makeText(this, "Tekst projektu jest za duży (limit 2 MB) — wklej sam token KM1| albo JSON", Toast.LENGTH_LONG).show()
            return
        }
        val project = try {
            ProjectCodec.parseProject(text)
        } catch (e: Exception) {
            AlertDialog.Builder(this)
                .setTitle("Nie udało się wczytać projektu")
                .setMessage(e.message)
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val snap = buildImportedMeasurement(project)
        AlertDialog.Builder(this)
            .setTitle("Projekt wczytany: ${snap.name}")
            .setMessage(
                project.summary() + "\n\nNetto: ${snap.netMm} mm | ${snap.drcSummary}\nOrientacyjnie: ${snap.priceRange}\n" +
                    completenessOf(snap).summary +
                    (if (project.decorCode.isNotBlank() && !project.decorCode.equals(snap.decorCode, ignoreCase = true))
                        "\nUwaga: nieznany dekor ${project.decorCode} — podstawiono ${snap.decorLabel} (${snap.decorCode})." else "") +
                    (if (project.ledToken.isNotBlank() && project.ledToken.lowercase() !in listOf("brak", "none", "bez", "0", "3000k", "3k", "3000", "4000k", "4k", "4000") &&
                        ledLabels.none { it.equals(project.ledToken, ignoreCase = true) })
                        "\nUwaga: nieznane LED „${project.ledToken}” — podstawiono ${snap.ledLabel}." else "")
            )
            .setPositiveButton("Wczytaj do edycji") { _, _ -> loadMeasurement(snap, persisted = false) }
            .setNeutralButton("Zapisz w folderach") { _, _ ->
                if (projectStore.save(snap)) {
                    Toast.makeText(this, "Zapisano w folderach: ${snap.name}", Toast.LENGTH_LONG).show()
                    loadMeasurement(snap, persisted = true, confirmed = true)
                } else {
                    Toast.makeText(this, "Błąd zapisu folderu", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    /** Zamienia zaimportowany projekt na folder pomiaru (jak snapshot z AR, ale bez zdjęcia). */
    private fun buildImportedMeasurement(project: ProjectCodec.ImportedProject): SavedMeasurement {
        val netMm = MeasurementMath.netMm(project.wallsMm, project.depthMm)
        val decorIdxFound = decors.indexOfFirst {
            it.code.equals(project.decorCode, ignoreCase = true) ||
                (project.decorLabel.isNotBlank() && it.label.equals(project.decorLabel, ignoreCase = true))
        }
        val dec = if (decorIdxFound >= 0) decors[decorIdxFound] else decors[decorIdx]
        val ledIdxFound = when (project.ledToken.lowercase()) {
            "brak", "none", "bez", "0" -> 0
            "3000k", "3k", "3000" -> 1
            "4000k", "4k", "4000" -> 2
            else -> ledLabels.indexOfFirst { it.equals(project.ledToken, ignoreCase = true) }
        }
        val led = if (ledIdxFound >= 0) ledIdxFound else ledIdx
        val kindLabel = if (project.isWardrobe) "Szafa" else "Kuchnia"
        val name = project.name.ifBlank {
            val cityPart = if (project.city.isNotBlank()) " ${project.city}" else ""
            "Import$cityPart $kindLabel ${project.layout} (${netMm}mm)"
        }
        val src = project.source.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(40).ifBlank { "import" }
        return SavedMeasurement(
            id = "m_${System.currentTimeMillis()}",
            date = ProjectStore.nowStamp(),
            name = name,
            kind = kindLabel,
            layout = project.layout,
            wallsMm = project.wallsMm,
            netMm = netMm,
            anglesDeg = project.anglesDeg,
            heightMm = project.heightMm,
            depthMm = project.depthMm,
            decorLabel = dec.label,
            decorCode = dec.code,
            ledLabel = ledLabels[led],
            drcSummary = MeasurementMath.drcSummary(project.wallsMm, project.depthMm, project.isWardrobe),
            priceRange = MeasurementMath.priceRange(netMm, project.isWardrobe, project.heightMm),
            token = ProjectCodec.buildToken(
                source = src,
                isWardrobe = project.isWardrobe,
                wallsMm = project.wallsMm,
                netMm = netMm,
                heightMm = project.heightMm,
                depthMm = project.depthMm,
                decorCode = dec.code,
                ledToken = ledTokens[led],
                anglesDeg = project.anglesDeg,
                manualWallsMm = project.manualWallsMm,
                curvatures = project.curvatures,
                ceilingMm = project.ceilingMm
            ),
            rawPointsMm = ProjectCodec.pointsFromWallsAngles(project.wallsMm, project.anglesDeg),
            manualWallsMm = project.manualWallsMm,
            curvatures = project.curvatures,
            controlSummary = "Import projektu (${project.source})" +
                if (project.city.isNotBlank()) ", ${project.city}" else "",
            ceilingMm = project.ceilingMm,
            photoPath = "",
            isWardrobe = project.isWardrobe,
            heightIdx = heightsCm.indexOf(project.heightMm / 10).takeIf { project.heightMm % 10 == 0 } ?: -1,
            depthIdx = depthsCm.indexOf(project.depthMm / 10).takeIf { project.depthMm % 10 == 0 } ?: -1,
            decorIdx = if (decorIdxFound >= 0) decorIdxFound else decorIdx,
            ledIdx = led,
            interiorSign = 0,
            customHeightMm = project.heightMm.takeIf { it !in heightsCm.map { cm -> cm * 10 } && project.ceilingMm == null },
            customDepthMm = project.depthMm.takeIf { it !in depthsCm.map { cm -> cm * 10 } }
        )
    }

    private fun startExportBackup() {
        val count = projectStore.loadAll().size
        if (count == 0) {
            Toast.makeText(this, "Brak folderów do eksportu", Toast.LENGTH_LONG).show()
            return
        }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(java.util.Date())
        launchPicker { createBackupFile.launch("kaszmir-ar-kopia-$stamp.json") }
    }

    private fun exportBackupToUri(uri: Uri) {
        Toast.makeText(this, "Przygotowuję kopię zapasową…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val result = projectStore.exportBackup()
                val out = contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("Nie można otworzyć pliku do zapisu")
                out.use { it.write(result.json.toByteArray(Charsets.UTF_8)) }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val photoNote = when {
                        result.photosSkipped > 0 -> " Zdjęć w kopii: ${result.photosIncluded}, pominiętych: ${result.photosSkipped}."
                        result.photosIncluded > 0 -> " Zdjęć w kopii: ${result.photosIncluded}."
                        else -> ""
                    }
                    Toast.makeText(
                        this,
                        "Zapisano kopię: ${result.folderCount} folderów.$photoNote Trzymaj plik poza telefonem (np. Dysk Google).",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Błąd eksportu kopii: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun importBackupFromUri(uri: Uri) {
        readTextFileAsync(uri, MAX_BACKUP_FILE_BYTES) { text ->
            Thread {
                try {
                    val result = projectStore.importBackup(text)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        val limitNote = if (result.droppedOverLimit > 0)
                            " UWAGA: ${result.droppedOverLimit} folderów nie zmieściło się w limicie 100." else ""
                        AlertDialog.Builder(this)
                            .setTitle("Kopia wczytana")
                            .setMessage(
                                "Dodano folderów: ${result.added}. Pominięto duplikatów: ${result.skippedDuplicates}. " +
                                    "Razem w folderach: ${result.totalAfter}.$limitNote"
                            )
                            .setPositiveButton("Pokaż foldery") { _, _ -> openFoldersDialog() }
                            .setNegativeButton("Zamknij", null)
                            .show()
                    }
                } catch (e: ProjectCodec.ImportException) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(this)
                            .setTitle("Nie udało się wczytać kopii")
                            .setMessage(e.message)
                            .setPositiveButton("OK", null)
                            .show()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        Toast.makeText(this, "Błąd importu kopii — plik może być uszkodzony", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }

    /** Czyta plik tekstowy z selektora (limit rozmiaru), wynik na wątku UI. */
    private fun readTextFileAsync(uri: Uri, maxBytes: Long, onText: (String) -> Unit) {
        Thread {
            try {
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Nie można otworzyć pliku")
                val bytes = input.use { stream ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(chunk)
                        if (read < 0) break
                        buffer.write(chunk, 0, read)
                        if (buffer.size() > maxBytes) {
                            throw IllegalStateException("Plik jest za duży (limit ${maxBytes / (1024 * 1024)} MB)")
                        }
                    }
                    buffer.toByteArray()
                }
                val text = String(bytes, Charsets.UTF_8)
                runOnUiThread { if (!isFinishing && !isDestroyed) onText(text) }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    Toast.makeText(this, "Błąd odczytu pliku — wybierz plik jeszcze raz", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }


    private fun saveCurrentMeasurementDialog() {
        val snap = buildSnapshotOrWarn("Postaw min. 2 punkty, aby zapisać pomiar.") ?: return
        if (loadedMode && loadedId != null && loadedPersisted) {
            AlertDialog.Builder(this)
                .setTitle("Zapisać zmiany?")
                .setMessage("Edytujesz folder „${snap.name}”. Zapisać zmiany w tym folderze czy jako nowy pomiar?")
                .setPositiveButton("Zapisz zmiany") { _, _ ->
                    val toSave = snap.copy(photoPath = persistPhotoForSave(snap))
                    if (projectStore.update(toSave)) {
                        projectStore.clearDraft()
                        draftSuppressed = true
                        loadedPhotoPath = toSave.photoPath
                        Toast.makeText(this, "Zapisano zmiany: ${toSave.name}", Toast.LENGTH_SHORT).show()
                    } else {
                        if (projectStore.save(toSave)) {
                            Toast.makeText(this, "Folderu już nie było — zapisano jako nowy", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "Błąd zapisu folderu", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .setNeutralButton("Jako nowy") { _, _ -> askNameAndSave(snap.copy(id = "m_${System.currentTimeMillis()}")) }
                .setNegativeButton("Anuluj", null)
                .show()
        } else {
            askNameAndSave(snap)
        }
    }

    private fun askNameAndSave(snap: SavedMeasurement) {
        val input = EditText(this).apply { setText(snap.name); filters = arrayOf(android.text.InputFilter.LengthFilter(60)) }
        AlertDialog.Builder(this)
            .setTitle("Nazwa folderu / klienta")
            .setView(input)
            .setPositiveButton("Zapisz") { _, _ ->
                val customName = input.text.toString().trim().ifEmpty { snap.name }
                val named = snap.copy(name = customName)
                val toSave = named.copy(photoPath = persistPhotoForSave(named))
                if (projectStore.save(toSave)) {
                    projectStore.clearDraft()
                    draftSuppressed = true
                    if (loadedMode) {
                        loadedId = toSave.id
                        loadedPersisted = true
                        loadedName = toSave.name
                        loadedPhotoPath = toSave.photoPath
                    }
                    Toast.makeText(this, "Zapisano: $customName", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Błąd zapisu folderu — spróbuj jeszcze raz", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    /** Kopiuje bieżące zdjęcie AR do prywatnego pliku folderu, żeby późniejszy zrzut go nie nadpisał. */
    private fun persistPhotoForSave(snap: SavedMeasurement): String {
        val src = File(snap.photoPath)
        if (snap.photoPath.isBlank() || !src.isFile) return snap.photoPath
        val dir = File(filesDir, "photos").apply { mkdirs() }
        val safeId = snap.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).trim('_')
            .ifEmpty { "folder_${snap.id.hashCode().toUInt()}" }
        val dest = File(dir, "$safeId.jpg")
        if (src.absolutePath == dest.absolutePath) return dest.absolutePath
        return try {
            src.copyTo(dest, overwrite = true)
            dest.absolutePath
        } catch (_: Exception) {
            snap.photoPath
        }
    }

    private fun showSavedMeasurementDialog(sel: SavedMeasurement) {
        val details = buildString {
            append("Data: ${sel.date}\nUkład: ${sel.kind} ${sel.layout}\n")
            append("Ściany: ${sel.wallsMm.joinToString(", ")} mm\n")
            append("Netto: ${sel.netMm} mm | W: ${sel.heightMm} | Gł: ${sel.depthMm}\n")
            append("Dekor: ${sel.decorLabel} (${sel.decorCode})\nDRC: ${sel.drcSummary}\nCena: ${sel.priceRange}")
            append("\n" + completenessOf(sel).summary)
            if (sel.curvatures.isNotEmpty()) {
                append("\nKrzywizna: " + sel.curvatures.joinToString(", ") {
                    "${('A' + it.wallIndex)} ${it.deviationMm} mm"
                })
            }
            if (sel.controlSummary.isNotBlank()) append("\nKontrola: ${sel.controlSummary}")
            append("\n\n${sel.token}")
        }
        AlertDialog.Builder(this)
            .setTitle(sel.name)
            .setMessage(details)
            .setItems(arrayOf("Wczytaj / edytuj", "PDF A4", "Kopiuj KM1|", "Duplikuj folder", "Usuń folder")) { _, which ->
                when (which) {
                    0 -> loadMeasurement(sel)
                    1 -> generatePdfAsync(sel)
                    2 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("KM1", sel.token))
                        Toast.makeText(this, "Skopiowano KM1|", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        val copy = sel.copy(
                            id = "m_${System.currentTimeMillis()}",
                            name = (sel.name + " (kopia)").take(60),
                            date = ProjectStore.nowStamp()
                        )
                        val toSave = copy.copy(photoPath = persistPhotoForSave(copy))
                        Toast.makeText(
                            this,
                            if (projectStore.save(toSave)) "Zduplikowano: ${toSave.name}" else "Błąd duplikowania folderu",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    4 -> {
                        AlertDialog.Builder(this)
                            .setTitle("Usunąć folder?")
                            .setMessage("„${sel.name}” (${sel.date}) zostanie trwale usunięty z folderów. Tej operacji nie da się cofnąć.")
                            .setPositiveButton("Usuń") { _, _ ->
                                projectStore.deleteById(sel.id)
                                if (loadedId == sel.id) exitLoadedMode()
                                Toast.makeText(this, "Usunięto z folderów", Toast.LENGTH_SHORT).show()
                            }
                            .setNegativeButton("Anuluj", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    // 2.5 / nr 9: wczytanie zapisanego pomiaru do edycji (Miarka, konfiguracja, PDF/KM1/WA).
    private fun loadMeasurement(sel: SavedMeasurement, persisted: Boolean = true, confirmed: Boolean = false) {
        if (!confirmed && lastPointsSnapshot.size >= 2 && sel.id != loadedId) {
            AlertDialog.Builder(this)
                .setTitle("Masz bieżący pomiar")
                .setMessage("Wczytanie „${sel.name}” zastąpi bieżący pomiar na ekranie. Zapisane foldery zostają bez zmian. Kontynuować?")
                .setPositiveButton("Wczytaj") { _, _ -> loadMeasurement(sel, persisted, confirmed = true) }
                .setNegativeButton("Anuluj", null)
                .show()
            return
        }
        cancelCollectRequested.set(true)
        collectingUi = false
        val pts: List<FloatArray> = if (sel.rawPointsMm.size >= 2) {
            sel.rawPointsMm.map { p -> floatArrayOf(p[0] / 1000f, p[1] / 1000f, p[2] / 1000f) }
        } else {
            // Stary zapis bez surowych punktów: odtwarzamy łamaną ze ścian i kątów.
            reconstructPoints(sel)
        }
        if (pts.size < 2) {
            Toast.makeText(this, "Ten folder nie ma punktów do wczytania", Toast.LENGTH_LONG).show()
            return
        }
        clearRequested.set(true)
        loadedMode = true
        loadedPersisted = persisted
        loadedId = sel.id
        loadedName = sel.name
        loadedPhotoPath = sel.photoPath
        captureMode = CaptureMode.LAYOUT
        heightStage = 0
        isWardrobe = sel.isWardrobe
        if (sel.heightIdx in heightsCm.indices) heightIdx = sel.heightIdx
        else heightIdx = heightsCm.indexOf(sel.heightMm / 10).takeIf { it >= 0 } ?: heightIdx
        if (sel.depthIdx in depthsCm.indices) depthIdx = sel.depthIdx
        else depthIdx = depthsCm.indexOf(sel.depthMm / 10).takeIf { it >= 0 } ?: depthIdx
        if (sel.decorIdx in decors.indices) decorIdx = sel.decorIdx
        else decorIdx = decors.indexOfFirst { it.code == sel.decorCode }.takeIf { it >= 0 } ?: decorIdx
        if (sel.ledIdx in ledLabels.indices) ledIdx = sel.ledIdx
        else ledIdx = ledLabels.indexOf(sel.ledLabel).takeIf { it >= 0 } ?: ledIdx
        measuredCeilingMm = sel.ceilingMm
        customHeightMm = sel.customHeightMm
            ?: sel.heightMm.takeIf { sel.ceilingMm == null && it !in heightsCm.map { cm -> cm * 10 } }
        customDepthMm = sel.customDepthMm
            ?: sel.depthMm.takeIf { it !in depthsCm.map { cm -> cm * 10 } }
        manualWallsMm.clear()
        manualWallsMm.putAll(sel.manualWallsMm)
        curvatureSnapshot = sel.curvatures
        controlSummary = sel.controlSummary
        lastPointsSnapshot = pts
        btnKind.text = if (isWardrobe) "Szafa" else "Kuchnia"
        refreshDepthButton()
        btnDecor.text = decors[decorIdx].label
        btnLed.text = ledLabels[ledIdx]
        refreshHeightButton()
        refreshModeButtons()
        furnitureRenderer.setInteriorSign(sel.interiorSign)
        syncRendererConfig()
        updateMeasurementUi(pts)
        txtPreview.text = "Edytujesz folder „${sel.name}” — Miarka poprawia ściany, Foldery zapisuje zmiany"
        Toast.makeText(this, "Wczytano: ${sel.name}", Toast.LENGTH_SHORT).show()
    }

    private fun reconstructPoints(sel: SavedMeasurement): List<FloatArray> {
        if (sel.wallsMm.isEmpty()) return emptyList()
        val pts = mutableListOf(floatArrayOf(0f, 0f, 0f))
        var directionRad = 0.0
        sel.wallsMm.forEachIndexed { i, wallMm ->
            val prev = pts.last()
            val lenM = wallMm / 1000f
            pts.add(
                floatArrayOf(
                    prev[0] + (kotlin.math.cos(directionRad) * lenM).toFloat(),
                    0f,
                    prev[2] + (kotlin.math.sin(directionRad) * lenM).toFloat()
                )
            )
            val angle = sel.anglesDeg.getOrNull(i) ?: 90.0
            directionRad += Math.toRadians(180.0 - angle)
        }
        return pts
    }

    private fun generatePdfAsync(snap: SavedMeasurement) {
        Toast.makeText(this, "Generuję PDF…", Toast.LENGTH_SHORT).show()
        Thread {
            val res = PdfReportGenerator.generateA4(this, snap)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess { path ->
                    Toast.makeText(this, "Zapisano PDF: $path", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(this, "Błąd PDF — spróbuj jeszcze raz", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun captureArScreenshot() {
        if (surfaceView.width <= 0 || surfaceView.height <= 0) return
        if (!screenshotInProgress.compareAndSet(false, true)) {
            Toast.makeText(this, "Zrzut już się zapisuje…", Toast.LENGTH_SHORT).show()
            return
        }
        if (!trackingOk && !loadedMode) {
            Toast.makeText(this, "Uwaga: brak stabilnego śledzenia — kadr może nie pokazywać zabudowy", Toast.LENGTH_LONG).show()
        }
        val bmp = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surfaceView, bmp, { copyResult ->
            if (copyResult != PixelCopy.SUCCESS) {
                screenshotInProgress.set(false)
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

            // Kopia do PDF (nr 10) — pomniejszona, w prywatnym katalogu aplikacji.
            // Kompresja i zapis poza wątkiem UI.
            Thread {
            try {
                val maxSide = 1600
                val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1), true
                    )
                } else bmp
                FileOutputStream(File(filesDir, "last_ar.jpg")).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                lastPhotoMs = System.currentTimeMillis()
                if (loadedMode) loadedPhotoPath = File(filesDir, "last_ar.jpg").absolutePath
            } catch (_: Exception) { }
            val saved = saveJpegToGallery(bmp)
            screenshotInProgress.set(false)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) Toast.makeText(this, saved, Toast.LENGTH_LONG).show()
            }
            }.start()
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
                val outStream = resolver.openOutputStream(uri)
                if (outStream == null) {
                    try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                    return "Błąd zapisu zdjęcia: brak strumienia"
                }
                outStream.use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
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

    private companion object {
        const val MAX_PROJECT_FILE_BYTES = 2L * 1024 * 1024
        const val MAX_BACKUP_FILE_BYTES = 64L * 1024 * 1024
    }
}
