package pl.kaszmirmeble.ar

import android.content.Context
import android.util.Base64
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
    val interiorSign: Int = 0,
    // 2.6: wysokość/głębokość spoza listy (np. z importu projektu) — pola addytywne.
    val customHeightMm: Int? = null,
    val customDepthMm: Int? = null
)

class ProjectStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("kaszmir_ar_folders_v15", Context.MODE_PRIVATE)

    fun loadAll(): MutableList<SavedMeasurement> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val parsed = try {
            JsonMini.parse(raw)
        } catch (_: Exception) {
            // Uszkodzony JSON: zachowaj surową kopię, zanim cokolwiek go nadpisze.
            prefs.edit().putString("items_backup_${System.currentTimeMillis()}", raw).commit()
            emptyList<Any?>()
        }
        val out = mutableListOf<SavedMeasurement>()
        for (entry in (parsed as? List<*>) ?: emptyList<Any?>()) {
            val map = entry as? Map<*, *> ?: continue
            @Suppress("UNCHECKED_CAST")
            ProjectCodec.itemFromMap(map as Map<String, Any?>)?.let { out.add(it) }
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

    // ------------------------------------------------- kopia zapasowa (2.6)

    data class ExportResult(val json: String, val folderCount: Int, val photosIncluded: Int, val photosSkipped: Int)

    data class ImportBackupResult(
        val added: Int,
        val skippedDuplicates: Int,
        val droppedOverLimit: Int,
        val totalAfter: Int,
        val exportedAt: String
    )

    /**
     * Eksport wszystkich folderów do jednego pliku JSON (ze zdjęciami w base64,
     * o ile plik zdjęcia istnieje i nie jest za duży). Wołać poza wątkiem UI.
     */
    fun exportBackup(): ExportResult {
        val items = loadAll()
        val photos = mutableMapOf<String, String>()
        var skipped = 0
        for (item in items) {
            if (item.photoPath.isBlank()) continue
            val file = File(item.photoPath)
            if (!file.isFile || file.length() > MAX_PHOTO_BYTES) {
                skipped++
                continue
            }
            try {
                photos[item.id] = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } catch (_: Exception) {
                skipped++
            }
        }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        return ExportResult(
            json = ProjectCodec.exportBackupJson(items, stamp, photos),
            folderCount = items.size,
            photosIncluded = photos.size,
            photosSkipped = skipped
        )
    }

    /**
     * Import kopii: dokłada brakujące foldery, niczego nie kasuje.
     * Duplikaty (ten sam folder) są pomijane. Wołać poza wątkiem UI.
     * Rzuca ProjectCodec.ImportException z polskim komunikatem przy złym pliku.
     */
    fun importBackup(text: String): ImportBackupResult {
        val backup = ProjectCodec.parseBackup(text)
        val existing = loadAll()
        var counter = 0
        val merge = ProjectCodec.mergeBackup(existing, backup.items) {
            "m_${System.currentTimeMillis()}_${counter++}"
        }
        // Zdjęcia z kopii zapisujemy jako pliki folderów (też po zmianie id).
        val photoDir = File(appContext.filesDir, "photos").apply { mkdirs() }
        val withPhotos = merge.merged.map { item ->
            val originalId = merge.remappedIds.entries.firstOrNull { it.value == item.id }?.key ?: item.id
            val base64 = backup.photoBase64ById[originalId]
            if (base64 == null || item.photoPath.isNotBlank()) {
                item
            } else {
                try {
                    val bytes = Base64.decode(base64, Base64.DEFAULT)
                    if (bytes.size > MAX_PHOTO_BYTES) {
                        item
                    } else {
                        val dest = File(photoDir, safePhotoFileName(item.id))
                        dest.writeBytes(bytes)
                        item.copy(photoPath = dest.absolutePath)
                    }
                } catch (_: Exception) {
                    item
                }
            }
        }
        val kept = withPhotos.take(MAX_ITEMS)
        val dropped = withPhotos.drop(MAX_ITEMS)
        if (!persist(kept)) {
            throw ProjectCodec.ImportException("Nie udało się zapisać folderów po imporcie kopii — spróbuj jeszcze raz.")
        }
        dropped.forEach { deletePhotoFile(it.photoPath) }
        return ImportBackupResult(
            added = merge.added.count { added -> kept.any { it.id == added.id } },
            skippedDuplicates = merge.skippedDuplicates,
            droppedOverLimit = dropped.size,
            totalAfter = kept.size,
            exportedAt = backup.exportedAt
        )
    }

    /** Id z kopii zapasowej może zawierać "../" — nazwa pliku zdjęcia jest zawsze bezpieczna. */
    private fun safePhotoFileName(id: String): String {
        val clean = id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).trim('_')
        return (clean.ifEmpty { "folder_${id.hashCode().toUInt()}" }) + ".jpg"
    }

    private fun deletePhotoFile(path: String) {
        if (path.isBlank()) return
        try {
            val f = File(path).canonicalFile
            val base = appContext.filesDir.canonicalFile
            if (f.path.startsWith(base.path + File.separator)) f.delete()
        } catch (_: Exception) { }
    }

    // ------------------------------------------------- autosave szkicu (2.7)

    /** Szkic bieżącego pomiaru — chroni przed utratą przy zabiciu procesu/zmianie motywu. */
    fun saveDraft(item: SavedMeasurement, persisted: Boolean) {
        prefs.edit()
            .putString("draft", JsonMini.stringify(ProjectCodec.itemToMap(item)))
            .putBoolean("draft_persisted", persisted)
            .commit()
    }

    fun draftPersisted(): Boolean = prefs.getBoolean("draft_persisted", false)

    fun loadDraft(): SavedMeasurement? {
        val raw = prefs.getString("draft", null) ?: return null
        val parsed = try { JsonMini.parse(raw) } catch (_: Exception) { null }
        @Suppress("UNCHECKED_CAST")
        return (parsed as? Map<*, *>)?.let { ProjectCodec.itemFromMap(it as Map<String, Any?>) }
    }

    fun clearDraft() {
        prefs.edit().remove("draft").remove("draft_persisted").commit()
    }

    private fun persist(list: List<SavedMeasurement>): Boolean {
        // commit(), nie apply(): zapis folderu ma przetrwać ubicie procesu.
        return prefs.edit().putString("items", ProjectCodec.itemsToJson(list)).commit()
    }

    companion object {
        private const val MAX_ITEMS = 100
        private const val MAX_PHOTO_BYTES = 4 * 1024 * 1024
        fun nowStamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
    }
}
