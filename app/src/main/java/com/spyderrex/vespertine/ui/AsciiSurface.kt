package com.spyderrex.vespertine.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.spyderrex.vespertine.engine.AnimState
import com.spyderrex.vespertine.engine.BattleBackdrop
import com.spyderrex.vespertine.engine.Camera
import com.spyderrex.vespertine.engine.CreatureModel
import com.spyderrex.vespertine.engine.Creatures
import com.spyderrex.vespertine.engine.Frame
import com.spyderrex.vespertine.engine.Lighting
import com.spyderrex.vespertine.engine.RSprite
import com.spyderrex.vespertine.engine.RenderWorld
import com.spyderrex.vespertine.engine.Raycaster
import com.spyderrex.vespertine.engine.SdfRenderer
import com.spyderrex.vespertine.engine.Shaper
import com.spyderrex.vespertine.engine.SubBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Floating text drawn on top of the ASCII frame (damage numbers, sparks). */
class Floater(val text: String, var x: Float, var y: Float, val color: Int, var life: Float, val vy: Float = -4f)

/** Everything the render thread needs, written by the UI thread. */
class RenderState {
    enum class Scene { TITLE, EXPLORE, BATTLE, BLACK }

    @Volatile var scene = Scene.TITLE
    @Volatile var world: RenderWorld? = null
    @Volatile var targetX = 0f
    @Volatile var targetY = 0f
    @Volatile var targetAngle = 0f
    @Volatile var snapCamera = true
    @Volatile var sprites: List<RSprite> = emptyList()
    val lighting = Lighting()
    @Volatile var model: CreatureModel = Creatures.VEILED_MOTHER
    val backdrop = BattleBackdrop()
    // animation triggers (render-thread time in seconds when they started)
    @Volatile var attackAt = -10f
    @Volatile var hurtAt = -10f
    @Volatile var castAt = -10f
    @Volatile var deathAt = -10f
    @Volatile var shakeAt = -10f
    @Volatile var redAt = -10f
    @Volatile var cols = 60
    val floaters = ConcurrentLinkedQueue<Floater>()
    @Volatile var now = 0f
}

class AsciiSurface(context: Context, val state: RenderState) : SurfaceView(context), SurfaceHolder.Callback {
    private var thread: Thread? = null
    @Volatile private var running = false
    private var surfaceW = 0
    private var surfaceH = 0

    init { holder.addCallback(this) }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceW = width; surfaceH = height
        stop()
        running = true
        thread = Thread({ loop() }, "ascii-render").also { it.start() }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) { stop() }

    private fun stop() {
        running = false
        thread?.let { try { it.join(500) } catch (_: InterruptedException) {} }
        thread = null
    }

    // ------------------------------------------------------------------ render loop
    private fun loop() {
        var cols = state.cols
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; color = Color.WHITE }
        var layout = Layout.make(surfaceW, surfaceH, cols, paint)
        var shaper = Shaper(Shaper.SHAPES, layout.coverage)
        var sub = SubBuffer(layout.cols, layout.rows)
        var frame = Frame(layout.cols, layout.rows)
        val ray = Raycaster()
        val sdf = SdfRenderer()
        val cam = Camera()
        val anim = AnimState()
        val start = System.nanoTime()
        var last = start
        val activeFloaters = ArrayList<Floater>()
        var lastScene = state.scene

        while (running) {
            val nowNs = System.nanoTime()
            val t = (nowNs - start) / 1e9f
            val dt = ((nowNs - last) / 1e9f).coerceIn(0f, 0.1f)
            last = nowNs
            state.now = t
            if (state.cols != cols) {
                cols = state.cols
                layout = Layout.make(surfaceW, surfaceH, cols, paint)
                shaper = Shaper(Shaper.SHAPES, layout.coverage)
                sub = SubBuffer(layout.cols, layout.rows); frame = Frame(layout.cols, layout.rows)
            }
            ray.pixelAspect = layout.pixelAspect
            sdf.pixelAspect = layout.pixelAspect
            val scene = state.scene
            if (scene != lastScene) { lastScene = scene; activeFloaters.clear() }

            try {
                when (scene) {
                    RenderState.Scene.EXPLORE -> {
                        val w = state.world
                        if (w != null) {
                            // smooth the camera toward the grid position / facing
                            if (state.snapCamera) {
                                cam.x = state.targetX; cam.y = state.targetY; cam.angle = state.targetAngle; state.snapCamera = false
                            } else {
                                val k = min(1f, dt * 9f)
                                val dx = state.targetX - cam.x; val dy = state.targetY - cam.y
                                cam.x += dx * k; cam.y += dy * k
                                var da = state.targetAngle - cam.angle
                                while (da > PI) da -= (2 * PI).toFloat()
                                while (da < -PI) da += (2 * PI).toFloat()
                                cam.angle += da * min(1f, dt * 10f)
                                val moving = abs(dx) + abs(dy) > 0.02f
                                cam.bob = if (moving) sin(t * 14f) * 0.6f else cam.bob * 0.8f
                            }
                            ray.render(w, cam, state.sprites, state.lighting, t, sub)
                            shaper.shape(sub, frame)
                        }
                    }
                    RenderState.Scene.BATTLE, RenderState.Scene.TITLE -> {
                        anim.t = t
                        anim.attack = pulse(t - state.attackAt, 0.55f)
                        anim.hurt = pulse(t - state.hurtAt, 0.35f)
                        anim.cast = pulse(t - state.castAt, 0.7f)
                        anim.death = if (t - state.deathAt in 0f..10f) ((t - state.deathAt) / 1.4f).coerceIn(0f, 1f) else 0f
                        val shake = if (t - state.shakeAt in 0f..0.35f) sin(t * 90f) * 0.12f * (1f - (t - state.shakeAt) / 0.35f) else 0f
                        sdf.render(state.model, anim, state.backdrop, sub, shake)
                        val red = pulse(t - state.redAt, 0.4f)
                        if (red > 0f) for (i in sub.r.indices) sub.r[i] += red * 0.25f
                        shaper.shape(sub, frame)
                    }
                    RenderState.Scene.BLACK -> { frame.chars.fill(' ') }
                }
            } catch (e: Exception) {
                // never let a render glitch kill the thread
            }

            // floaters
            while (true) { val f = state.floaters.poll() ?: break; activeFloaters.add(f) }
            val it = activeFloaters.iterator()
            while (it.hasNext()) {
                val f = it.next()
                f.life -= dt; f.y += f.vy * dt
                if (f.life <= 0f) { it.remove(); continue }
                frame.put((f.x * frame.cols - f.text.length / 2f).toInt(), (f.y * frame.rows).toInt(), f.text, f.color)
            }

            draw(frame, layout, paint)
            val spent = (System.nanoTime() - nowNs) / 1_000_000
            val target = 33L
            if (spent < target) try { Thread.sleep(target - spent) } catch (_: InterruptedException) {}
        }
    }

    private fun pulse(dt: Float, len: Float): Float {
        if (dt < 0f || dt > len) return 0f
        return sin(dt / len * PI.toFloat())
    }

    private fun draw(frame: Frame, layout: Layout, paint: Paint) {
        val locked: Canvas? = try {
            if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
        } catch (e: Exception) { null }
        val canvas = locked ?: return
        try {
            canvas.drawColor(Color.rgb(10, 8, 9))
            paint.textSize = layout.textSize
            val cols = frame.cols
            val chars = frame.chars
            val colors = frame.colors
            for (y in 0 until frame.rows) {
                val base = layout.offY + y * layout.cellH + layout.baseline
                var x = 0
                while (x < cols) {
                    val i = y * cols + x
                    if (chars[i] == ' ') { x++; continue }
                    val c = colors[i] or 0xFF000000.toInt()
                    val q = c and 0xFFF0F0F0.toInt()
                    var e = x + 1
                    while (e < cols) {
                        val j = y * cols + e
                        if (chars[j] != ' ' && (colors[j] and 0xFFF0F0F0.toInt()) != q) break
                        e++
                    }
                    // trim trailing spaces of the run
                    var end = e
                    while (end > x && chars[y * cols + end - 1] == ' ') end--
                    paint.color = c
                    canvas.drawText(chars, i, end - x, layout.offX + x * layout.cellW, base, paint)
                    x = e
                }
            }
        } finally {
            try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
        }
    }
}

/** Grid geometry for the current surface and the shape vectors of the phone's font. */
class Layout(
    val cols: Int, val rows: Int, val cellW: Float, val cellH: Float, val textSize: Float,
    val baseline: Float, val offX: Float, val offY: Float, val coverage: (Char) -> FloatArray,
) {
    val pixelAspect get() = (cellW / 2f) / (cellH / 3f)

    companion object {
        fun make(w: Int, h: Int, colsWanted: Int, paint: Paint): Layout {
            val cols = colsWanted.coerceIn(24, 140)
            val cellW = w.toFloat() / cols
            paint.textSize = 100f
            val m = paint.measureText("M")
            val textSize = 100f * cellW / m
            paint.textSize = textSize
            val fm = paint.fontMetrics
            val cellH = (fm.descent - fm.ascent) * 0.92f
            val rows = (h / cellH).toInt().coerceAtLeast(10)
            val offY = (h - rows * cellH) / 2f
            val baseline = -fm.ascent * 0.92f
            // rasterise each glyph once to measure its 6-region coverage
            val bw = cellW.toInt().coerceAtLeast(4)
            val bh = cellH.toInt().coerceAtLeast(6)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(paint).apply { color = Color.WHITE }
            val px = IntArray(bw * bh)
            val cache = HashMap<Char, FloatArray>()
            val cov: (Char) -> FloatArray = { ch ->
                cache.getOrPut(ch) {
                    bmp.eraseColor(Color.BLACK)
                    c.drawText(ch.toString(), 0f, baseline, p)
                    bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
                    val out = FloatArray(6); val cnt = IntArray(6)
                    for (yy in 0 until bh) for (xx in 0 until bw) {
                        val r = (if (xx < bw / 2) 0 else 1) + 2 * min(2, yy * 3 / bh)
                        out[r] += (px[yy * bw + xx] and 0xFF) / 255f; cnt[r]++
                    }
                    for (k in 0 until 6) if (cnt[k] > 0) out[k] /= cnt[k]
                    out
                }
            }
            return Layout(cols, rows, cellW, cellH, textSize, baseline, 0f, offY, cov)
        }
    }
}
