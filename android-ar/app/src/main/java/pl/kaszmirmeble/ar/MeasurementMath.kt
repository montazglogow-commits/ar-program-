package pl.kaszmirmeble.ar

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/** Czysta logika pomiaru — bez Androida/ARCore, dzięki temu da się ją testować na JVM. */
object MeasurementMath {
    data class Curvature(val wallIndex: Int, val deviationMm: Int, val alongMm: Int, val percent: Int)

    fun distanceMm(a: FloatArray, b: FloatArray): Int {
        val dx = b[0] - a[0]
        val dz = b[2] - a[2]
        return (sqrt(dx * dx + dz * dz) * 1000f).roundToInt()
    }

    fun wallsMm(points: List<FloatArray>, manualWallsMm: Map<Int, Int> = emptyMap()): List<Int> =
        (0 until max(0, points.size - 1)).map { i -> manualWallsMm[i] ?: distanceMm(points[i], points[i + 1]) }

    /** Długość faktycznie zabudowywana: narożnik zabiera głębokość tylko raz. */
    fun effectiveWallsMm(wallsMm: List<Int>, depthMm: Int): List<Int> =
        wallsMm.mapIndexed { i, w -> if (i == 0) w else max(0, w - depthMm) }

    fun netMm(wallsMm: List<Int>, depthMm: Int): Int = effectiveWallsMm(wallsMm, depthMm).sum()

    fun anglesDeg(points: List<FloatArray>): List<Double> {
        val out = mutableListOf<Double>()
        for (i in 1 until points.size - 1) {
            val v1x = points[i - 1][0] - points[i][0]
            val v1z = points[i - 1][2] - points[i][2]
            val v2x = points[i + 1][0] - points[i][0]
            val v2z = points[i + 1][2] - points[i][2]
            val l1 = sqrt(v1x * v1x + v1z * v1z)
            val l2 = sqrt(v2x * v2x + v2z * v2z)
            if (l1 > 0.05f && l2 > 0.05f) {
                val cosA = ((v1x * v2x + v1z * v2z) / (l1 * l2)).coerceIn(-1f, 1f)
                out += (Math.toDegrees(acos(cosA.toDouble())) * 10.0).roundToInt() / 10.0
            } else {
                // Placeholder zachowuje indeks narożnika w PDF/tokenie.
                out += Double.NaN
            }
        }
        return out
    }

    /**
     * Odchyłka frontu/blatu na końcu głębokości. Znak ma znaczenie:
     * dodatnia = szczelina rośnie, ujemna = zakładka/docinka.
     */
    fun countertopDeviationMm(angleDeg: Double, depthMm: Int): Int =
        (tan(Math.toRadians(angleDeg - 90.0)) * depthMm).roundToInt()

    fun curvature(wallIndex: Int, a: FloatArray, b: FloatArray, p: FloatArray): Curvature? {
        val dx = b[0] - a[0]
        val dz = b[2] - a[2]
        val len2 = dx * dx + dz * dz
        if (len2 < 0.09f) return null
        val t = (((p[0] - a[0]) * dx + (p[2] - a[2]) * dz) / len2).coerceIn(0f, 1f)
        val projX = a[0] + dx * t
        val projZ = a[2] + dz * t
        val devM = sqrt((p[0] - projX) * (p[0] - projX) + (p[2] - projZ) * (p[2] - projZ))
        // Znak względem kierunku ściany: dodatni = punkt po lewej stronie cięciwy.
        val cross = dx * (p[2] - a[2]) - dz * (p[0] - a[0])
        val signedMm = (devM * 1000f).roundToInt() * if (cross < 0f) -1 else 1
        val lenMm = (sqrt(len2) * 1000f).roundToInt()
        return Curvature(wallIndex, signedMm, (lenMm * t).roundToInt(), (t * 100f).roundToInt())
    }

    fun medianPoint(samples: List<FloatArray>): FloatArray? {
        if (samples.isEmpty()) return null
        fun med(values: List<Float>): Float {
            val s = values.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
        }
        return floatArrayOf(
            med(samples.map { it[0] }),
            med(samples.map { it[1] }),
            med(samples.map { it[2] })
        )
    }

    /** Rozrzut 3D — samo XZ ukryłoby próbki z dwóch płaszczyzn o różnym Y. */
    fun maxSpreadMm(samples: List<FloatArray>, center: FloatArray): Int =
        samples.maxOfOrNull { p ->
            val dx = p[0] - center[0]
            val dy = p[1] - center[1]
            val dz = p[2] - center[2]
            (sqrt(dx * dx + dy * dy + dz * dz) * 1000f).roundToInt()
        } ?: 0

    fun yRangeMm(samples: List<FloatArray>): Int {
        if (samples.isEmpty()) return 0
        return ((samples.maxOf { it[1] } - samples.minOf { it[1] }) * 1000f).roundToInt()
    }

    /**
     * Równy podział na części nie szersze niż [maxPartMm]. Suma części jest
     * dokładnie równa [totalMm] (reszta 1 mm trafia do pierwszych części),
     * więc podział nie gubi milimetrów jak dzielenie całkowite.
     */
    fun equalPartsMm(totalMm: Int, maxPartMm: Int): List<Int> {
        if (totalMm <= 0 || maxPartMm <= 0) return emptyList()
        val count = max(1, ceil(totalMm.toDouble() / maxPartMm).toInt())
        val base = totalMm / count
        val rest = totalMm % count
        return List(count) { i -> base + if (i < rest) 1 else 0 }
    }

    private fun partsLabel(parts: List<Int>): String = when {
        parts.isEmpty() -> "—"
        parts.distinct().size == 1 -> "${parts.size} × ${parts.first()}mm"
        else -> "${parts.size} × ${parts.min()}–${parts.max()}mm"
    }

    fun drcSummary(wallsMm: List<Int>, depthMm: Int, isWardrobe: Boolean): String {
        if (wallsMm.isEmpty()) return "Brak ścian"
        return effectiveWallsMm(wallsMm, depthMm).mapIndexed { idx, effW ->
            val letter = 'A' + idx
            when {
                effW <= 0 -> "$letter: za krótka po narożniku — sprawdź pomiar"
                isWardrobe -> {
                    // Skrzydła ≤650 mm, szczeliny 3 mm także przy bokach.
                    var doors = max(1, ceil((effW - 3) / 653.0).toInt())
                    var leaves = equalPartsMm(effW - (doors + 1) * 3, 650)
                    while (leaves.size > doors) { // zabezpieczenie przed zaokrągleniami
                        doors = leaves.size
                        leaves = equalPartsMm(effW - (doors + 1) * 3, 650)
                    }
                    val warn = if ((leaves.minOrNull() ?: 0) < 300) " — wąskie skrzydło, rozważ mniej drzwi" else ""
                    "$letter: ${partsLabel(leaves)} skrz. (≤650, szczeliny 3mm)$warn"
                }
                else -> {
                    val mods = equalPartsMm(effW, 600)
                    "$letter: ${partsLabel(mods)} mod. (≤600, GTV)"
                }
            }
        }.joinToString(" | ")
    }

    data class Completeness(val scorePercent: Int, val issues: List<String>) {
        val summary: String
            get() = if (issues.isEmpty()) "Kompletność pomiaru: $scorePercent% — wszystko sprawdzone"
            else "Kompletność pomiaru: $scorePercent% — brakuje: " + issues.joinToString(", ")
    }

    /**
     * Checklista przed zapisem/eksportem: co jeszcze warto domierzyć u klienta,
     * żeby nie wracać drugi raz. To ocena kompletności, nie dokładności AR.
     */
    fun completeness(
        wallsMm: List<Int>,
        depthMm: Int,
        anglesDeg: List<Double>,
        hasCeiling: Boolean,
        hasControl: Boolean,
        curvatureCount: Int,
        manualCount: Int,
        stale: Boolean = false
    ): Completeness {
        if (wallsMm.isEmpty()) return Completeness(0, listOf("ścian"))
        var score = 100
        val issues = mutableListOf<String>()
        if (effectiveWallsMm(wallsMm, depthMm).any { it <= 0 }) {
            score -= 30; issues += "poprawnej długości ściany po narożniku"
        }
        if (anglesDeg.any { !it.isFinite() || it < 75.0 || it > 105.0 }) {
            score -= 20; issues += "pewnego kąta narożnika"
        }
        if (stale) { score -= 20; issues += "aktualnego śledzenia (eksport z ostatniego dobrego pomiaru)" }
        if (!hasCeiling) { score -= 15; issues += "pomiaru sufitu" }
        if (!hasControl && manualCount == 0) { score -= 15; issues += "pomiaru kontrolnego albo korekty z miarki" }
        if (curvatureCount == 0) { score -= 10; issues += "krzywizny ściany" }
        return Completeness(score.coerceIn(0, 100), issues)
    }

    /** Orientacyjny przedział ceny — ta sama formuła w pomiarze AR i przy imporcie projektu. */
    fun priceRange(netMm: Int, isWardrobe: Boolean, heightMm: Int): String {
        if (netMm <= 0) return "-- zł"
        val mb = netMm / 1000.0
        val baseRate = if (isWardrobe) 2400.0 else 4400.0
        val hMult = if (heightMm >= 2800) 1.07 else 1.0
        val est = mb * baseRate * hMult
        val minP = (Math.round((est * 0.95) / 50.0) * 50).toInt()
        val maxP = (Math.round((est * 1.10) / 50.0) * 50).toInt()
        return String.format(java.util.Locale("pl", "PL"), "%,d – %,d zł", minP, maxP)
    }

    fun controlVerdict(referenceMm: Int, controlMm: Int): String {
        val diff = abs(controlMm - referenceMm)
        val pct = if (referenceMm > 0) diff * 100.0 / referenceMm else 0.0
        return when {
            diff <= 10 -> "zgodny (różnica $diff mm)"
            diff <= 25 && pct <= 1.0 -> "dopuszczalny (różnica $diff mm) — możesz użyć średniej"
            else -> "DUŻY ROZJAZD $diff mm — zmierz jeszcze raz albo wpisz wymiar z miarki"
        }
    }
}
