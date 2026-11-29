package com.onoseto.chipsnfish.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.TextureView
import com.onoseto.chipsnfish.R
import com.onoseto.chipsnfish.game.Chess
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The real 3D chess board: textured models drawn with OpenGL ES 3 on their own thread.
 * World units: one square = 1, the playing surface is y = 0, a1 at (-3.5, 0, 3.5), h8 at (3.5, 0, -3.5).
 */
class Chess3DView(ctx: Context) : TextureView(ctx), TextureView.SurfaceTextureListener {

    class Anim(val piece: Int, val from: Int, val to: Int, val t0: Long)

    /** What to show; replaced as a whole from the UI thread. */
    class Scene(
        val board: IntArray = Chess.start().b,
        val black: Boolean = false,       // look from black's side
        val sel: Int = -1,
        val targets: List<Int> = emptyList(),
        val last: Int? = null,
        val hint: Int? = null,
        val check: Int = -1,
        val anims: List<Anim> = emptyList(),
    )

    @Volatile var scene = Scene()
        set(v) {
            val turn = field.black != v.black
            field = v
            if (turn) { az = if (v.black) Math.PI.toFloat() else 0f }
            thread?.requestRender()
        }
    var onTap: ((Int) -> Unit)? = null

    // camera, changed by dragging
    @Volatile private var az = 0f
    @Volatile private var el = 0.92f

    private var thread: GLThread? = null

    init {
        surfaceTextureListener = this
        isOpaque = false
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        thread = GLThread(st, w, h, Renderer(context.applicationContext)).also { it.start() }
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { thread?.resize(w, h) }
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { thread?.quit(); thread = null; return true }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    // ---- touch: drag turns the board, a tap picks a square ----
    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f; private var dragging = false
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; dragging = false; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && (abs(e.x - downX) > 14 * resources.displayMetrics.density || abs(e.y - downY) > 14 * resources.displayMetrics.density)) dragging = true
                if (dragging) {
                    az -= (e.x - lastX) * 0.0065f
                    el = (el + (e.y - lastY) * 0.004f).coerceIn(0.42f, 1.45f)
                    lastX = e.x; lastY = e.y
                    thread?.requestRender()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) thread?.renderer?.pick(e.x, e.y)?.let { sq -> post { onTap?.invoke(sq) } }
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    /** Back to the starting view (double use: after turning the board around). */
    fun resetView() { az = if (scene.black) Math.PI.toFloat() else 0f; el = 0.92f; thread?.requestRender() }

    // ------------------------------------------------------------------
    private inner class Renderer(val ctx: Context) {
        private var prog = 0; private var quad = 0
        private val meshes = HashMap<String, IntArray>()   // vao, count
        private val tex = HashMap<String, Int>()
        private var quadVao = 0
        private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16); private val inv = FloatArray(16)
        private val model = FloatArray(16)
        private var w = 1; private var h = 1
        private var dist = 14f
        @Volatile private var vpSnap = FloatArray(16)

        fun animating(): Boolean {
            val now = SystemClock.uptimeMillis()
            return scene.anims.any { now - it.t0 < DUR }
        }

        fun init() {
            prog = program(VS, FS); quad = program(QVS, QFS)
            loadMeshes()
            for ((k, id) in listOf("white" to R.raw.chess_white, "black" to R.raw.chess_black, "board" to R.raw.chess_board,
                "white_n" to R.raw.chess_white_n, "black_n" to R.raw.chess_black_n, "board_n" to R.raw.chess_board_n)) tex[k] = texture(id)
            // a unit quad on the board plane
            val q = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
            val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0); GLES30.glBindVertexArray(vao[0])
            val vbo = IntArray(1); GLES30.glGenBuffers(1, vbo, 0); GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, q.size * 4, fb(q), GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
            quadVao = vao[0]
            GLES30.glBindVertexArray(0)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
        }

        fun resize(w: Int, h: Int) {
            this.w = max(1, w); this.h = max(1, h)
            GLES30.glViewport(0, 0, this.w, this.h)
            Matrix.perspectiveM(proj, 0, 32f, this.w / this.h.toFloat(), 1f, 80f)
        }

        private fun camera() {
            // find the distance at which the whole board (and the tall back pieces) fits
            fun fits(d: Float): Boolean {
                look(d)
                val pts = floatArrayOf(-4.7f, 0f, -4.7f, 4.7f, 0f, -4.7f, -4.7f, 0f, 4.7f, 4.7f, 0f, 4.7f, -4.2f, 1.7f, -4.2f, 4.2f, 1.7f, -4.2f, -4.2f, 1.7f, 4.2f, 4.2f, 1.7f, 4.2f)
                val v = FloatArray(4); val o = FloatArray(4)
                for (i in pts.indices step 3) {
                    v[0] = pts[i]; v[1] = pts[i + 1]; v[2] = pts[i + 2]; v[3] = 1f
                    Matrix.multiplyMV(o, 0, vp, 0, v, 0)
                    if (o[3] <= 0f || abs(o[0] / o[3]) > 0.97f || abs(o[1] / o[3]) > 0.97f) return false
                }
                return true
            }
            var lo = 6f; var hi = 60f
            repeat(18) { val m = (lo + hi) / 2; if (fits(m)) hi = m else lo = m }
            dist = hi
            look(dist)
        }

        private fun look(d: Float) {
            val ex = sin(az) * cos(el) * d; val ey = sin(el) * d; val ez = cos(az) * cos(el) * d
            Matrix.setLookAtM(view, 0, ex, ey + 0.2f, ez, 0f, 0.2f, 0f, 0f, 1f, 0f)
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        }

        fun draw() {
            val sc = scene
            camera()
            vpSnap = vp.copyOf()
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
            val eye = floatArrayOf(sin(az) * cos(el) * dist, sin(el) * dist + 0.2f, cos(az) * cos(el) * dist)
            val now = SystemClock.uptimeMillis()

            // board
            GLES30.glUseProgram(prog)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(prog, "uVP"), 1, false, vp, 0)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(prog, "uEye"), 1, eye, 0)
            Matrix.setIdentityM(model, 0)
            drawMesh("board", "board", model, 0f, 0f, 0f, 0f, 0.6f)

            // marks on the squares
            GLES30.glUseProgram(quad)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(quad, "uVP"), 1, false, vp, 0)
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            sc.last?.let { m -> mark(Chess.from(m), 1, 0.85f, 0.88f, 0.35f, 0.30f); mark(Chess.to(m), 1, 0.85f, 0.88f, 0.35f, 0.40f) }
            sc.hint?.let { m -> mark(Chess.from(m), 1, 0.35f, 0.7f, 1f, 0.40f); mark(Chess.to(m), 1, 0.35f, 0.7f, 1f, 0.55f) }
            if (sc.sel >= 0) mark(sc.sel, 1, 0.35f, 0.85f, 0.45f, 0.45f)
            if (sc.check >= 0) mark(sc.check, 0, 1f, 0.12f, 0.1f, 0.85f, 0.75f)
            // soft shadows under the pieces
            val moving = sc.anims.filter { now - it.t0 < DUR }
            val hidden = moving.map { it.to }.toSet()
            for (s in 0..63) if (sc.board[s] != 0 && s !in hidden) mark(s, 0, 0f, 0f, 0f, 0.42f, 0.44f)
            for (a in moving) { val (x, _, z) = animPos(a, now); markAt(x, z, 0, 0f, 0f, 0f, 0.32f, 0.44f) }
            for (t in sc.targets) if (sc.board[t] != 0) mark(t, 3, 0.15f, 0.65f, 0.3f, 0.75f) else mark(t, 2, 0.1f, 0.35f, 0.15f, 0.55f)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)

            // pieces
            GLES30.glUseProgram(prog)
            for (s in 0..63) {
                val pc = sc.board[s]
                if (pc == 0 || s in hidden) continue
                val lift = if (s == sc.sel) 0.16f else 0f
                val glow = if (s == sc.sel) 0.12f else 0f
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, Chess.file(s) - 3.5f, lift, 3.5f - Chess.rank(s))
                piece(pc, model, glow)
            }
            for (a in moving) {
                val (x, y, z) = animPos(a, now)
                Matrix.setIdentityM(model, 0); Matrix.translateM(model, 0, x, y, z)
                piece(a.piece, model, 0f)
            }
        }

        private fun animPos(a: Anim, now: Long): Triple<Float, Float, Float> {
            val t = ((now - a.t0) / DUR.toFloat()).coerceIn(0f, 1f)
            val e = t * t * (3 - 2 * t)
            val x0 = Chess.file(a.from) - 3.5f; val z0 = 3.5f - Chess.rank(a.from)
            val x1 = Chess.file(a.to) - 3.5f; val z1 = 3.5f - Chess.rank(a.to)
            val hop = if (abs(a.piece) == Chess.N) 0.9f else 0.25f
            return Triple(x0 + (x1 - x0) * e, hop * 4 * t * (1 - t), z0 + (z1 - z0) * e)
        }

        private fun piece(pc: Int, m: FloatArray, glow: Float) {
            val name = when (abs(pc)) { Chess.P -> "pawn"; Chess.N -> "knight"; Chess.B -> "bishop"; Chess.R -> "rook"; Chess.Q -> "queen"; else -> "king" } + if (pc > 0) "_w" else "_b"
            drawMesh(name, if (pc > 0) "white" else "black", m, 0.95f, 0.85f, 0.4f, glow, 1f)
        }

        private fun drawMesh(name: String, t: String, m: FloatArray, r: Float, g: Float, b: Float, tint: Float, spec: Float) {
            val ms = meshes[name] ?: return
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(prog, "uM"), 1, false, m, 0)
            GLES30.glUniform4f(GLES30.glGetUniformLocation(prog, "uTint"), r, g, b, tint)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uSpec"), spec)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[t]!!)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uTex"), 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[t + "_n"]!!)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uNor"), 1)
            GLES30.glBindVertexArray(ms[0])
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, ms[1], GLES30.GL_UNSIGNED_SHORT, 0)
            GLES30.glBindVertexArray(0)
        }

        private fun mark(s: Int, mode: Int, r: Float, g: Float, b: Float, a: Float, size: Float = 0.5f) =
            markAt(Chess.file(s) - 3.5f, 3.5f - Chess.rank(s), mode, r, g, b, a, size)

        private fun markAt(x: Float, z: Float, mode: Int, r: Float, g: Float, b: Float, a: Float, size: Float = 0.5f) {
            GLES30.glUniform4f(GLES30.glGetUniformLocation(quad, "uRect"), x, z, size, 0.004f)
            GLES30.glUniform4f(GLES30.glGetUniformLocation(quad, "uCol"), r, g, b, a)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(quad, "uMode"), mode)
            GLES30.glBindVertexArray(quadVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_FAN, 0, 4)
            GLES30.glBindVertexArray(0)
        }

        /** screen point → square under it (or null) */
        fun pick(px: Float, py: Float): Int? {
            val m = vpSnap
            if (!Matrix.invertM(inv, 0, m, 0)) return null
            val nx = px / width * 2 - 1; val ny = 1 - py / height * 2
            val a = FloatArray(4); val b = FloatArray(4)
            Matrix.multiplyMV(a, 0, inv, 0, floatArrayOf(nx, ny, -1f, 1f), 0)
            Matrix.multiplyMV(b, 0, inv, 0, floatArrayOf(nx, ny, 1f, 1f), 0)
            for (i in 0..2) { a[i] /= a[3]; b[i] /= b[3] }
            val dy = b[1] - a[1]
            if (abs(dy) < 1e-6f) return null
            // aim a bit above the board so tapping a piece's body picks its square
            val t = (0.35f - a[1]) / dy
            val x = a[0] + (b[0] - a[0]) * t; val z = a[2] + (b[2] - a[2]) * t
            val f = floor(x + 4f).toInt(); val r = floor(4f - z).toInt()
            return if (f in 0..7 && r in 0..7) Chess.sq(f, r) else null
        }

        private fun loadMeshes() {
            val bytes = ctx.resources.openRawResource(R.raw.chess_meshes).use { it.readBytes() }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            bb.position(4)
            val n = bb.int
            repeat(n) {
                val nl = bb.int; val nb = ByteArray(nl); bb.get(nb); val name = String(nb)
                val nv = bb.int; val ni = bb.int
                val vb = ByteBuffer.allocateDirect(nv * 48).order(ByteOrder.nativeOrder())
                for (k in 0 until nv * 12) vb.putFloat(bb.float)
                vb.position(0)
                val ib = ByteBuffer.allocateDirect(ni * 2).order(ByteOrder.nativeOrder())
                for (k in 0 until ni) ib.putShort(bb.short)
                ib.position(0)
                val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0); GLES30.glBindVertexArray(vao[0])
                val bufs = IntArray(2); GLES30.glGenBuffers(2, bufs, 0)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[0]); GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, nv * 48, vb, GLES30.GL_STATIC_DRAW)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bufs[1]); GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, ni * 2, ib, GLES30.GL_STATIC_DRAW)
                GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 48, 0)
                GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 48, 12)
                GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 48, 24)
                GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 48, 32)
                GLES30.glBindVertexArray(0)
                meshes[name] = intArrayOf(vao[0], ni)
            }
        }

        private fun texture(id: Int): Int {
            val o = BitmapFactory.Options().apply { inScaled = false; inPremultiplied = false }
            val bmp = BitmapFactory.decodeResource(ctx.resources, id, o)
            val t = IntArray(1); GLES30.glGenTextures(1, t, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
            // upload by hand: the alpha channel holds roughness, so it must not be premultiplied
            val bw = bmp.width; val bh = bmp.height
            val px = IntArray(bw * bh); bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
            val buf = ByteBuffer.allocateDirect(bw * bh * 4).order(ByteOrder.nativeOrder())
            for (c in px) { buf.put((c shr 16 and 255).toByte()); buf.put((c shr 8 and 255).toByte()); buf.put((c and 255).toByte()); buf.put((c ushr 24).toByte()) }
            buf.position(0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, bw, bh, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
            bmp.recycle()
            return t[0]
        }

        private fun program(vs: String, fs: String): Int {
            fun sh(type: Int, src: String): Int {
                val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
                val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
                if (ok[0] == 0) throw RuntimeException("shader: " + GLES30.glGetShaderInfoLog(s))
                return s
            }
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, sh(GLES30.GL_VERTEX_SHADER, vs)); GLES30.glAttachShader(p, sh(GLES30.GL_FRAGMENT_SHADER, fs))
            GLES30.glLinkProgram(p)
            val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) throw RuntimeException("link: " + GLES30.glGetProgramInfoLog(p))
            return p
        }

        private fun fb(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
    }

    // ------------------------------------------------------------------
    private inner class GLThread(val st: SurfaceTexture, var w: Int, var h: Int, val renderer: Renderer) : Thread("chess-gl") {
        private val lock = Object()
        @Volatile private var running = true
        private var dirty = true
        private var resized = true

        fun requestRender() = synchronized(lock) { dirty = true; lock.notifyAll() }
        fun resize(w: Int, h: Int) = synchronized(lock) { this.w = w; this.h = h; resized = true; dirty = true; lock.notifyAll() }
        fun quit() { running = false; requestRender(); runCatching { join(800) } }

        private fun config(dpy: android.opengl.EGLDisplay, samples: Int): EGLConfig? {
            val attrs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 24,
                EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */, EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE,
            )
            val cfgs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            return if (EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) && n[0] > 0) cfgs[0] else null
        }

        override fun run() {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2); EGL14.eglInitialize(dpy, ver, 0, ver, 1)
            val cfg = config(dpy, 4) ?: config(dpy, 0) ?: return fail("no EGL config")
            val ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            val surf = EGL14.eglCreateWindowSurface(dpy, cfg, st, intArrayOf(EGL14.EGL_NONE), 0)
            if (surf == null || surf == EGL14.EGL_NO_SURFACE) return fail("no EGL surface")
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
            try {
                renderer.init()
                while (running) {
                    var ww: Int; var hh: Int; var rs: Boolean
                    synchronized(lock) {
                        while (running && !dirty && !renderer.animating()) lock.wait()
                        dirty = false; ww = w; hh = h; rs = resized; resized = false
                    }
                    if (!running) break
                    if (rs) renderer.resize(ww, hh)
                    renderer.draw()
                    EGL14.eglSwapBuffers(dpy, surf)
                }
            } catch (e: Throwable) {
                com.onoseto.chipsnfish.ErrorLog.add("chess 3d", e)
                fail(e.message ?: "3D error")
            } finally {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(dpy, surf)
                EGL14.eglDestroyContext(dpy, ctx)
            }
        }

        private fun fail(msg: String) { Handler(Looper.getMainLooper()).post { onFail?.invoke(msg) } }
    }

    /** called when 3D can't run on this phone (then the app shows the 2D board) */
    var onFail: ((String) -> Unit)? = null

    companion object {
        const val DUR = 380L

        private const val VS = """#version 300 es
layout(location=0) in vec3 aPos; layout(location=1) in vec3 aNrm; layout(location=2) in vec2 aUv; layout(location=3) in vec4 aTan;
uniform mat4 uVP; uniform mat4 uM;
out vec3 vPos; out vec3 vN; out vec2 vUv; out vec4 vT;
void main() {
  vec4 w = uM * vec4(aPos, 1.0);
  vPos = w.xyz; mat3 m = mat3(uM);
  vN = normalize(m * aNrm); vT = vec4(normalize(m * aTan.xyz), aTan.w); vUv = aUv;
  gl_Position = uVP * w;
}"""

        private const val FS = """#version 300 es
precision mediump float;
in vec3 vPos; in vec3 vN; in vec2 vUv; in vec4 vT;
uniform sampler2D uTex; uniform sampler2D uNor; uniform vec3 uEye; uniform vec4 uTint; uniform float uSpec;
out vec4 o;
void main() {
  vec4 a = texture(uTex, vUv);
  vec3 N = normalize(vN);
  vec3 T = normalize(vT.xyz - N * dot(N, vT.xyz));
  vec3 B = cross(N, T) * vT.w;
  vec3 tn = texture(uNor, vUv).xyz * 2.0 - 1.0;
  N = normalize(mat3(T, B, N) * tn);
  vec3 V = normalize(uEye - vPos);
  vec3 L1 = normalize(vec3(-0.45, 0.85, 0.40));
  vec3 L2 = normalize(vec3(0.65, 0.45, -0.55));
  float d1 = max(dot(N, L1), 0.0);
  float d2 = max(dot(N, L2), 0.0);
  float rough = clamp(a.a, 0.05, 1.0);
  float shin = mix(90.0, 8.0, rough);
  vec3 H = normalize(L1 + V);
  float s = pow(max(dot(N, H), 0.0), shin) * (1.0 - rough) * uSpec * 0.9;
  float hemi = 0.5 + 0.5 * N.y;
  vec3 col = a.rgb * (0.16 + 0.22 * hemi + 0.82 * d1 + 0.22 * d2) + vec3(s);
  col += pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.10;
  col = mix(col, uTint.rgb, uTint.a);
  o = vec4(col, 1.0);
}"""

        private const val QVS = """#version 300 es
layout(location=0) in vec2 aPos;
uniform mat4 uVP; uniform vec4 uRect;
out vec2 vL;
void main() {
  vL = aPos;
  gl_Position = uVP * vec4(uRect.x + aPos.x * uRect.z, uRect.w, uRect.y - aPos.y * uRect.z, 1.0);
}"""

        private const val QFS = """#version 300 es
precision mediump float;
in vec2 vL; uniform vec4 uCol; uniform int uMode;
out vec4 o;
void main() {
  float d = length(vL);
  float a = uCol.a;
  if (uMode == 0) a *= pow(clamp(1.0 - d, 0.0, 1.0), 1.6);
  else if (uMode == 1) { float e = max(abs(vL.x), abs(vL.y)); a *= 1.0 - smoothstep(0.92, 1.0, e) * 0.5; }
  else if (uMode == 2) a *= 1.0 - smoothstep(0.24, 0.30, d);
  else { a *= smoothstep(0.76, 0.82, d) * (1.0 - smoothstep(0.93, 0.99, d)); }
  if (a < 0.003) discard;
  o = vec4(uCol.rgb, a);
}"""
    }
}
