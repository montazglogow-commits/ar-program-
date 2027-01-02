package pl.kaszmirmeble.ar

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Import projektu (KM1 / JSON z konfiguratora lub szkicu) oraz format kopii
 * zapasowej folderów. Czysta logika bez Androida — testowana na JVM.
 *
 * Obsługiwane wejścia importu:
 *  - token KM1| z aplikacji, np. KM1|src=ar_apk_v25|typ=kuchnia|uklad=L|wA=3000|wB=2000|net=4400|h=2600|d=600|decor=5981_BS|led=3000K|ang=90.0
 *    (może być wklejony razem z całą wiadomością — token jest wyłuskiwany z tekstu),
 *  - JSON, np. {"nazwa":"Kowalski","typ":"kuchnia","scianyMm":[3000,2000],"wysokoscMm":2600,
 *    "glebokoscMm":600,"dekor":"5981_BS","led":"3000K","katy":[90.5]}
 *    Aliasy pól po polsku i angielsku; wymiary mogą być w mm, w polach *Cm w cm,
 *    a jako tekst z jednostką ("305 cm", "3,05 m"). Gołe liczby ścian <= 500 traktujemy
 *    jako cm (szkic), wysokość <= 400 jako cm, głębokość <= 150 jako cm — zawsze z ostrzeżeniem.
 */
object ProjectCodec {

    class ImportException(message: String) : Exception(message)

    data class ImportedProject(
        val name: String,
        val isWardrobe: Boolean,
        val wallsMm: List<Int>,
        val anglesDeg: List<Double>,
        val heightMm: Int,
        val depthMm: Int,
        val decorCode: String,
        val decorLabel: String,
        val ledToken: String,
        val manualWallsMm: Map<Int, Int>,
        val curvatures: List<CurvatureMeasurement>,
        val ceilingMm: Int?,
        val city: String,
        val source: String,
        val warnings: List<String>
    ) {
        val layout: String get() = layoutCode(wallsMm.size)
        fun summary(): String = buildString {
            append(if (isWardrobe) "Szafa" else "Kuchnia").append(" (").append(layout).append(")\n")
            append("Ściany: ").append(wallsMm.mapIndexed { i, w -> "${'A' + i}=$w" }.joinToString(", ")).append(" mm\n")
            append("Wysokość: ").append(heightMm).append(" mm | Głębokość: ").append(depthMm).append(" mm")
            if (decorCode.isNotBlank() || decorLabel.isNotBlank())
                append("\nDekor: ").append(listOf(decorLabel, decorCode).filter { it.isNotBlank() }.joinToString(" "))
            if (ledToken.isNotBlank()) append("\nLED: ").append(ledToken)
            if (city.isNotBlank()) append("\nMiejscowość: ").append(city)
            if (warnings.isNotEmpty()) append("\n\nUwaga:\n• ").append(warnings.joinToString("\n• "))
        }
    }

    fun layoutCode(wallCount: Int): String = when (wallCount) {
        0, 1 -> "I"
        2 -> "L"
        else -> "U"
    }

    // ------------------------------------------------------------------ import

    fun parseProject(rawText: String): ImportedProject {
        val text = rawText.trim().trim('\uFEFF')
        if (text.isEmpty()) throw ImportException("Pusty tekst — wklej token KM1| albo JSON projektu.")
        if (text.startsWith("{") || text.startsWith("[")) return parseJsonProject(text)
        val km1 = extractKm1(text)
            ?: throw ImportException("Nie znaleziono tokenu KM1| ani JSON. Wklej cały token KM1|… albo plik JSON z konfiguratora.")
        return parseKm1(km1)
    }

    /** Wyłuskuje token KM1| z dłuższej wiadomości (np. wklejonej z WhatsAppa). */
    fun extractKm1(text: String): String? {
        val idx = text.indexOf("KM1|")
        if (idx < 0) return null
        val tail = text.substring(idx)
        val line = tail.lineSequence().first().trim()
        // Token nie zawiera spacji — odetnij ewentualny dalszy tekst po spacji.
        return line.substringBefore(' ').substringBefore('\t').trim().trimEnd('.', ',', ';')
    }

    fun parseKm1(token: String): ImportedProject {
        val parts = token.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.firstOrNull() != "KM1") throw ImportException("To nie jest token KM1|.")
        val fields = LinkedHashMap<String, String>()
        for (part in parts.drop(1)) {
            val eq = part.indexOf('=')
            if (eq > 0) fields[part.substring(0, eq).trim().lowercase()] = part.substring(eq + 1).trim()
        }
        val warnings = mutableListOf<String>()

        val walls = mutableListOf<Int>()
        for (letter in listOf("a", "b", "c")) {
            fields["w$letter"]?.let { v -> parseMm(v)?.let { walls.add(it) } }
        }
        if (walls.isEmpty()) {
            val listRaw = fields["walls"] ?: fields["sciany"] ?: fields["ściany"]
            if (listRaw != null) walls.addAll(parseMmList(listRaw))
        }
        if (walls.isEmpty()) {
            throw ImportException(
                "Ten token KM1| nie zawiera wymiarów ścian (wA/wB/wC) — tak wygląda kod ze strony WWW. " +
                    "Wczytaj token z aplikacji/konfiguratora albo JSON z wymiarami."
            )
        }
        val typ = (fields["typ"] ?: fields["type"] ?: "").lowercase()
        val height = fields["h"]?.let { parseMm(it) } ?: run { warnings.add("Brak wysokości (h) — przyjęto 2600 mm."); 2600 }
        val depth = fields["d"]?.let { parseMm(it) } ?: run { warnings.add("Brak głębokości (d) — przyjęto 600 mm."); 600 }
        return buildImported(
            name = fields["nazwa"] ?: fields["name"] ?: fields["klient"] ?: "",
            isWardrobe = typ.contains("szaf"),
            wallsRaw = walls,
            anglesRaw = (fields["ang"] ?: fields["katy"] ?: fields["kąty"])?.let { parseDoubleList(it) } ?: emptyList(),
            heightRaw = height,
            depthRaw = depth,
            decorCode = fields["decor"] ?: fields["dekor"] ?: "",
            decorLabel = fields["decorlabel"] ?: "",
            ledToken = fields["led"] ?: "",
            manualWallsMm = parseManual(fields["korekt"]),
            curvatures = parseCurvatures(fields["krzyw"]),
            ceilingMm = fields["sufit"]?.let { parseMm(it) },
            city = fields["miasto"] ?: fields["city"] ?: "",
            source = fields["src"] ?: "km1",
            warnings = warnings
        )
    }

    fun parseJsonProject(text: String): ImportedProject {
        val root = try {
            JsonMini.parse(text)
        } catch (e: JsonMini.JsonException) {
            throw ImportException("Błędny JSON: ${e.message}")
        }
        var obj = root as? Map<*, *>
            ?: throw ImportException("JSON projektu musi być obiektem { … }, nie tablicą ani liczbą.")
        @Suppress("UNCHECKED_CAST")
        var fields = obj as Map<String, Any?>
        // Kopia zapasowa ma inny przycisk — nie zgadujemy.
        if (fields["format"] == BACKUP_FORMAT || fields.containsKey("items")) {
            throw ImportException("To jest kopia zapasowa folderów — użyj „Importuj kopię zapasową”, nie importu projektu.")
        }
        // Zagnieżdżony projekt: {"projekt": { … }}
        for (key in listOf("projekt", "project", "pomiar", "measurement", "data")) {
            val nested = fields[key] as? Map<*, *>
            if (nested != null) {
                @Suppress("UNCHECKED_CAST")
                fields = nested as Map<String, Any?>
                break
            }
        }
        val warnings = mutableListOf<String>()

        // Sam token w JSON, bez wymiarów obok.
        val tokenText = str(fields, "token", "km1", "kod")
        val wallsFromFields = extractWalls(fields, warnings)
        if (wallsFromFields.isEmpty() && tokenText != null && tokenText.contains("KM1|")) {
            val fromToken = parseKm1(extractKm1(tokenText) ?: tokenText)
            val name = str(fields, "nazwa", "name", "klient", "client") ?: fromToken.name
            return fromToken.copy(name = name)
        }
        if (wallsFromFields.isEmpty()) {
            throw ImportException("W JSON nie ma wymiarów ścian. Oczekiwane np. \"scianyMm\": [3000, 2000] albo \"wA\": 3000, \"wB\": 2000.")
        }
        val typ = (str(fields, "typ", "type", "kind", "rodzaj") ?: "").lowercase()
        val height = dimMm(fields, listOf("wysokoscmm", "heightmm", "hmm"), listOf("wysokosccm", "heightcm"),
            listOf("wysokosc", "height", "h"), cmThreshold = 400)
            ?: run { warnings.add("Brak wysokości — przyjęto 2600 mm."); 2600 }
        val depth = dimMm(fields, listOf("glebokoscmm", "depthmm", "dmm"), listOf("glebokosccm", "depthcm"),
            listOf("glebokosc", "depth", "d"), cmThreshold = 150)
            ?: run { warnings.add("Brak głębokości — przyjęto 600 mm."); 600 }
        val angles = when (val a = first(fields, "anglesdeg", "ang", "katy", "kąty", "angles")) {
            is List<*> -> a.mapNotNull { (it as? Number)?.toDouble() ?: (it as? String)?.replace(',', '.')?.toDoubleOrNull() }
            is String -> parseDoubleList(a)
            is Number -> listOf(a.toDouble())
            else -> emptyList()
        }
        val manual = when (val m = first(fields, "manualwallsmm", "korekt", "korekta")) {
            is Map<*, *> -> m.entries.mapNotNull { (k, v) ->
                val idx = wallIndex(k.toString()) ?: return@mapNotNull null
                val mm = (v as? Number)?.toInt() ?: (v as? String)?.let { parseMm(it) } ?: return@mapNotNull null
                idx to mm
            }.toMap()
            is String -> parseManual(m)
            else -> emptyMap()
        }
        val curvatures = when (val c = first(fields, "krzyw", "curvatures", "krzywizna")) {
            is String -> parseCurvatures(c)
            is List<*> -> c.mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                @Suppress("UNCHECKED_CAST")
                val mm = m as Map<String, Any?>
                CurvatureMeasurement(
                    wallIndex = intOf(mm, "wallindex", "sciana") ?: 0,
                    deviationMm = intOf(mm, "deviationmm", "odchylkamm") ?: 0,
                    alongMm = intOf(mm, "alongmm", "namm") ?: 0,
                    percent = intOf(mm, "percent", "procent") ?: 0
                )
            }
            else -> emptyList()
        }
        return buildImported(
            name = str(fields, "nazwa", "name", "klient", "client", "title") ?: "",
            isWardrobe = typ.contains("szaf") || typ.contains("wardrobe"),
            wallsRaw = wallsFromFields,
            anglesRaw = angles,
            heightRaw = height,
            depthRaw = depth,
            decorCode = str(fields, "decor", "dekor", "decorcode", "koddekoru") ?: "",
            decorLabel = str(fields, "decorlabel", "nazwadekoru", "kolor") ?: "",
            ledToken = str(fields, "led", "ledtoken") ?: "",
            manualWallsMm = manual,
            curvatures = curvatures,
            ceilingMm = dimMm(fields, listOf("sufitmm", "ceilingmm"), listOf("sufitcm"), listOf("sufit", "ceiling"), cmThreshold = 400),
            city = str(fields, "miasto", "city", "miejscowosc") ?: "",
            source = str(fields, "src", "source", "zrodlo") ?: "json",
            warnings = warnings
        )
    }

    private fun buildImported(
        name: String,
        isWardrobe: Boolean,
        wallsRaw: List<Int>,
        anglesRaw: List<Double>,
        heightRaw: Int,
        depthRaw: Int,
        decorCode: String,
        decorLabel: String,
        ledToken: String,
        manualWallsMm: Map<Int, Int>,
        curvatures: List<CurvatureMeasurement>,
        ceilingMm: Int?,
        city: String,
        source: String,
        warnings: MutableList<String>
    ): ImportedProject {
        if (wallsRaw.size > 3) throw ImportException("Aplikacja obsługuje układ I/L/U (maks. 3 ściany), a projekt ma ${wallsRaw.size} ścian.")
        // Szkic w cm: wszystkie ściany małe => to centymetry, nie milimetry.
        val walls = if (wallsRaw.all { it in 1..500 }) {
            warnings.add("Ściany wyglądały na centymetry — przeliczono na mm (${wallsRaw.joinToString(", ")} cm). Sprawdź wymiary!")
            wallsRaw.map { it * 10 }
        } else wallsRaw
        for ((i, w) in walls.withIndex()) {
            if (w !in 200..20000) throw ImportException("Ściana ${'A' + i} ma nieprawidłowy wymiar: $w mm (oczekiwane 200–20000 mm).")
        }
        val height = if (heightRaw in 1..400) {
            warnings.add("Wysokość wyglądała na centymetry — przeliczono na ${heightRaw * 10} mm.")
            heightRaw * 10
        } else heightRaw
        if (height !in 1500..3500) throw ImportException("Nieprawidłowa wysokość: $height mm (oczekiwane 1500–3500 mm).")
        val depth = if (depthRaw in 1..150) {
            warnings.add("Głębokość wyglądała na centymetry — przeliczono na ${depthRaw * 10} mm.")
            depthRaw * 10
        } else depthRaw
        if (depth !in 300..1000) throw ImportException("Nieprawidłowa głębokość: $depth mm (oczekiwane 300–1000 mm).")

        val neededAngles = walls.size - 1
        val angles = (0 until neededAngles).map { i ->
            val a = anglesRaw.getOrNull(i)
            when {
                a == null -> { if (neededAngles > 0) warnings.add("Brak kąta narożnika ${i + 1} — przyjęto 90°."); 90.0 }
                a !in 30.0..170.0 -> { warnings.add("Kąt $a° poza zakresem — przyjęto 90°."); 90.0 }
                else -> (a * 10).roundToInt() / 10.0
            }
        }
        val manual = manualWallsMm.mapValues { (idx, mm) ->
            // Korekta ze szkicu w cm (np. A:305) przy ścianie w mm.
            if (mm in 20..500 && walls.getOrNull(idx)?.let { it > 500 } == true) {
                warnings.add("Korekta ściany ${'A' + idx} wyglądała na centymetry — przeliczono na ${mm * 10} mm.")
                mm * 10
            } else mm
        }.filter { (idx, mm) -> idx in walls.indices && mm in 200..20000 }
        if (walls.any { it <= 500 } && walls.any { it > 500 }) {
            warnings.add("Ściany mają mieszane jednostki albo jedna jest bardzo krótka — sprawdź wymiary przed zapisem!")
        }
        if (MeasurementMath.effectiveWallsMm(walls, depth).any { it <= 0 }) {
            warnings.add("Ściana po narożniku wychodzi zerowa/ujemna przy głębokości $depth mm — sprawdź układ i głębokość!")
        }
        val ceiling = when {
            ceilingMm == null -> null
            ceilingMm in 180..400 -> {
                warnings.add("Sufit wyglądał na centymetry — przeliczono na ${ceilingMm * 10} mm.")
                ceilingMm * 10
            }
            else -> ceilingMm
        }
        // Krzywizna: procent liczony z długości ściany, punkt musi leżeć na ścianie,
        // duplikaty (ta sama ściana i pozycja) zostają raz.
        val curvaturesFixed = curvatures
            .filter { it.wallIndex in walls.indices && abs(it.deviationMm) <= 1000 && it.alongMm in 0..walls[it.wallIndex] }
            .distinctBy { it.wallIndex to it.alongMm }
            .sortedWith(compareBy({ it.wallIndex }, { it.alongMm }))
            .map { it.copy(percent = if (walls[it.wallIndex] > 0) (it.alongMm * 100.0 / walls[it.wallIndex]).roundToInt() else 0) }
        return ImportedProject(
            name = name.trim().take(60),
            isWardrobe = isWardrobe,
            wallsMm = walls,
            anglesDeg = angles,
            heightMm = height,
            depthMm = depth,
            decorCode = decorCode.trim(),
            decorLabel = decorLabel.trim(),
            ledToken = ledToken.trim(),
            manualWallsMm = manual,
            curvatures = curvaturesFixed,
            ceilingMm = ceiling?.takeIf { it in 1800..3500 },
            city = city.trim(),
            source = source.trim().ifEmpty { "import" },
            warnings = warnings
        )
    }

    private fun extractWalls(fields: Map<String, Any?>, warnings: MutableList<String>): List<Int> {
        // Pola wprost w cm.
        for (key in listOf("scianycm", "wallscm", "ścianycm")) {
            val v = fields.entries.firstOrNull { it.key.lowercase() == key }?.value ?: continue
            val list = numberList(v)
            if (list.isNotEmpty()) {
                warnings.add("Ściany podane w cm — przeliczono na mm.")
                return list.map { (it * 10).roundToInt() }
            }
        }
        for (key in listOf("scianymm", "wallsmm", "ścianymm", "sciany", "walls", "ściany")) {
            val v = fields.entries.firstOrNull { it.key.lowercase() == key }?.value ?: continue
            when (v) {
                is List<*> -> {
                    val list = v.mapNotNull { item ->
                        when (item) {
                            is Number -> item.toDouble().roundToInt()
                            is String -> parseMm(item)
                            is Map<*, *> -> {
                                @Suppress("UNCHECKED_CAST")
                                val m = item as Map<String, Any?>
                                dimMm(m, listOf("mm", "dlugoscmm", "lengthmm"), listOf("cm", "dlugosccm"),
                                    listOf("dlugosc", "length", "wartosc"), cmThreshold = 500)
                            }
                            else -> null
                        }
                    }
                    if (list.isNotEmpty()) return list
                }
                is Map<*, *> -> {
                    val out = mutableListOf<Int>()
                    for (letter in listOf("a", "b", "c")) {
                        val entry = v.entries.firstOrNull { it.key.toString().lowercase() == letter }?.value ?: continue
                        val mm = (entry as? Number)?.toDouble()?.roundToInt()
                            ?: (entry as? String)?.let { parseMm(it) }
                        if (mm != null) out.add(mm)
                    }
                    if (out.isNotEmpty()) return out
                }
                is String -> {
                    val list = parseMmList(v)
                    if (list.isNotEmpty()) return list
                }
            }
        }
        val out = mutableListOf<Int>()
        for (letter in listOf("a", "b", "c")) {
            val v = first(fields, "w$letter", "w${letter}mm", "sciana$letter", "wall$letter") ?: continue
            val mm = (v as? Number)?.toDouble()?.roundToInt() ?: (v as? String)?.let { parseMm(it) }
            if (mm != null) out.add(mm)
        }
        return out
    }

    /** Wymiar z JSON: najpierw pola *Mm, potem *Cm, potem gołe (z progiem cm). */
    private fun dimMm(
        fields: Map<String, Any?>,
        mmKeys: List<String>,
        cmKeys: List<String>,
        bareKeys: List<String>,
        cmThreshold: Int
    ): Int? {
        for (k in mmKeys) first(fields, k)?.let { v ->
            ((v as? Number)?.toDouble()?.roundToInt() ?: (v as? String)?.let { parseMm(it) })?.let { return it }
        }
        for (k in cmKeys) first(fields, k)?.let { v ->
            val cm = (v as? Number)?.toDouble() ?: (v as? String)?.replace(',', '.')?.toDoubleOrNull()
            if (cm != null) return (cm * 10).roundToInt()
        }
        for (k in bareKeys) first(fields, k)?.let { v ->
            when (v) {
                is Number -> {
                    val n = v.toDouble()
                    return if (n <= cmThreshold) (n * 10).roundToInt() else n.roundToInt()
                }
                is String -> parseMm(v)?.let { return it }
            }
        }
        return null
    }

    /** "3050", "3050mm", "305 cm", "3,05 m" -> mm. Bez jednostki: goła liczba. */
    fun parseMm(raw: String): Int? {
        val s = raw.trim().lowercase().replace(" ", "")
        val match = Regex("""^(-?\d+(?:[.,]\d+)?)(mm|cm|m)?$""").matchEntire(s) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val factor = when (match.groupValues[2]) {
            "cm" -> 10.0
            "m" -> 1000.0
            else -> 1.0
        }
        return (value * factor).roundToInt()
    }

    private fun parseMmList(raw: String): List<Int> {
        // "305,5cm;210cm" — średnik dzieli, przecinek jest dziesiętny.
        // Bez średnika przecinek dzieli listę ("3000,2000").
        val parts = if (';' in raw) raw.split(';') else raw.split(',', 'x', 'X', '/')
        return parts.mapNotNull { parseMm(it) }
    }

    private fun parseDoubleList(raw: String): List<Double> {
        val trimmed = raw.trim()
        // Pojedynczy kąt po polsku: "90,5" to jedna liczba, nie lista [90, 5].
        if (';' !in trimmed && Regex("""^-?\d+,\d+$""").matches(trimmed)) {
            return listOf(trimmed.replace(',', '.').toDouble())
        }
        val parts = if (';' in trimmed) trimmed.split(';') else trimmed.split(',')
        return parts.mapNotNull { it.trim().replace(',', '.').toDoubleOrNull() }
    }

    private fun parseManual(raw: String?): Map<Int, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<Int, Int>()
        for (part in raw.split(',', ';')) {
            val bits = part.split(':', '=')
            if (bits.size != 2) continue
            val idx = wallIndex(bits[0].trim()) ?: continue
            val mm = parseMm(bits[1]) ?: continue
            out[idx] = mm
        }
        return out
    }

    private fun parseCurvatures(raw: String?): List<CurvatureMeasurement> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = mutableListOf<CurvatureMeasurement>()
        for (part in raw.split(',', ';')) {
            // A:12@1500
            val m = Regex("""^([A-Ca-c]):(-?\d+)@(\d+)$""").matchEntire(part.trim()) ?: continue
            val idx = wallIndex(m.groupValues[1]) ?: continue
            out.add(CurvatureMeasurement(idx, m.groupValues[2].toInt(), m.groupValues[3].toInt(), 0))
        }
        return out
    }

    private fun wallIndex(raw: String): Int? = when (raw.trim().uppercase()) {
        "A", "0" -> 0
        "B", "1" -> 1
        "C", "2" -> 2
        else -> raw.trim().toIntOrNull()?.takeIf { it in 0..2 }
    }

    private fun first(fields: Map<String, Any?>, vararg keys: String): Any? {
        for (k in keys) {
            val entry = fields.entries.firstOrNull { it.key.lowercase() == k.lowercase() }
            if (entry != null && entry.value != null) return entry.value
        }
        return null
    }

    private fun str(fields: Map<String, Any?>, vararg keys: String): String? =
        (first(fields, *keys) as? String)?.trim()?.ifEmpty { null }
            ?: (first(fields, *keys) as? Number)?.let { n ->
                if (n.toDouble() == Math.floor(n.toDouble())) n.toLong().toString() else n.toString()
            }

    private fun intOf(fields: Map<String, Any?>, vararg keys: String): Int? =
        (first(fields, *keys) as? Number)?.toInt()
            ?: (first(fields, *keys) as? String)?.toIntOrNull()

    private fun numberList(v: Any?): List<Double> = when (v) {
        is List<*> -> v.mapNotNull { (it as? Number)?.toDouble() ?: (it as? String)?.replace(',', '.')?.toDoubleOrNull() }
        is String -> parseDoubleList(v)
        is Number -> listOf(v.toDouble())
        else -> emptyList()
    }

    // ------------------------------------------------------------------- token

    /** Token KM1| — ten sam format, który aplikacja wysyłała od 2.1 (zgodność wstecz). */
    fun buildToken(
        source: String,
        isWardrobe: Boolean,
        wallsMm: List<Int>,
        netMm: Int,
        heightMm: Int,
        depthMm: Int,
        decorCode: String,
        ledToken: String,
        anglesDeg: List<Double>,
        manualWallsMm: Map<Int, Int>,
        curvatures: List<CurvatureMeasurement>,
        ceilingMm: Int?
    ): String {
        val wPart = wallsMm.mapIndexed { i, w -> "w${'A' + i}=$w" }.joinToString("|")
        val finiteAngles = anglesDeg.filter { it.isFinite() }
        val angPart = if (finiteAngles.isNotEmpty()) {
            val angVals = finiteAngles.joinToString(",") { String.format(Locale.US, "%.1f", it) }
            val gapVals = finiteAngles.joinToString(",") { abs(MeasurementMath.countertopDeviationMm(it, depthMm)).toString() }
            val devVals = finiteAngles.joinToString(",") { MeasurementMath.countertopDeviationMm(it, depthMm).toString() }
            "|ang=$angVals|gap=$gapVals|odch=$devVals"
        } else ""
        val manualPart = if (manualWallsMm.isNotEmpty()) {
            "|korekt=" + manualWallsMm.entries.sortedBy { it.key }
                .joinToString(",") { "${'A' + it.key}:${it.value}" }
        } else ""
        val curvPart = if (curvatures.isNotEmpty()) {
            "|krzyw=" + curvatures.joinToString(",") { "${'A' + it.wallIndex}:${it.deviationMm}@${it.alongMm}" }
        } else ""
        val ceilingPart = ceilingMm?.let { "|sufit=$it|hsrc=ar" } ?: "|hsrc=lista"
        val kindToken = if (isWardrobe) "szafa" else "kuchnia"
        return "KM1|src=$source|typ=$kindToken|uklad=${layoutCode(wallsMm.size)}|$wPart|net=$netMm" +
            "|h=$heightMm|d=$depthMm|decor=$decorCode|led=$ledToken$angPart$manualPart$curvPart$ceilingPart"
    }

    /** Odtwarza łamaną punktów [x,y,z] w mm ze ścian i kątów (do edycji importu). */
    fun pointsFromWallsAngles(wallsMm: List<Int>, anglesDeg: List<Double>): List<List<Int>> {
        if (wallsMm.isEmpty()) return emptyList()
        val pts = mutableListOf(listOf(0, 0, 0))
        var directionRad = 0.0
        wallsMm.forEachIndexed { i, wallMm ->
            val prev = pts.last()
            pts.add(
                listOf(
                    prev[0] + (cos(directionRad) * wallMm).roundToInt(),
                    0,
                    prev[2] + (sin(directionRad) * wallMm).roundToInt()
                )
            )
            val angle = anglesDeg.getOrNull(i)?.takeIf { it.isFinite() } ?: 90.0
            directionRad += Math.toRadians(180.0 - angle)
        }
        return pts
    }

    // ------------------------------------------------------------ kopia zapasowa

    const val BACKUP_FORMAT = "kaszmir-ar-backup"
    const val BACKUP_VERSION = 1

    data class BackupData(
        val items: List<SavedMeasurement>,
        /** id folderu -> zdjęcie JPEG w base64 (jeśli było w kopii). */
        val photoBase64ById: Map<String, String>,
        val exportedAt: String
    )

    data class MergeResult(
        val merged: List<SavedMeasurement>,
        val added: List<SavedMeasurement>,
        val skippedDuplicates: Int,
        /** stare id -> nowe id, gdy id kolidowało z innym folderem (zdjęcia trzeba przepisać). */
        val remappedIds: Map<String, String>
    )

    fun exportBackupJson(
        items: List<SavedMeasurement>,
        exportedAt: String,
        photoBase64ById: Map<String, String> = emptyMap()
    ): String {
        val root = linkedMapOf<String, Any?>(
            "format" to BACKUP_FORMAT,
            "version" to BACKUP_VERSION,
            "app" to "Kaszmir AR",
            "exportedAt" to exportedAt,
            "items" to items.map { item ->
                val map = itemToMap(item)
                photoBase64ById[item.id]?.let { map["photoBase64"] = it }
                map
            }
        )
        return JsonMini.stringify(root, indent = 2)
    }

    fun parseBackup(text: String): BackupData {
        val root = try {
            JsonMini.parse(text.trim().trim('\uFEFF'))
        } catch (e: JsonMini.JsonException) {
            throw ImportException("Błędny plik kopii (JSON): ${e.message}")
        }
        val obj = root as? Map<*, *>
            ?: throw ImportException("To nie jest kopia zapasowa Kaszmir AR (oczekiwany obiekt JSON).")
        @Suppress("UNCHECKED_CAST")
        val fields = obj as Map<String, Any?>
        if (fields["format"] != BACKUP_FORMAT) {
            throw ImportException("To nie jest kopia zapasowa Kaszmir AR (brak format=\"$BACKUP_FORMAT\"). Projekt KM1/JSON wczytasz przyciskiem importu projektu.")
        }
        val version = (fields["version"] as? Number)?.toInt() ?: 0
        if (version > BACKUP_VERSION) {
            throw ImportException("Kopia pochodzi z nowszej wersji aplikacji (format v$version) — zaktualizuj Kaszmir AR.")
        }
        val rawItems = fields["items"] as? List<*>
            ?: throw ImportException("Kopia zapasowa nie zawiera listy folderów (items).")
        val items = mutableListOf<SavedMeasurement>()
        val photos = mutableMapOf<String, String>()
        for (raw in rawItems) {
            val map = raw as? Map<*, *> ?: continue
            @Suppress("UNCHECKED_CAST")
            val itemMap = map as Map<String, Any?>
            val item = itemFromMap(itemMap) ?: continue
            // Ścieżka zdjęcia z innego telefonu nic nie znaczy — zdjęcie wraca tylko z base64.
            items.add(item.copy(photoPath = ""))
            (itemMap["photoBase64"] as? String)?.takeIf { it.isNotBlank() }?.let { photos[item.id] = it }
        }
        return BackupData(items, photos, (fields["exportedAt"] as? String) ?: "")
    }

    /**
     * Łączy kopię z istniejącymi folderami bez kasowania czegokolwiek:
     * ten sam id + ta sama treść = duplikat (pomijany), ten sam id + inna treść = nowy id.
     */
    fun mergeBackup(
        existing: List<SavedMeasurement>,
        imported: List<SavedMeasurement>,
        newId: () -> String
    ): MergeResult {
        val merged = existing.toMutableList()
        val byId = existing.associateBy { it.id }.toMutableMap()
        val added = mutableListOf<SavedMeasurement>()
        val remapped = mutableMapOf<String, String>()
        var skipped = 0
        for (item in imported) {
            val clash = byId[item.id]
            when {
                clash == null -> {
                    merged.add(item); byId[item.id] = item; added.add(item)
                }
                clash.token == item.token && clash.name == item.name && clash.date == item.date -> skipped++
                else -> {
                    val fresh = item.copy(id = newId())
                    merged.add(fresh); byId[fresh.id] = fresh; added.add(fresh)
                    remapped[item.id] = fresh.id
                }
            }
        }
        return MergeResult(merged, added, skipped, remapped)
    }

    // ------------------------------------------------------- zapis folderu (JSON)

    /** Ten sam kształt co dotychczasowy zapis w SharedPreferences — stare foldery działają. */
    fun itemToMap(it: SavedMeasurement): LinkedHashMap<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to it.id,
            "date" to it.date,
            "name" to it.name,
            "kind" to it.kind,
            "layout" to it.layout,
            "wallsMm" to it.wallsMm,
            "netMm" to it.netMm,
            // NaN nie istnieje w JSON — zapisujemy null, przy odczycie wraca NaN.
            "anglesDeg" to it.anglesDeg.map { a -> if (a.isFinite()) a else null },
            "heightMm" to it.heightMm,
            "depthMm" to it.depthMm,
            "decorLabel" to it.decorLabel,
            "decorCode" to it.decorCode,
            "ledLabel" to it.ledLabel,
            "drcSummary" to it.drcSummary,
            "priceRange" to it.priceRange,
            "token" to it.token,
            "rawPointsMm" to it.rawPointsMm,
            "manualWallsMm" to it.manualWallsMm.entries.associate { (k, v) -> k.toString() to v },
            "curvatures" to it.curvatures.map { c ->
                linkedMapOf<String, Any?>(
                    "wallIndex" to c.wallIndex,
                    "deviationMm" to c.deviationMm,
                    "alongMm" to c.alongMm,
                    "percent" to c.percent
                )
            },
            "controlSummary" to it.controlSummary,
            "photoPath" to it.photoPath,
            "isWardrobe" to it.isWardrobe,
            "heightIdx" to it.heightIdx,
            "depthIdx" to it.depthIdx,
            "decorIdx" to it.decorIdx,
            "ledIdx" to it.ledIdx,
            "interiorSign" to it.interiorSign
        )
        if (it.ceilingMm != null) map["ceilingMm"] = it.ceilingMm
        if (it.customHeightMm != null) map["customHeightMm"] = it.customHeightMm
        if (it.customDepthMm != null) map["customDepthMm"] = it.customDepthMm
        return map
    }

    fun itemsToJson(items: List<SavedMeasurement>): String =
        JsonMini.stringify(items.map { itemToMap(it) })

    /** Null = wpis uszkodzony/nieprawidłowy, pomijamy go (jak dotychczas). */
    fun itemFromMap(o: Map<String, Any?>): SavedMeasurement? {
        val walls = (o["wallsMm"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
        if (walls.isEmpty() || walls.size > 3 || walls.any { it !in 1..20000 }) return null
        val angles = ((o["anglesDeg"] as? List<*>)?.map {
            (it as? Number)?.toDouble()?.takeIf { d -> d.isFinite() && d in 0.0..180.0 } ?: Double.NaN
        } ?: emptyList()).take(maxOf(0, walls.size - 1))
        val rawPoints = (o["rawPointsMm"] as? List<*>)?.mapNotNull { p ->
            val arr = p as? List<*> ?: return@mapNotNull null
            if (arr.size < 3) null
            else listOf(
                (arr[0] as? Number)?.toInt() ?: 0,
                (arr[1] as? Number)?.toInt() ?: 0,
                (arr[2] as? Number)?.toInt() ?: 0
            )
        }?.take(4) ?: emptyList()
        val manual = (o["manualWallsMm"] as? Map<*, *>)?.entries?.mapNotNull { (k, v) ->
            val idx = k.toString().toIntOrNull() ?: return@mapNotNull null
            val mm = (v as? Number)?.toInt() ?: return@mapNotNull null
            idx to mm
        }?.toMap() ?: emptyMap()
        val curvatures = (o["curvatures"] as? List<*>)?.mapNotNull { c ->
            val m = c as? Map<*, *> ?: return@mapNotNull null
            @Suppress("UNCHECKED_CAST")
            val mm = m as Map<String, Any?>
            CurvatureMeasurement(
                wallIndex = intOf(mm, "wallIndex") ?: 0,
                deviationMm = intOf(mm, "deviationMm") ?: 0,
                alongMm = intOf(mm, "alongMm") ?: 0,
                percent = intOf(mm, "percent") ?: 0
            )
        }?.filter { it.wallIndex in 0..2 && abs(it.deviationMm) <= 1000 } ?: emptyList()
        fun s(key: String): String = (o[key] as? String) ?: ""
        fun i(key: String, default: Int): Int = (o[key] as? Number)?.toInt() ?: default
        return SavedMeasurement(
            id = s("id"),
            date = s("date"),
            name = s("name"),
            kind = s("kind"),
            layout = s("layout"),
            wallsMm = walls,
            netMm = i("netMm", 0),
            anglesDeg = angles,
            heightMm = i("heightMm", 2600),
            depthMm = i("depthMm", 600),
            decorLabel = s("decorLabel"),
            decorCode = s("decorCode"),
            ledLabel = s("ledLabel"),
            drcSummary = s("drcSummary"),
            priceRange = s("priceRange"),
            token = s("token"),
            rawPointsMm = rawPoints,
            manualWallsMm = manual,
            curvatures = curvatures,
            controlSummary = s("controlSummary"),
            ceilingMm = (o["ceilingMm"] as? Number)?.toInt()?.takeIf { it in 1800..3500 },
            photoPath = s("photoPath"),
            isWardrobe = (o["isWardrobe"] as? Boolean) ?: (s("kind") == "Szafa"),
            heightIdx = i("heightIdx", -1),
            depthIdx = i("depthIdx", -1),
            decorIdx = i("decorIdx", -1),
            ledIdx = i("ledIdx", -1),
            interiorSign = i("interiorSign", 0).coerceIn(-1, 1),
            customHeightMm = (o["customHeightMm"] as? Number)?.toInt()?.takeIf { it in 1500..3500 },
            customDepthMm = (o["customDepthMm"] as? Number)?.toInt()?.takeIf { it in 300..1000 }
        )
    }
}
