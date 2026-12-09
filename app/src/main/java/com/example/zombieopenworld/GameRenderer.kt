package com.example.zombieopenworld

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

class GameRenderer(context: Context, initial: SensitivitySettings) : GLSurfaceView.Renderer {

    @Volatile var settings: SensitivitySettings = initial
    @Volatile var moveX = 0f
    @Volatile var moveY = 0f

    val world = GameWorld()
    val gyro = GyroController(context)
    var onHud: ((String) -> Unit)? = null

    private val cubeBuf: FloatBuffer = buildUnitCube()
    private var program = 0
    private var aPos = 0
    private var uMvp = 0
    private var uColor = 0

    private val model = FloatArray(16)
    private val view = FloatArray(16)
    private val proj = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)

    private var aspect = 1f
    private var lastNs = 0L
    private var frame = 0
    private val chunkCache = HashMap<Long, List<Building>>()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.55f, 0.6f, 0.7f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        program = link(VERTEX_SHADER, FRAGMENT_SHADER)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        uMvp = GLES20.glGetUniformLocation(program, "uMVP")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        lastNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspect = width.toFloat() / height.toFloat()
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNs = now

        val s = settings
        if (s.gyroEnabled && gyro.available) {
            val k = s.gyro * s.forScope(world.scope) * dt
            world.yaw -= gyro.rateX * k
            world.pitch = (world.pitch + gyro.rateY * k).coerceIn(-1.4f, 1.4f)
        }
        world.update(dt, moveX, moveY)

        // الكاميرا
        val dir = lookDir()
        val eyeY = EYE_HEIGHT
        Matrix.setLookAtM(
            view, 0,
            world.px, eyeY, world.pz,
            world.px + dir[0], eyeY + dir[1], world.pz + dir[2],
            0f, 1f, 0f
        )
        // الزووم: كل سكوب بيقرب الرؤية حسب قوة التكبير بتاعته
        val fov = 70f / world.scope.magnification
        Matrix.perspectiveM(proj, 0, fov, aspect, 0.1f, 1500f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, cubeBuf)

        // الأرض
        val g = (0.35f - 0.02f * world.zone).coerceAtLeast(0.15f)
        drawBox(world.px - 1000f, -0.2f, world.pz - 1000f, 2000f, 0.2f, 2000f, g, g * 0.95f, g * 0.8f)

        // المباني حسب الـ chunks حوالين اللاعب
        val cx0 = floor(world.px / CHUNK_SIZE).toInt()
        val cz0 = floor(world.pz / CHUNK_SIZE).toInt()
        for (cx in cx0 - 3..cx0 + 3) {
            for (cz in cz0 - 3..cz0 + 3) {
                for (b in chunk(cx, cz)) {
                    drawBox(b.x, 0f, b.z, b.sx, b.sy, b.sz, b.r, b.g, b.b)
                }
            }
        }

        // الزومبي
        for (z in world.zombies) {
            if (!z.alive) continue
            drawBox(z.x - 0.4f, 0f, z.z - 0.4f, 0.8f, 1.5f, 0.8f, 0.2f, 0.5f, 0.2f)
            drawBox(z.x - 0.25f, 1.5f, z.z - 0.25f, 0.5f, 0.4f, 0.5f, 0.35f, 0.6f, 0.3f)
        }

        frame++
        if (frame % 10 == 0) {
            onHud?.invoke(
                "❤ ${world.health.toInt()}/${world.maxHealth.toInt()}  " +
                        "مستوى ${world.level}  قتلى ${world.kills}  " +
                        "منطقة ${world.zone}  ${world.weapon.label}  ${world.scope.label}"
            )
        }
    }

    /** يُنفذ على الـ GL thread فقط. */
    fun fire(): Boolean {
        val origin = floatArrayOf(world.px, EYE_HEIGHT, world.pz)
        return world.tryFire(origin, lookDir())
    }

    private fun lookDir(): FloatArray {
        val cp = cos(world.pitch)
        return floatArrayOf(cp * sin(world.yaw), sin(world.pitch), -cp * cos(world.yaw))
    }

    private val chunkCacheKey = { cx: Int, cz: Int ->
        (cx.toLong() shl 32) or (cz.toLong() and 0xffffffffL)
    }

    private fun chunk(cx: Int, cz: Int): List<Building> =
        chunkCache.getOrPut(chunkCacheKey(cx, cz)) { WorldGen.buildingsIn(cx, cz) }

    private fun drawBox(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, sx, sy, sz)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniform4f(uColor, r, g, b, 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun buildUnitCube(): FloatBuffer {
        val c = arrayOf(
            floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 0f, 0f),
            floatArrayOf(1f, 1f, 0f), floatArrayOf(0f, 1f, 0f),
            floatArrayOf(0f, 0f, 1f), floatArrayOf(1f, 0f, 1f),
            floatArrayOf(1f, 1f, 1f), floatArrayOf(0f, 1f, 1f)
        )
        val faces = arrayOf(
            intArrayOf(4, 5, 6, 7), intArrayOf(1, 0, 3, 2), intArrayOf(0, 4, 7, 3),
            intArrayOf(5, 1, 2, 6), intArrayOf(3, 7, 6, 2), intArrayOf(0, 1, 5, 4)
        )
        val buf = ByteBuffer.allocateDirect(36 * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (f in faces) {
            for (i in intArrayOf(0, 1, 2, 0, 2, 3)) {
                val v = c[f[i]]
                buf.put(v[0]); buf.put(v[1]); buf.put(v[2])
            }
        }
        buf.position(0)
        return buf
    }

    private fun link(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMVP;
            attribute vec3 aPos;
            void main() { gl_Position = uMVP * vec4(aPos, 1.0); }
        """
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            void main() { gl_FragColor = uColor; }
        """
    }
}
