package pl.kaszmirmeble.ar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CurvatureMeasurement(
    val wallIndex: Int,
    val deviationMm: Int,
    val alongMm: Int,
    val percent: Int
)

data class SavedMeasurement(
    val id: String,
    val date: String,
    val name: String,
    val kind: String,
    val layout: String,
    val wallsMm: List<Int>,
    val netMm: Int,
    val anglesDeg: List<Double>,
    val heightMm: Int,
    val depthMm: Int,
    val decorLabel: String,
    val decorCode: String,
    val ledLabel: String,
    val drcSummary: String,
    val priceRange: String,
    val token: String,
    // 2.5 / nr 9: surowe punkty względem P1 [x,y,z] w mm + stan edycji.
    // Pola addytywne — stare zapisy z 2.4 wczytują się bez zmian.
    val rawPointsMm: List<List<Int>> = emptyList(),
    val manualWallsMm: Map<Int, Int> = emptyMap(),
    val curvatures: List<CurvatureMeasurement> = emptyList(),
    val controlSummary: String = "",
    val ceilingMm: Int? = null,
    val photoPath: String = "",
    val isWardrobe: Boolean = false,
    val heightIdx: Int = -1,
    val depthIdx: Int = -1,
    val decorIdx: Int = -1,
    val ledIdx: Int = -1,
    val interiorSign: Int = 0
)

class ProjectStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("kaszmir_ar_folders_v15", Context.MODE_PRIVATE)

    fun loadAll(): MutableList<SavedMeasurement> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            // Uszkodzony JSON: zachowaj surową kopię, zanim cokolwiek go nadpisze.
            prefs.edit().putString("items_backup_${System.currentTimeMillis()}", raw).commit()
            JSONArray()
        }
        val out = mutableListOf<SavedMeasurement>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val walls = mutableListOf<Int>()
            val wArr = o.optJSONArray("wallsMm") ?: JSONArray()
            for (j in 0 until wArr.length()) walls.add(wArr.optInt(j))
            val angles = mutableListOf<Double>()
            val aArr = o.optJSONArray("anglesDeg") ?: JSONArray()
            for (j in 0 until aArr.length()) angles.add(aArr.optDouble(j))

            val rawPoints = mutableListOf<List<Int>>()
            val pArr = o.optJSONArray("rawPointsMm") ?: JSONArray()
            for (j in 0 until pArr.length()) {
                val p = pArr.optJSONArray(j) ?: continue
                if (p.length() >= 3) rawPoints.add(listOf(p.optInt(0), p.optInt(1), p.optInt(2)))
            }
            val manual = mutableMapOf<Int, Int>()
            val mObj = o.optJSONObject("manualWallsMm")
            if (mObj != null) {
                val keys = mObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    k.toIntOrNull()?.let { manual[it] = mObj.optInt(k) }
                }
            }
            val curvatures = mutableListOf<CurvatureMeasurement>()
            val cArr = o.optJSONArray("curvatures") ?: JSONArray()
            for (j in 0 until cArr.length()) {
                val c = cArr.optJSONObject(j) ?: continue
                curvatures.add(
                    CurvatureMeasurement(
                        wallIndex = c.optInt("wallIndex"),
                        deviationMm = c.optInt("deviationMm"),
                        alongMm = c.optInt("alongMm"),
                        percent = c.optInt("percent")
                    )
                )
            }
            if (walls.any { it !in 1..20000 }) continue
            out.add(
                SavedMeasurement(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    name = o.optString("name"),
                    kind = o.optString("kind"),
                    layout = o.optString("layout"),
                    wallsMm = walls,
                    netMm = o.optInt("netMm"),
                    anglesDeg = angles.map { if (it.isFinite()) it else Double.NaN },
                    heightMm = o.optInt("heightMm", 2600),
                    depthMm = o.optInt("depthMm", 600),
                    decorLabel = o.optString("decorLabel"),
                    decorCode = o.optString("decorCode"),
                    ledLabel = o.optString("ledLabel"),
                    drcSummary = o.optString("drcSummary"),
                    priceRange = o.optString("priceRange"),
                    token = o.optString("token"),
                    rawPointsMm = rawPoints,
                    manualWallsMm = manual,
                    curvatures = curvatures.filter { it.wallIndex in 0..2 && kotlin.math.abs(it.deviationMm) <= 1000 },
                    controlSummary = o.optString("controlSummary"),
                    ceilingMm = if (o.has("ceilingMm") && !o.isNull("ceilingMm")) o.optInt("ceilingMm").takeIf { it in 1800..3500 } else null,
                    photoPath = o.optString("photoPath"),
                    isWardrobe = o.optBoolean("isWardrobe", o.optString("kind") == "Szafa"),
                    heightIdx = o.optInt("heightIdx", -1),
                    depthIdx = o.optInt("depthIdx", -1),
                    decorIdx = o.optInt("decorIdx", -1),
                    ledIdx = o.optInt("ledIdx", -1),
                    interiorSign = o.optInt("interiorSign", 0).coerceIn(-1, 1)
                )
            )
        }
        return out
    }

    fun save(item: SavedMeasurement): Boolean {
        val list = loadAll()
        list.removeAll { it.id == item.id }
        list.add(0, item)
        val trimmed = list.drop(MAX_ITEMS)
        val ok = persist(list.take(MAX_ITEMS))
        if (ok) trimmed.forEach { deletePhotoFile(it.photoPath) }
        return ok
    }

    /** Aktualizacja po id — nie po indeksie, który mógł się zmienić. */
    fun update(item: SavedMeasurement): Boolean {
        val list = loadAll()
        val idx = list.indexOfFirst { it.id == item.id }
        if (idx < 0) return false
        list[idx] = item
        return persist(list)
    }

    fun deleteById(id: String): Boolean {
        val list = loadAll()
        val removed = list.filter { it.id == id }
        if (removed.isEmpty()) return false
        list.removeAll { it.id == id }
        val ok = persist(list)
        if (ok) removed.forEach { deletePhotoFile(it.photoPath) }
        return ok
    }

    private fun deletePhotoFile(path: String) {
        if (path.isBlank()) return
        try {
            val f = File(path).canonicalFile
            val base = appContext.filesDir.canonicalFile
            if (f.path.startsWith(base.path + File.separator)) f.delete()
        } catch (_: Exception) { }
    }

    private fun persist(list: List<SavedMeasurement>): Boolean {
        val arr = JSONArray()
        for (it in list) {
            val o = JSONObject()
            o.put("id", it.id)
            o.put("date", it.date)
            o.put("name", it.name)
            o.put("kind", it.kind)
            o.put("layout", it.layout)
            o.put("wallsMm", JSONArray(it.wallsMm))
            o.put("netMm", it.netMm)
            o.put("anglesDeg", JSONArray(it.anglesDeg))
            o.put("heightMm", it.heightMm)
            o.put("depthMm", it.depthMm)
            o.put("decorLabel", it.decorLabel)
            o.put("decorCode", it.decorCode)
            o.put("ledLabel", it.ledLabel)
            o.put("drcSummary", it.drcSummary)
            o.put("priceRange", it.priceRange)
            o.put("token", it.token)
            o.put("rawPointsMm", JSONArray(it.rawPointsMm.map { p -> JSONArray(p) }))
            val manual = JSONObject()
            it.manualWallsMm.forEach { (k, v) -> manual.put(k.toString(), v) }
            o.put("manualWallsMm", manual)
            o.put("curvatures", JSONArray(it.curvatures.map { c ->
                JSONObject()
                    .put("wallIndex", c.wallIndex)
                    .put("deviationMm", c.deviationMm)
                    .put("alongMm", c.alongMm)
                    .put("percent", c.percent)
            }))
            o.put("controlSummary", it.controlSummary)
            if (it.ceilingMm != null) o.put("ceilingMm", it.ceilingMm)
            o.put("photoPath", it.photoPath)
            o.put("isWardrobe", it.isWardrobe)
            o.put("heightIdx", it.heightIdx)
            o.put("depthIdx", it.depthIdx)
            o.put("decorIdx", it.decorIdx)
            o.put("ledIdx", it.ledIdx)
            o.put("interiorSign", it.interiorSign)
            arr.put(o)
        }
        // commit(), nie apply(): zapis folderu ma przetrwać ubicie procesu.
        return prefs.edit().putString("items", arr.toString()).commit()
    }

    companion object {
        private const val MAX_ITEMS = 100
        fun nowStamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
    }
}
