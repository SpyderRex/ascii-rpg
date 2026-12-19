package com.spyderrex.vespertine.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import com.spyderrex.vespertine.engine.Chunk
import com.spyderrex.vespertine.engine.Director
import com.spyderrex.vespertine.engine.FrameData
import com.spyderrex.vespertine.engine.GlyphTable
import com.spyderrex.vespertine.engine.InstanceSink
import com.spyderrex.vespertine.engine.MeshGen
import com.spyderrex.vespertine.engine.Shaders
import com.spyderrex.vespertine.engine.WorldMesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Settings the UI can change while the renderer runs. */
class RenderSettings {
    @Volatile var cols = 300
    @Volatile var brightness = 1f
    @Volatile var zoom = 1f
    @Volatile var paused = false
    @Volatile var fps = 0f
    /** 0 = automatic, 1 = fast, 2 = sharp */
    @Volatile var quality = 0
    @Volatile var backing = 0.22f
    /** What the automatic mode settled on, for display. */
    @Volatile var activeLevel = "fast"
    @Volatile var errors = 0
}

/** The game view: a GLES 3.0 surface that draws the world as ASCII. */
class GameView(ctx: Context, director: Director, settings: RenderSettings) : GLSurfaceView(ctx) {
    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(AsciiRenderer(director, settings))
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}

private class Prog(vs: String, fs: String) {
    val id: Int
    private val locs = HashMap<String, Int>()

    init {
        val v = compile(GL_VERTEX_SHADER, Shaders.ES_HEADER + vs)
        val f = compile(GL_FRAGMENT_SHADER, Shaders.ES_HEADER + fs)
        id = glCreateProgram()
        glAttachShader(id, v); glAttachShader(id, f)
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("link: " + glGetProgramInfoLog(id))
        glDeleteShader(v); glDeleteShader(f)
    }

    private fun compile(type: Int, src: String): Int {
        val s = glCreateShader(type)
        glShaderSource(s, src)
        glCompileShader(s)
        val ok = IntArray(1)
        glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("compile: " + glGetShaderInfoLog(s))
        return s
    }

    fun use() = glUseProgram(id)
    fun loc(n: String) = locs.getOrPut(n) { glGetUniformLocation(id, n) }
    fun f(n: String, v: Float) { val l = loc(n); if (l >= 0) glUniform1f(l, v) }
    fun i(n: String, v: Int) { val l = loc(n); if (l >= 0) glUniform1i(l, v) }
    fun v2(n: String, a: Float, b: Float) { val l = loc(n); if (l >= 0) glUniform2f(l, a, b) }
    fun v3(n: String, a: FloatArray) { val l = loc(n); if (l >= 0) glUniform3f(l, a[0], a[1], a[2]) }
    fun m4(n: String, a: FloatArray) { val l = loc(n); if (l >= 0) glUniformMatrix4fv(l, 1, false, a, 0) }
    fun v4a(n: String, a: FloatArray, count: Int) { val l = loc(n); if (l >= 0) glUniform4fv(l, count, a, 0) }
    fun fa(n: String, a: FloatArray, count: Int) { val l = loc(n); if (l >= 0) glUniform1fv(l, count, a, 0) }
}

private class GpuChunk(val chunk: Chunk) {
    var version = -1
    var terrain = 0; var terrainVerts = 0
    var grass = 0; var grassCount = 0
    val inst = IntArray(4); val instCount = IntArray(4)
}

class AsciiRenderer(private val director: Director, private val settings: RenderSettings) : GLSurfaceView.Renderer {
    private lateinit var prim: Prog
    private lateinit var shadowP: Prog
    private lateinit var terr: Prog
    private lateinit var grassP: Prog
    private lateinit var part: Prog
    private lateinit var cellP: Prog
    private lateinit var asciiP: Prog

    private val meshVbo = IntArray(4); private val meshVerts = IntArray(4)
    private var bladeVbo = 0; private var bladeVerts = 0
    private var quadVbo = 0
    private var dynVbo = IntArray(4)
    private var partVbo = 0

    private var shadowTex = 0; private var shadowFbo = 0
    private val shadowSize = 1024
    private var sceneTex = 0; private var sceneFbo = 0; private var sceneDepth = 0
    private var cellTex = 0; private var cellFbo = 0
    private var overlayTex = 0
    private var atlasTex = 0
    private lateinit var glyphs: GlyphTable

    private var vw = 1; private var vh = 1
    private var cols = 0; private var rows = 0
    private var cellW = 1f; private var cellH = 1f
    private var originX = 0f; private var originY = 0f
    private var glyphAspect = 0.6f
    private var ss = 1                 // scene pixels per region: 1 = fast, 2 = sharp
    private var lite = false           // fewer lights, no shadows
    private var autoLocked = false
    private var perfT = 0f; private var perfFrames = 0; private var perfWait = 2.5f
    private val visible = ArrayList<GpuChunk>()

    private val frame = FrameData()
    private var last = 0L
    private var fpsAcc = 0f; private var fpsN = 0
    private var lastMesh: WorldMesh? = null
    private val gpuChunks = HashMap<Chunk, GpuChunk>()

    private var scratch: FloatBuffer = alloc(1 shl 16)
    private var overlayBuf: IntBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer()
    private var failed = false

    private fun alloc(floats: Int): FloatBuffer = ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun fill(a: FloatArray, n: Int): FloatBuffer {
        if (scratch.capacity() < n) scratch = alloc(max(n, scratch.capacity() * 2))
        scratch.clear(); scratch.put(a, 0, n); scratch.flip()
        return scratch
    }

    private fun newBuffer(): Int { val b = IntArray(1); glGenBuffers(1, b, 0); return b[0] }

    private fun upload(buf: Int, a: FloatArray, n: Int, usage: Int = GL_STATIC_DRAW) {
        glBindBuffer(GL_ARRAY_BUFFER, buf)
        glBufferData(GL_ARRAY_BUFFER, max(1, n) * 4, if (n > 0) fill(a, n) else null, usage)
    }

    // ================================================================ setup
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // a new context: forget ids from any old one so we never delete fresh objects by mistake
        sceneFbo = 0; cellFbo = 0; sceneTex = 0; cellTex = 0; overlayTex = 0; sceneDepth = 0
        try {
            prim = Prog(Shaders.PRIM_VS, Shaders.PRIM_FS)
            shadowP = Prog(Shaders.PRIM_VS, Shaders.SHADOW_FS)
            terr = Prog(Shaders.TERRAIN_VS, Shaders.TERRAIN_FS)
            grassP = Prog(Shaders.GRASS_VS, Shaders.GRASS_FS)
            part = Prog(Shaders.PART_VS, Shaders.PART_FS)
            cellP = Prog(Shaders.QUAD_VS, Shaders.CELL_FS)
            asciiP = Prog(Shaders.QUAD_VS, Shaders.ASCII_FS)
        } catch (e: Exception) {
            Log.e("Vespertine", "shader error", e); failed = true; return
        }
        val meshes = listOf(MeshGen.sphere(), MeshGen.capsule(), MeshGen.box(), MeshGen.torus())
        for (t in 0 until 4) { meshVbo[t] = newBuffer(); upload(meshVbo[t], meshes[t], meshes[t].size); meshVerts[t] = meshes[t].size / 8 }
        val blade = MeshGen.blade(); bladeVbo = newBuffer(); upload(bladeVbo, blade, blade.size); bladeVerts = blade.size / 2
        val q = MeshGen.quad(); quadVbo = newBuffer(); upload(quadVbo, q, q.size)
        for (t in 0 until 4) dynVbo[t] = newBuffer()
        partVbo = newBuffer()

        // shadow map
        val ids = IntArray(1)
        glGenTextures(1, ids, 0); shadowTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, shadowTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, shadowSize, shadowSize, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, null)
        texParams(GL_NEAREST)
        glGenFramebuffers(1, ids, 0); shadowFbo = ids[0]
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, shadowTex, 0)
        glDrawBuffers(1, intArrayOf(GL_NONE), 0)
        glReadBuffer(GL_NONE)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)

        buildAtlas()
        gpuChunks.clear(); lastMesh = null; cols = 0
        last = System.nanoTime()
    }

    private fun texParams(filter: Int) {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    }

    private fun buildAtlas() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.textSize = 30f
        paint.color = Color.WHITE
        val fm = paint.fontMetrics
        val cw = ceil(paint.measureText("M")).toInt()
        val ch = ceil(fm.descent - fm.ascent).toInt()
        glyphAspect = cw / ch.toFloat()
        val gc = GlyphTable.ATLAS_COLS; val gr = GlyphTable.ATLAS_ROWS
        val bmp = Bitmap.createBitmap(cw * gc, ch * gr, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.BLACK)
        for (i in 0 until 95) {
            val gx = i % gc; val gy = i / gc
            cv.drawText((32 + i).toChar().toString(), gx * cw.toFloat(), gy * ch - fm.ascent, paint)
        }
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        glyphs = GlyphTable { c ->
            val i = GlyphTable.index(c); val gx = i % gc; val gy = i / gc
            val out = FloatArray(6)
            for (r in 0 until 6) {
                val x0 = gx * cw + (r % 2) * cw / 2; val x1 = x0 + cw / 2
                val y0 = gy * ch + (r / 2) * ch / 3; val y1 = y0 + ch / 3
                var s = 0f
                for (y in y0 until y1) for (x in x0 until x1) s += (px[y * bmp.width + x] and 0xFF) / 255f
                out[r] = s / ((x1 - x0) * (y1 - y0))
            }
            out
        }
        val ids = IntArray(1)
        glGenTextures(1, ids, 0); atlasTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, atlasTex)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        bmp.recycle()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        vw = max(1, width); vh = max(1, height)
        cols = 0
    }

    private fun layout() {
        val c = settings.cols.coerceIn(60, 440)
        ss = when (settings.quality) { 1 -> 1; 2 -> 2; else -> ss }
        cellW = vw / c.toFloat()
        cellH = cellW / glyphAspect
        val r = max(10, floor(vh / cellH).toInt())
        cols = c; rows = r
        originX = 0f
        originY = (vh - rows * cellH) / 2f
        val ids = IntArray(1)
        if (sceneFbo != 0) {
            glDeleteFramebuffers(2, intArrayOf(sceneFbo, cellFbo), 0)
            glDeleteTextures(3, intArrayOf(sceneTex, cellTex, overlayTex), 0)
            glDeleteRenderbuffers(1, intArrayOf(sceneDepth), 0)
        }
        // scene: 4x6 pixels per cell (2x3 regions of 2x2)
        glGenTextures(1, ids, 0); sceneTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, sceneTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, cols * 2 * ss, rows * 3 * ss, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        texParams(GL_LINEAR)
        glGenRenderbuffers(1, ids, 0); sceneDepth = ids[0]
        glBindRenderbuffer(GL_RENDERBUFFER, sceneDepth)
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, cols * 2 * ss, rows * 3 * ss)
        glGenFramebuffers(1, ids, 0); sceneFbo = ids[0]
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sceneTex, 0)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, sceneDepth)
        // cells
        glGenTextures(1, ids, 0); cellTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, cellTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, cols, rows, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        texParams(GL_NEAREST)
        glGenFramebuffers(1, ids, 0); cellFbo = ids[0]
        glBindFramebuffer(GL_FRAMEBUFFER, cellFbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, cellTex, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        // overlay
        glGenTextures(1, ids, 0); overlayTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, overlayTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, cols, rows, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        texParams(GL_NEAREST)
        overlayBuf = ByteBuffer.allocateDirect(cols * rows * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
    }

    // ================================================================ chunks
    private fun syncChunks(mesh: WorldMesh?) {
        if (mesh !== lastMesh) {
            for (g in gpuChunks.values) freeChunk(g)
            gpuChunks.clear()
            lastMesh = mesh
        }
    }

    private fun freeChunk(g: GpuChunk) {
        val bufs = intArrayOf(g.terrain, g.grass, g.inst[0], g.inst[1], g.inst[2], g.inst[3]).filter { it != 0 }.toIntArray()
        if (bufs.isNotEmpty()) glDeleteBuffers(bufs.size, bufs, 0)
    }

    private fun gpu(c: Chunk): GpuChunk {
        val g = gpuChunks.getOrPut(c) { GpuChunk(c) }
        if (g.version != c.version) {
            if (g.terrain == 0) { g.terrain = newBuffer(); g.grass = newBuffer(); for (t in 0 until 4) g.inst[t] = newBuffer() }
            upload(g.terrain, c.terrain, c.terrainVerts * WorldMesh.TERRAIN_FLOATS); g.terrainVerts = c.terrainVerts
            upload(g.grass, c.grass, c.grassCount * WorldMesh.GRASS_FLOATS); g.grassCount = c.grassCount
            for (t in 0 until 4) { upload(g.inst[t], c.statics.data[t], c.statics.count[t] * InstanceSink.FLOATS); g.instCount[t] = c.statics.count[t] }
            g.version = c.version
        }
        return g
    }

    // ================================================================ drawing helpers
    private fun attrib(loc: Int, size: Int, stride: Int, offset: Int, divisor: Int) {
        glEnableVertexAttribArray(loc)
        glVertexAttribPointer(loc, size, GL_FLOAT, false, stride * 4, offset * 4)
        glVertexAttribDivisor(loc, divisor)
    }

    private fun disable(n: Int) { for (i in 0 until n) { glVertexAttribDivisor(i, 0); glDisableVertexAttribArray(i) } }

    private fun drawPrims(p: Prog, type: Int, buf: Int, count: Int) {
        if (count <= 0) return
        p.i("uType", type)
        glBindBuffer(GL_ARRAY_BUFFER, meshVbo[type])
        attrib(0, 3, 8, 0, 0); attrib(1, 3, 8, 3, 0); attrib(2, 2, 8, 6, 0)
        glBindBuffer(GL_ARRAY_BUFFER, buf)
        attrib(3, 4, 16, 0, 1); attrib(4, 4, 16, 4, 1); attrib(5, 4, 16, 8, 1); attrib(6, 4, 16, 12, 1)
        glDrawArraysInstanced(GL_TRIANGLES, 0, meshVerts[type], count)
    }

    private fun common(p: Prog, vp: FloatArray) {
        val f = frame
        p.m4("uViewProj", vp); p.f("uTime", f.time); p.v3("uCamPos", f.camPos)
        p.v3("uMoonDir", f.moonDir); p.v3("uMoonCol", f.moonCol); p.v3("uSkyAmb", f.skyAmb); p.v3("uGroundAmb", f.groundAmb)
        p.v3("uFogCol", f.fogCol); p.f("uFogDensity", f.fogDensity); p.f("uExposure", f.exposure)
        p.i("uLightCount", if (lite) min(f.lightCount, 6) else min(f.lightCount, 12)); p.v4a("uLightPos", f.lightPos, 16); p.v4a("uLightCol", f.lightCol, 16)
        p.m4("uShadowMat", f.shadowMat); p.f("uShadowOn", if (f.shadowOn && !lite) 1f else 0f)
        p.v3("uFocus2", f.focus2); p.f("uFocus2On", if (f.focus2On) 1f else 0f)
        p.v3("uPlayer", f.player); p.v3("uPlayerPos", f.player); p.f("uDread", f.dread)
        p.v3("uCamRight", f.camRight); p.v3("uCamUp", f.camUp)
        p.i("uShadow", 5)
    }

    // ================================================================ frame
    override fun onDrawFrame(gl: GL10?) {
        try { drawFrame() } catch (e: Throwable) {
            // record it and keep going rather than taking the whole game down
            com.spyderrex.vespertine.ui.CrashLog.nonFatal("renderer", e)
            settings.errors++
            try { glBindFramebuffer(GL_FRAMEBUFFER, 0); glDisable(GL_BLEND); glDepthMask(true); disable(7) } catch (_: Throwable) {}
        }
    }

    private fun drawFrame() {
        val now = System.nanoTime()
        val dt = min(0.1f, (now - last) / 1e9f)
        last = now
        fpsAcc += dt; fpsN++
        if (fpsAcc > 1f) { settings.fps = fpsN / fpsAcc; fpsAcc = 0f; fpsN = 0 }
        if (failed) { glClearColor(0.3f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT); return }
        adapt(dt)
        if (cols != settings.cols.coerceIn(60, 440)) layout()

        director.zoom = settings.zoom
        director.brightness = settings.brightness
        frame.cols = cols; frame.rows = rows
        val aspect = (cols * cellW) / (rows * cellH)
        if (!settings.paused) director.build(frame, dt, aspect)
        val f = frame
        if (director.snap == null || director.mesh == null || director.loadingArea) {
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            glViewport(0, 0, vw, vh)
            glClearColor(0.02f, 0.017f, 0.02f, 1f); glClear(GL_COLOR_BUFFER_BIT)
            return
        }
        syncChunks(director.mesh)
        visible.clear()
        for (c in f.visibleChunks) visible.add(gpu(c))
        val chunks = visible
        val shadows = f.shadowOn && !lite
        // dynamic instances
        for (t in 0 until 4) upload(dynVbo[t], f.dynamic.data[t], f.dynamic.count[t] * InstanceSink.FLOATS, GL_STREAM_DRAW)

        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LEQUAL)
        glDisable(GL_CULL_FACE)
        glDisable(GL_BLEND)

        // ---- shadow pass
        if (shadows) {
            glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo)
            glViewport(0, 0, shadowSize, shadowSize)
            glClear(GL_DEPTH_BUFFER_BIT)
            shadowP.use(); common(shadowP, f.shadowMat)
            for (g in chunks) for (t in 0 until 4) drawPrims(shadowP, t, g.inst[t], g.instCount[t])
            for (t in 0 until 4) drawPrims(shadowP, t, dynVbo[t], f.dynamic.count[t])
            disable(7)
        }

        // ---- scene pass
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo)
        glViewport(0, 0, cols * 2 * ss, rows * 3 * ss)
        val ex = f.exposure
        glClearColor(1f - exp(-f.fogCol[0] * ex), 1f - exp(-f.fogCol[1] * ex), 1f - exp(-f.fogCol[2] * ex), 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D, shadowTex)

        terr.use(); common(terr, f.viewProj)
        for (g in chunks) {
            if (g.terrainVerts == 0) continue
            glBindBuffer(GL_ARRAY_BUFFER, g.terrain)
            attrib(0, 3, 10, 0, 0); attrib(1, 3, 10, 3, 0); attrib(2, 3, 10, 6, 0); attrib(3, 1, 10, 9, 0)
            glDrawArrays(GL_TRIANGLES, 0, g.terrainVerts)
        }
        disable(4)

        prim.use(); common(prim, f.viewProj)
        for (g in chunks) for (t in 0 until 4) drawPrims(prim, t, g.inst[t], g.instCount[t])
        for (t in 0 until 4) drawPrims(prim, t, dynVbo[t], f.dynamic.count[t])
        disable(7)

        grassP.use(); common(grassP, f.viewProj)
        for (g in chunks) {
            if (g.grassCount == 0) continue
            glBindBuffer(GL_ARRAY_BUFFER, bladeVbo); attrib(0, 2, 2, 0, 0)
            glBindBuffer(GL_ARRAY_BUFFER, g.grass); attrib(1, 4, 8, 0, 1); attrib(2, 4, 8, 4, 1)
            glDrawArraysInstanced(GL_TRIANGLES, 0, bladeVerts, g.grassCount)
        }
        disable(3)

        if (f.particleCount > 0) {
            part.use(); common(part, f.viewProj)
            glEnable(GL_BLEND); glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE); glDepthMask(false)
            upload(partVbo, f.particles, f.particleCount * 8, GL_STREAM_DRAW)
            glBindBuffer(GL_ARRAY_BUFFER, quadVbo); attrib(0, 2, 2, 0, 0)
            glBindBuffer(GL_ARRAY_BUFFER, partVbo); attrib(1, 4, 8, 0, 1); attrib(2, 4, 8, 4, 1)
            glDrawArraysInstanced(GL_TRIANGLES, 0, 6, f.particleCount)
            disable(3)
            glDisable(GL_BLEND); glDepthMask(true)
        }
        glDisable(GL_DEPTH_TEST)

        // ---- cell pass
        glBindFramebuffer(GL_FRAMEBUFFER, cellFbo)
        glViewport(0, 0, cols, rows)
        cellP.use()
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneTex)
        cellP.i("uScene", 0); cellP.v2("uGrid", cols.toFloat(), rows.toFloat())
        cellP.v4a("uGA", glyphs.ga, 64); cellP.v4a("uGB", glyphs.gb, 64); cellP.i("uGlyphCount", glyphs.count)
        cellP.fa("uRamp", glyphs.ramp, 16); cellP.i("uRampCount", glyphs.rampCount)
        cellP.f("uEdgeRel", 0.42f); cellP.f("uEdgeAbs", 0.13f); cellP.f("uDirExp", 1.5f); cellP.f("uGlobalExp", 1.7f)
        cellP.f("uGain", 1.15f); cellP.f("uColorGain", 1.5f); cellP.f("uBlack", 0.1f); cellP.f("uOutline", 1f)
        fullscreen()

        // ---- overlay
        val ov = f.overlay
        if (ov.size == cols * rows) {
            overlayBuf.clear()
            for (r in rows - 1 downTo 0) {
                val base = r * cols
                for (c in 0 until cols) {
                    val v = ov[base + c]
                    // RGBA bytes in memory: r, g, b, glyph
                    val px = if (v == 0) 0 else {
                        val rr = (v shr 16) and 0xFF; val gg = (v shr 8) and 0xFF; val bb = v and 0xFF; val gi = (v ushr 24) and 0xFF
                        if (ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN) (gi shl 24) or (bb shl 16) or (gg shl 8) or rr
                        else (rr shl 24) or (gg shl 16) or (bb shl 8) or gi
                    }
                    overlayBuf.put(px)
                }
            }
            overlayBuf.flip()
            glBindTexture(GL_TEXTURE_2D, overlayTex)
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, cols, rows, GL_RGBA, GL_UNSIGNED_BYTE, overlayBuf)
        }

        // ---- ascii pass
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, vw, vh)
        asciiP.use()
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, cellTex)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, overlayTex)
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, atlasTex)
        asciiP.i("uCells", 0); asciiP.i("uOverlay", 1); asciiP.i("uAtlas", 2)
        asciiP.v2("uGrid", cols.toFloat(), rows.toFloat()); asciiP.v2("uCellPx", cellW, cellH)
        asciiP.v2("uOrigin", originX, originY)
        asciiP.v2("uAtlasGrid", GlyphTable.ATLAS_COLS.toFloat(), GlyphTable.ATLAS_ROWS.toFloat())
        asciiP.f("uBacking", settings.backing)
        val bgl = asciiP.loc("uBg"); if (bgl >= 0) glUniform3f(bgl, f.bg[0], f.bg[1], f.bg[2])
        fullscreen()
        glActiveTexture(GL_TEXTURE0)
    }

    /** Automatic quality: start fast, go sharp if there is headroom, drop extras if frames run slow. */
    private fun adapt(dt: Float) {
        if (settings.quality != 0) {
            val want = if (settings.quality == 2) 2 else 1
            lite = false
            if (want != ss) { ss = want; cols = 0 }
            settings.activeLevel = if (ss == 2) "sharp" else "fast"
            return
        }
        perfT += dt; perfFrames++
        if (perfT < perfWait) return
        val fps = perfFrames / perfT
        perfT = 0f; perfFrames = 0; perfWait = 2f
        when {
            fps < 26f && ss == 2 -> { ss = 1; cols = 0; autoLocked = true }
            fps < 26f && !lite -> { lite = true; autoLocked = true }
            fps > 52f && lite -> lite = false
            fps > 56f && ss == 1 && !autoLocked -> { ss = 2; cols = 0 }
        }
        settings.activeLevel = (if (ss == 2) "sharp" else "fast") + if (lite) ", lite" else ""
    }

    private fun fullscreen() {
        glBindBuffer(GL_ARRAY_BUFFER, quadVbo)
        attrib(0, 2, 2, 0, 0)
        glDrawArrays(GL_TRIANGLES, 0, 6)
        disable(1)
    }
}
