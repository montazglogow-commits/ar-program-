package pl.kaszmirmeble.ar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val token: String
)

class ProjectStore(context: Context) {
    private val prefs = context.getSharedPreferences("kaszmir_ar_folders_v15", Context.MODE_PRIVATE)

    fun loadAll(): MutableList<SavedMeasurement> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val out = mutableListOf<SavedMeasurement>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val wArr = o.optJSONArray("wallsMm") ?: JSONArray()
            val walls = mutableListOf<Int>()
            for (j in 0 until wArr.length()) walls.add(wArr.optInt(j))
            val aArr = o.optJSONArray("anglesDeg") ?: JSONArray()
            val angles = mutableListOf<Double>()
            for (j in 0 until aArr.length()) angles.add(aArr.optDouble(j))
            out.add(
                SavedMeasurement(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    name = o.optString("name"),
                    kind = o.optString("kind"),
                    layout = o.optString("layout"),
                    wallsMm = walls,
                    netMm = o.optInt("netMm"),
                    anglesDeg = angles,
                    heightMm = o.optInt("heightMm", 2600),
                    depthMm = o.optInt("depthMm", 600),
                    decorLabel = o.optString("decorLabel"),
                    decorCode = o.optString("decorCode"),
                    ledLabel = o.optString("ledLabel"),
                    drcSummary = o.optString("drcSummary"),
                    priceRange = o.optString("priceRange"),
                    token = o.optString("token")
                )
            )
        }
        return out
    }

    fun save(item: SavedMeasurement) {
        val list = loadAll()
        list.add(0, item)
        persist(list)
    }

    fun deleteAt(index: Int) {
        val list = loadAll()
        if (index in list.indices) {
            list.removeAt(index)
            persist(list)
        }
    }

    private fun persist(list: List<SavedMeasurement>) {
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
            arr.put(o)
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    companion object {
        fun nowStamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
    }
}
