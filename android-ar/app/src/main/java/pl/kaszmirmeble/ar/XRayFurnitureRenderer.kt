package pl.kaszmirmeble.ar

import android.opengl.GLES20
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class XRayFurnitureRenderer {
    private var program = 0
    private var posAttrib = 0
    private var mvpUniform = 0
    private var colorUniform = 0
    private val vpMatrix = FloatArray(16)
    @Volatile private var frozenInteriorSign: Float? = null
    private var reusableBuffer: FloatBuffer = ByteBuffer.allocateDirect(4096 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    @Volatile var viewMode: Int = 1 // 0 = Pomiar, 1 = X-Ray, 2 = 3D
    @Volatile var isWardrobe: Boolean = false
    @Volatile var heightM: Float = 2.60f
    @Volatile var depthM: Float = 0.60f
    @Volatile var ledMode: Int = 1 // 0 = brak, 1 = 3000K, 2 = 4000K
    @Volatile var decorIndex: Int = 0

    private val decorRgb = arrayOf(
        floatArrayOf(0.835f, 0.796f, 0.741f), // 5981 BS Kaszmir
        floatArrayOf(0.725f, 0.545f, 0.337f), // K003 PW Dab Craft Zloty
        floatArrayOf(0.945f, 0.937f, 0.914f), // 8685 BS Bialy Mat
        floatArrayOf(0.561f, 0.608f, 0.549f), // U638 ST9 Szalwia
        floatArrayOf(0.220f, 0.227f, 0.239f)  // 0164 PE Antracyt
    )

    fun createOnGlThread() {
        // Nowy kontekst EGL: nie usuwać starych ID (mogą należeć do nowych obiektów).
        program = 0
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VS)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FS)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return
        }
        val created = GLES20.glCreateProgram()
        if (created == 0) {
            GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs); return
        }
        GLES20.glAttachShader(created, vs)
        GLES20.glAttachShader(created, fs)
        GLES20.glLinkProgram(created)
        val status = IntArray(1)
        GLES20.glGetProgramiv(created, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            Log.e("KaszmirAR", "XRay program link error: ${GLES20.glGetProgramInfoLog(created)}")
            GLES20.glDeleteProgram(created)
            return
        }
        program = created
        posAttrib = GLES20.glGetAttribLocation(program, "a_Pos")
        mvpUniform = GLES20.glGetUniformLocation(program, "u_Mvp")
        colorUniform = GLES20.glGetUniformLocation(program, "u_Color")
        if (posAttrib < 0 || mvpUniform < 0 || colorUniform < 0) {
            Log.e("KaszmirAR", "XRay: brak atrybutu/uniformu")
            GLES20.glDeleteProgram(program); program = 0
        }
    }

    fun resetInteriorSign() {
        frozenInteriorSign = null
    }

    fun interiorSign(): Int {
        val s = frozenInteriorSign
        return if (s == null) 0 else if (s >= 0f) 1 else -1
    }

    fun setInteriorSign(sign: Int) {
        frozenInteriorSign = when {
            sign == 0 -> null
            sign > 0 -> 1f
            else -> -1f
        }
    }

    fun drawScene(
        points: List<FloatArray>,
        camPos: FloatArray,
        viewMatrix: FloatArray,
        projMatrix: FloatArray,
        extraPoints: List<FloatArray> = emptyList()
    ) {
        if (points.size < 2) frozenInteriorSign = null
        if (points.isEmpty() || program == 0) return
        if (points.any { it.size < 3 || !it[0].isFinite() || !it[1].isFinite() || !it[2].isFinite() }) return
        if (camPos.size < 3 || !camPos[0].isFinite() || !camPos[2].isFinite()) return
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        GLES20.glUseProgram(program)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        for (idx in points.indices) {
            drawMarker(points[idx], idx == 0)
        }
        // Punkty krzywizny / pomiaru kontrolnego — mniejsze znaczniki.
        for (extra in extraPoints) {
            if (extra.size >= 3) drawMarker(extra, false, extra = true)
        }

        if (points.size < 2) {
            GLES20.glDisable(GLES20.GL_BLEND)
            return
        }

        val floorLine = ArrayList<Float>()
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            floorLine.add(a[0]); floorLine.add(a[1] + 0.015f); floorLine.add(a[2])
            floorLine.add(b[0]); floorLine.add(b[1] + 0.015f); floorLine.add(b[2])
        }
        drawPrimitives(GLES20.GL_LINES, floorLine.toFloatArray(), floatArrayOf(0.88f, 0.75f, 0.48f, 0.95f), 4f)

        if (viewMode == 0) {
            GLES20.glDisable(GLES20.GL_BLEND)
            return
        }

        // Strona zabudowy zamrożona po postawieniu punktów: przejście kamerą
        // na drugą stronę linii nie odwraca bryły przez ścianę.
        // Przy 2 punktach znak liczony na żywo z kamery (nie zamrażamy błędnej
        // strony z ciasnego narożnika); zamrożenie dopiero od 3. punktu.
        val turnSign = frozenInteriorSign ?: computeInteriorSign(points, camPos).also {
            if (points.size >= 3) frozenInteriorSign = it
        }
        val safeDepth = depthM.coerceIn(0.25f, 1.0f)

        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            // Offset narożnika zależny od kąta: depth / tan(theta/2).
            var startOffset = 0f
            if (i > 0) {
                val prev = points[i - 1]
                val ax = p1[0] - prev[0]; val az = p1[2] - prev[2]
                val bx = p2[0] - p1[0]; val bz = p2[2] - p1[2]
                val la = sqrt(ax * ax + az * az); val lb = sqrt(bx * bx + bz * bz)
                if (la > 0.05f && lb > 0.05f) {
                    val cosT = ((ax * bx + az * bz) / (la * lb)).coerceIn(-1f, 1f)
                    val theta = kotlin.math.acos(cosT) // 0 = prosto
                    val interior = (Math.PI - theta).toFloat() // kąt wewnętrzny
                    val tanHalf = kotlin.math.tan((interior / 2f).coerceIn(0.15f, 1.45f))
                    startOffset = if (tanHalf > 0.05f) (safeDepth / tanHalf).coerceIn(0f, 2.5f) else safeDepth
                } else startOffset = safeDepth
            }
            val baseY = min(p1[1], p2[1])
            drawWallFurniture(p1, p2, baseY, turnSign, startOffset)
        }

        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun computeInteriorSign(points: List<FloatArray>, camPos: FloatArray): Float {
        if (points.size >= 3) {
            val p0 = points[0]
            val p1 = points[1]
            val p2 = points[2]
            val ux0 = p1[0] - p0[0]
            val uz0 = p1[2] - p0[2]
            val ux1 = p2[0] - p1[0]
            val uz1 = p2[2] - p1[2]
            val len0 = sqrt(ux0 * ux0 + uz0 * uz0)
            val len1 = sqrt(ux1 * ux1 + uz1 * uz1)
            if (len0 > 0.05f && len1 > 0.05f) {
                val dotTurn = (-uz0 / len0) * (ux1 / len1) + (ux0 / len0) * (uz1 / len1)
                if (abs(dotTurn) > 0.08f) {
                    return if (dotTurn >= 0f) 1f else -1f
                }
            }
        }
        val p0 = points[0]
        val p1 = points[1]
        val dx = p1[0] - p0[0]
        val dz = p1[2] - p0[2]
        val len = sqrt(dx * dx + dz * dz)
        if (len < 0.05f) return 1f
        val nx = -dz / len
        val nz = dx / len
        val mx = (p0[0] + p1[0]) * 0.5f
        val mz = (p0[2] + p1[2]) * 0.5f
        val dotToCam = nx * (camPos[0] - mx) + nz * (camPos[2] - mz)
        return if (dotToCam >= 0f) 1f else -1f
    }

    private fun drawMarker(p: FloatArray, isFirst: Boolean, extra: Boolean = false) {
        val r = if (extra) 0.05f else 0.09f
        val y = p[1] + 0.01f
        val verts = if (isFirst) {
            floatArrayOf(
                p[0] - r, y, p[2], p[0] + r, y, p[2],
                p[0], y, p[2] - r, p[0], y, p[2] + r,
                p[0], y, p[2], p[0], y + 0.35f, p[2]
            )
        } else {
            floatArrayOf(
                p[0] - r, y, p[2], p[0] + r, y, p[2],
                p[0], y, p[2] - r, p[0], y, p[2] + r,
                p[0], y, p[2], p[0], y + 0.16f, p[2]
            )
        }
        val color = if (extra) floatArrayOf(0.45f, 0.75f, 0.95f, 1.0f)
        else floatArrayOf(0.91f, 0.78f, 0.49f, 1.0f)
        drawPrimitives(GLES20.GL_LINES, verts, color, 4f)
    }

    private fun drawWallFurniture(
        p1: FloatArray,
        p2: FloatArray,
        baseY: Float,
        interiorSign: Float,
        startOffsetM: Float
    ) {
        val dx = p2[0] - p1[0]
        val dz = p2[2] - p1[2]
        val totalLen = sqrt(dx * dx + dz * dz)
        if (totalLen < 0.15f) return

        val ux = dx / totalLen
        val uz = dz / totalLen
        val nx = (-uz) * interiorSign
        val nz = ux * interiorSign

        val safeOffset = min(startOffsetM, max(0f, totalLen - 0.15f))
        val effLen = totalLen - safeOffset
        if (effLen < 0.12f) return

        val sx = p1[0] + ux * safeOffset
        val sz = p1[2] + uz * safeOffset
        val ex = p2[0]
        val ez = p2[2]

        val d = depthM.coerceIn(0.25f, 1.0f)
        val h = heightM.coerceIn(0.4f, 3.2f)
        val rgb = decorRgb[decorIndex.coerceIn(0, decorRgb.lastIndex)]
        val fillAlpha = if (viewMode == 1) 0.24f else 0.84f
        val fillColor = floatArrayOf(rgb[0], rgb[1], rgb[2], fillAlpha)
        val edgeColor = if (viewMode == 1) floatArrayOf(0.88f, 0.75f, 0.48f, 0.95f)
        else floatArrayOf(0.10f, 0.10f, 0.10f, 0.95f)

        val x0 = sx; val z0 = sz
        val x1 = ex; val z1 = ez
        val fx0 = x0 + nx * d; val fz0 = z0 + nz * d
        val fx1 = x1 + nx * d; val fz1 = z1 + nz * d
        val y0 = baseY
        val y1 = baseY + h

        val boxTris = floatArrayOf(
            fx0, y0, fz0, fx1, y0, fz1, fx1, y1, fz1,
            fx0, y0, fz0, fx1, y1, fz1, fx0, y1, fz0,
            x0, y0, z0, x1, y1, z1, x1, y0, z1,
            x0, y0, z0, x0, y1, z0, x1, y1, z1,
            x0, y0, z0, fx0, y0, fz0, fx0, y1, fz0,
            x0, y0, z0, fx0, y1, fz0, x0, y1, z0,
            x1, y0, z1, fx1, y1, fz1, fx1, y0, fz1,
            x1, y0, z1, x1, y1, z1, fx1, y1, fz1,
            x0, y1, z0, fx0, y1, fz0, fx1, y1, fz1,
            x0, y1, z0, fx1, y1, fz1, x1, y1, z1
        )
        GLES20.glDepthMask(viewMode == 2)
        drawPrimitives(GLES20.GL_TRIANGLES, boxTris, fillColor, 1f)
        GLES20.glDepthMask(true)

        val edges = ArrayList<Float>()
        fun addLine(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float) {
            edges.add(ax); edges.add(ay); edges.add(az)
            edges.add(bx); edges.add(by); edges.add(bz)
        }
        addLine(x0, y0, z0, x1, y0, z1); addLine(x0, y1, z0, x1, y1, z1)
        addLine(x0, y0, z0, x0, y1, z0); addLine(x1, y0, z1, x1, y1, z1)
        addLine(fx0, y0, fz0, fx1, y0, fz1); addLine(fx0, y1, fz0, fx1, y1, fz1)
        addLine(fx0, y0, fz0, fx0, y1, fz0); addLine(fx1, y0, fz1, fx1, y1, fz1)
        addLine(x0, y0, z0, fx0, y0, fz0); addLine(x1, y0, z1, fx1, y0, fz1)
        addLine(x0, y1, z0, fx0, y1, fz0); addLine(x1, y1, z1, fx1, y1, fz1)

        val widthMm = effLen * 1000.0
        val divisions = (if (isWardrobe) {
            max(1, ceil(widthMm / 650.0).toInt())
        } else {
            max(1, ceil(widthMm / 600.0).toInt())
        }).coerceAtMost(24)
        val outEps = 0.004f
        for (k in 1 until divisions) {
            val t = k.toFloat() / divisions.toFloat()
            val lx = fx0 + (fx1 - fx0) * t + nx * outEps
            val lz = fz0 + (fz1 - fz0) * t + nz * outEps
            addLine(lx, y0, lz, lx, y1, lz)
        }

        if (!isWardrobe && h > 0.95f) {
            val yBlat = y0 + 0.86f
            val yUpper = min(y0 + 1.44f, y1 - 0.05f)
            addLine(fx0 + nx * outEps, yBlat, fz0 + nz * outEps, fx1 + nx * outEps, yBlat, fz1 + nz * outEps)
            addLine(fx0 + nx * outEps, yUpper, fz0 + nz * outEps, fx1 + nx * outEps, yUpper, fz1 + nz * outEps)
        }
        // Krawędzie współplanar­ne z wypełnieniem 3D: LEQUAL, żeby obrys nie znikał.
        if (viewMode == 2) GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        drawPrimitives(GLES20.GL_LINES, edges.toFloatArray(), edgeColor, 3f)
        if (viewMode == 2) GLES20.glDepthFunc(GLES20.GL_LESS)

        if (ledMode != 0) {
            val ledY = if (isWardrobe) (y1 - 0.04f) else min(y0 + 1.44f, y1 - 0.04f)
            val ledHalfH = 0.016f
            val lx0 = fx0 + nx * 0.008f
            val lz0 = fz0 + nz * 0.008f
            val lx1 = fx1 + nx * 0.008f
            val lz1 = fz1 + nz * 0.008f
            val ledQuad = floatArrayOf(
                lx0, ledY - ledHalfH, lz0,
                lx1, ledY - ledHalfH, lz1,
                lx1, ledY + ledHalfH, lz1,
                lx0, ledY - ledHalfH, lz0,
                lx1, ledY + ledHalfH, lz1,
                lx0, ledY + ledHalfH, lz0
            )
            val ledColor = if (ledMode == 1) floatArrayOf(1.0f, 0.85f, 0.56f, 0.96f)
            else floatArrayOf(0.90f, 0.95f, 1.0f, 0.96f)
            drawPrimitives(GLES20.GL_TRIANGLES, ledQuad, ledColor, 1f)
        }
    }

    private fun drawPrimitives(mode: Int, coords: FloatArray, color: FloatArray, lineWidth: Float) {
        if (coords.isEmpty()) return
        if (reusableBuffer.capacity() < coords.size) {
            reusableBuffer = ByteBuffer.allocateDirect(coords.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
        }
        reusableBuffer.clear()
        reusableBuffer.put(coords)
        reusableBuffer.position(0)
        if (mode == GLES20.GL_LINES) {
            GLES20.glLineWidth(lineWidth)
        }
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, vpMatrix, 0)
        GLES20.glUniform4fv(colorUniform, 1, color, 0)
        GLES20.glEnableVertexAttribArray(posAttrib)
        GLES20.glVertexAttribPointer(posAttrib, 3, GLES20.GL_FLOAT, false, 0, reusableBuffer)
        GLES20.glDrawArrays(mode, 0, coords.size / 3)
        GLES20.glDisableVertexAttribArray(posAttrib)
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("KaszmirAR", "XRay shader error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val VS = "uniform mat4 u_Mvp; attribute vec3 a_Pos; void main() { gl_Position = u_Mvp * vec4(a_Pos, 1.0); }"
        private const val FS = "precision mediump float; uniform vec4 u_Color; void main() { gl_FragColor = u_Color; }"
    }
}
