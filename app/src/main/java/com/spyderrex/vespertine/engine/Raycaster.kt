package com.spyderrex.vespertine.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the raycaster needs to know about the world. */
interface RenderWorld {
    val width: Int
    val height: Int
    /** 0 = open, otherwise a wall style (see Walls). */
    fun wall(x: Int, y: Int): Int
    /** Floor style (see Floors). */
    fun floor(x: Int, y: Int): Int
}

object Walls {
    const val STONE = 1; const val WOOD = 2; const val RUIN = 3; const val CATHEDRAL = 4
    const val CLIFF = 5; const val BONE = 6; const val TOWER = 7; const val THORN = 8
    const val GATE = 9; const val WAX = 10; const val SALT = 11

    fun height(s: Int): Float = when (s) {
        TOWER -> 7f; CATHEDRAL -> 2.2f; CLIFF -> 1.7f; GATE -> 2.2f; WOOD -> 1.15f; else -> 1f
    }
}

object Floors {
    const val GRASS = 0; const val ASH = 1; const val MARSH = 2; const val PATH = 3; const val WATER = 4
    const val BONE = 5; const val SALT = 6; const val STONE = 7; const val WAX = 8; const val SEA = 9
}

/** A billboard in the world. kind values are defined in Sprites. */
class RSprite(
    var x: Float, var y: Float, var kind: Int, var seed: Int = 0,
    var scale: Float = 1f, var flash: Float = 0f, var lift: Float = 0f,
)

class Lighting {
    var day = 1f              // 0 night .. 1 day
    var dusk = 0f             // 0..1 red tint
    var lantern = 1.0f
    var fogDensity = 0.09f
    var ash = 0.3f            // falling ash amount
    var rain = 0f
    var dread = 0f            // 0..1 visual distortion
    var pulse = 0f            // bell toll darkness pulse 0..1
}

class Camera(var x: Float = 2.5f, var y: Float = 2.5f, var angle: Float = 0f, var bob: Float = 0f)

class Raycaster {
    private var zbuf = FloatArray(1)
    private val col = FloatArray(4)
    var fov = 1.15f           // radians
    /** sub-pixel width / height */
    var pixelAspect = 0.9f

    fun render(world: RenderWorld, cam: Camera, sprites: List<RSprite>, light: Lighting, t: Float, out: SubBuffer) {
        val w = out.w
        val h = out.h
        if (zbuf.size != w) zbuf = FloatArray(w)
        val dirX = cos(cam.angle)
        val dirY = sin(cam.angle)
        val planeLen = kotlin.math.tan(fov / 2)
        val planeX = -dirY * planeLen
        val planeY = dirX * planeLen
        // vertical scale: sub-pixels are roughly square, so use width-based projection
        val proj = (w / 2f) / planeLen
        val projY = proj * pixelAspect
        val horizon = h * 0.5f + cam.bob * h * 0.02f
        val eye = 0.5f                                    // eye height in wall units

        // ---- light & fog
        val day = light.day
        val night = 1f - day
        val fogR = 0.13f * day + 0.02f * night + 0.12f * light.dusk
        val fogG = 0.13f * day + 0.025f * night + 0.04f * light.dusk
        val fogB = 0.14f * day + 0.04f * night + 0.01f * light.dusk
        val fogD = light.fogDensity * (1f + night * 0.6f)
        val flick = 0.9f + 0.1f * sin(t * 13f) * sin(t * 7.3f + 1f)
        val ambient = (0.12f + 0.5f * day) * (1f - 0.7f * light.pulse)
        val lantern = light.lantern * flick

        fun shade(cr: Float, cg: Float, cb: Float, dist: Float, sideMul: Float, emissive: Float, x: Int, y: Int) {
            val lant = 1.1f * lantern / (1f + dist * dist * 0.22f)
            val lit = ambient * sideMul + lant + emissive
            val f = exp(-dist * fogD)
            var r = cr * lit * (1f + lant * 0.25f)
            var g = cg * lit * (1f + lant * 0.08f)
            var b = cb * lit * (1f - lant * 0.1f)
            r = r * f + fogR * (1 - f); g = g * f + fogG * (1 - f); b = b * f + fogB * (1 - f)
            out.set(x, y, r, g, b)
        }

        // ---- sky
        val ang0 = cam.angle
        for (y in 0 until min(h, horizon.toInt() + 1)) {
            val up = (horizon - y) / h                       // 0 at horizon
            for (x in 0 until w) {
                val a = ang0 + (x - w / 2f) / proj
                var r: Float; var g: Float; var b: Float
                // overcast dead sun by day, black-blue night, ember dusk
                r = 0.1f * day + 0.01f * night + light.dusk * (0.3f - up * 0.5f).coerceAtLeast(0f)
                g = 0.1f * day + 0.015f * night + light.dusk * (0.07f - up * 0.1f).coerceAtLeast(0f)
                b = 0.11f * day + 0.035f * night + light.dusk * 0.01f
                val cloud = Noise.fbm(a * 3f + t * 0.03f, up * 6f, 3, 5)
                val cl = (cloud - 0.45f).coerceAtLeast(0f) * 1.6f
                r += cl * (0.22f * day + 0.01f); g += cl * (0.21f * day + 0.01f); b += cl * (0.22f * day + 0.02f)
                // the pale sun-scar (day) or the moon (night) at a fixed bearing
                val bearing = wrapAngle(a - 0.8f)
                val dy = up - 0.28f
                val dd = sqrt(bearing * bearing * 2.2f + dy * dy * 5f)
                if (dd < 0.09f) {
                    val k = 1f - dd / 0.09f
                    r += k * (0.6f * night + 0.25f * day); g += k * (0.62f * night + 0.22f * day); b += k * (0.7f * night + 0.2f * day)
                } else if (dd < 0.2f) {
                    val k = (1f - (dd - 0.09f) / 0.11f) * 0.12f
                    r += k; g += k; b += k * 1.2f
                }
                // stars
                if (night > 0.3f && up > 0.05f) {
                    val sx = floor(a * 60f).toInt()
                    val sy = floor(up * 90f).toInt()
                    val s = Noise.hash(sx, sy, 99)
                    if (s > 0.985f) {
                        val tw = 0.5f + 0.5f * sin(t * 3f + s * 50f)
                        val k = night * tw * 0.9f
                        r += k; g += k; b += k
                    }
                }
                val pulse = 1f - 0.8f * light.pulse
                out.set(x, y, r * pulse, g * pulse, b * pulse)
            }
        }

        // ---- floor
        for (y in (horizon.toInt() + 1).coerceAtLeast(0) until h) {
            val p = y - horizon
            if (p <= 0.01f) continue
            val rowDist = eye * projY / p
            val rx0 = dirX - planeX
            val ry0 = dirY - planeY
            val stepX = rowDist * 2f * planeX / w
            val stepY = rowDist * 2f * planeY / w
            var fx = cam.x + rowDist * rx0
            var fy = cam.y + rowDist * ry0
            for (x in 0 until w) {
                floorColor(world, fx, fy, t, col)
                val emissive = col[3]
                shade(col[0] * 0.33f, col[1] * 0.33f, col[2] * 0.33f, rowDist, 0.8f, emissive, x, y)
                fx += stepX; fy += stepY
            }
        }

        // ---- walls (with tall walls visible behind short ones)
        for (x in 0 until w) {
            val camX = 2f * x / w - 1f
            val rdx = dirX + planeX * camX
            val rdy = dirY + planeY * camX
            var mapX = floor(cam.x).toInt()
            var mapY = floor(cam.y).toInt()
            val ddx = if (rdx == 0f) 1e30f else abs(1f / rdx)
            val ddy = if (rdy == 0f) 1e30f else abs(1f / rdy)
            val stepX: Int; val stepY: Int
            var sdx: Float; var sdy: Float
            if (rdx < 0) { stepX = -1; sdx = (cam.x - mapX) * ddx } else { stepX = 1; sdx = (mapX + 1f - cam.x) * ddx }
            if (rdy < 0) { stepY = -1; sdy = (cam.y - mapY) * ddy } else { stepY = 1; sdy = (mapY + 1f - cam.y) * ddy }
            var topClip = Int.MAX_VALUE
            var first = true
            zbuf[x] = 1e9f
            var steps = 0
            while (steps++ < 96) {
                val side: Int
                if (sdx < sdy) { sdx += ddx; mapX += stepX; side = 0 } else { sdy += ddy; mapY += stepY; side = 1 }
                if (mapX < 0 || mapY < 0 || mapX >= world.width || mapY >= world.height) break
                val style = world.wall(mapX, mapY)
                if (style == 0) continue
                val dist = if (side == 0) sdx - ddx else sdy - ddy
                if (dist < 0.02f) continue
                val hgt = Walls.height(style)
                val bottom = horizon + eye * projY / dist
                val top = horizon - (hgt - eye) * projY / dist
                val yTop = top.toInt().coerceAtLeast(0)
                val yBot = if (first) bottom.toInt().coerceAtMost(h - 1) else min(bottom.toInt(), topClip - 1).coerceAtMost(h - 1)
                if (!first && top.toInt() >= topClip) { if (dist > 60f) break; continue }
                var wallX = if (side == 0) cam.y + dist * rdy else cam.x + dist * rdx
                wallX -= floor(wallX)
                val span = bottom - top
                val sideMul = if (side == 1) 0.72f else 1f
                for (y in yTop..yBot) {
                    val v = (y - top) / span * hgt              // 0 at top, hgt at floor
                    wallColor(style, wallX, hgt - v, mapX, mapY, t, light.dread, col)
                    shade(col[0] * 1.7f, col[1] * 1.7f, col[2] * 1.7f, dist, sideMul, col[3], x, y)
                }
                if (first) zbuf[x] = dist
                first = false
                topClip = min(topClip, yTop)
                if (topClip <= 0 || hgt >= 6f) break
            }
        }

        // ---- sprites, far to near
        val order = sprites.sortedByDescending { (it.x - cam.x) * (it.x - cam.x) + (it.y - cam.y) * (it.y - cam.y) }
        val invDet = 1f / (planeX * dirY - dirX * planeY)
        for (s in order) {
            val sx = s.x - cam.x
            val sy = s.y - cam.y
            val tx = invDet * (dirY * sx - dirX * sy)
            val ty = invDet * (-planeY * sx + planeX * sy)
            if (ty < 0.15f || ty > 40f) continue
            val screenX = (w / 2f) * (1 + tx / ty)
            val size = Sprites.size(s.kind) * s.scale
            val sh = projY * size / ty
            val sw = proj * size * Sprites.aspect(s.kind) / ty
            val bottom = horizon + (eye - s.lift) * projY / ty
            val top = bottom - sh
            val x0 = max(0, (screenX - sw / 2).toInt())
            val x1 = min(w - 1, (screenX + sw / 2).toInt())
            val y0 = max(0, top.toInt())
            val y1 = min(h - 1, bottom.toInt())
            for (x in x0..x1) {
                if (ty >= zbuf[x]) continue
                val u = (x - (screenX - sw / 2)) / sw
                for (y in y0..y1) {
                    val v = (y - top) / sh
                    if (!Sprites.pixel(s.kind, u, v, s.seed, t, col)) continue
                    var r = col[0]; var g = col[1]; var b = col[2]
                    if (s.flash > 0f) { r += s.flash; g += s.flash; b += s.flash }
                    shade(r * 1.5f, g * 1.5f, b * 1.5f, ty, 0.95f, col[3], x, y)
                }
            }
        }

        // ---- weather in screen space
        if (light.ash > 0f || light.rain > 0f) {
            val n = ((light.ash + light.rain) * w * h / 140f).toInt()
            for (i in 0 until n) {
                val seed = i * 7919
                val px = Noise.hash1(seed) * w
                val speed = if (light.rain > 0f) 1.4f else 0.12f + Noise.hash1(seed + 1) * 0.12f
                val py = ((Noise.hash1(seed + 2) + t * speed) % 1f) * h
                val drift = if (light.rain > 0f) 0f else sin(t * 0.7f + seed) * 3f
                val xx = ((px + drift - cam.angle * proj * 0.4f) % w + w) % w
                if (light.rain > 0f) {
                    for (k in 0 until 3) out.add(xx.toInt(), py.toInt() + k, 0.12f, 0.14f, 0.18f)
                } else {
                    val k = 0.35f + 0.3f * day
                    out.add(xx.toInt(), py.toInt(), k, k * 0.95f, k * 0.9f)
                }
            }
        }

        // ---- dread: the world breathes and smears at the edges
        if (light.dread > 0.5f) {
            val amt = (light.dread - 0.5f) * 2f
            for (i in 0 until (amt * 60).toInt()) {
                val x = (Noise.hash(i, (t * 4).toInt(), 13) * w).toInt()
                val y = (Noise.hash(i, (t * 4).toInt(), 14) * h).toInt()
                out.add(x, y, 0.5f * amt, 0f, 0f)
            }
        }
    }

    private fun wrapAngle(a: Float): Float {
        var x = a
        while (x > PI) x -= (2 * PI).toFloat()
        while (x < -PI) x += (2 * PI).toFloat()
        return x
    }

    // ------------------------------------------------------------ textures
    private fun floorColor(world: RenderWorld, fx: Float, fy: Float, t: Float, c: FloatArray) {
        val mx = floor(fx).toInt()
        val my = floor(fy).toInt()
        val style = if (mx < 0 || my < 0 || mx >= world.width || my >= world.height) Floors.SEA else world.floor(mx, my)
        val n = Noise.value(fx * 3f, fy * 3f, style)
        c[3] = 0f
        when (style) {
            Floors.GRASS -> {
                val sway = sin(t * 1.5f + fx * 2f + fy) * 0.15f
                val blades = Noise.hash(floor(fx * 9 + sway).toInt(), floor(fy * 9).toInt(), 1)
                val k = 0.25f + n * 0.25f + (if (blades > 0.8f) 0.25f else 0f)
                c[0] = 0.42f * k; c[1] = 0.46f * k; c[2] = 0.25f * k
            }
            Floors.ASH -> {
                val k = 0.35f + n * 0.3f
                c[0] = 0.5f * k; c[1] = 0.47f * k; c[2] = 0.45f * k
                if (Noise.hash(floor(fx * 6).toInt(), floor(fy * 6).toInt(), 4) > 0.97f) { c[0] += 0.5f; c[1] += 0.12f; c[3] = 0.4f * (0.6f + 0.4f * sin(t * 4 + fx)) }
            }
            Floors.MARSH -> {
                val k = 0.22f + n * 0.25f
                c[0] = 0.28f * k; c[1] = 0.33f * k; c[2] = 0.26f * k
                val pool = Noise.value(fx * 0.9f, fy * 0.9f, 8)
                if (pool > 0.62f) {
                    val rip = 0.5f + 0.5f * sin((fx + fy) * 6f + t * 2f)
                    c[0] = 0.08f + rip * 0.06f; c[1] = 0.1f + rip * 0.07f; c[2] = 0.11f + rip * 0.09f
                }
            }
            Floors.PATH -> {
                val bx = fx * 2.5f; val by = fy * 2.5f
                val edge = min(abs(bx - floor(bx) - 0.5f), abs(by + floor(bx) * 0.5f - floor(by + floor(bx) * 0.5f) - 0.5f))
                val k = if (edge > 0.42f) 0.15f else 0.38f + n * 0.15f
                c[0] = 0.5f * k; c[1] = 0.46f * k; c[2] = 0.4f * k
            }
            Floors.WATER, Floors.SEA -> {
                val deep = if (style == Floors.SEA) 0.6f else 1f
                val rip = 0.5f + 0.5f * sin(fx * 4f + t * 1.7f) * cos(fy * 3.5f - t * 1.3f)
                val k = (0.1f + rip * 0.12f) * deep
                c[0] = k * 0.55f; c[1] = k * 0.75f; c[2] = k * 1.1f
                if (rip > 0.93f) { c[0] += 0.2f; c[1] += 0.22f; c[2] += 0.26f }
            }
            Floors.BONE -> {
                val k = 0.3f + n * 0.2f
                c[0] = 0.62f * k; c[1] = 0.58f * k; c[2] = 0.48f * k
                val h = Noise.hash(floor(fx * 4).toInt(), floor(fy * 4).toInt(), 7)
                if (h > 0.86f) { c[0] += 0.3f; c[1] += 0.28f; c[2] += 0.22f }
            }
            Floors.SALT -> {
                val crack = abs(Noise.value(fx * 2f, fy * 2f, 9) - 0.5f)
                val k = if (crack < 0.03f) 0.2f else 0.55f + n * 0.2f
                c[0] = 0.75f * k; c[1] = 0.76f * k; c[2] = 0.78f * k
            }
            Floors.STONE -> {
                val gx = fx - floor(fx); val gy = fy - floor(fy)
                val k = if (gx < 0.05f || gy < 0.05f) 0.12f else 0.32f + n * 0.12f
                c[0] = 0.42f * k; c[1] = 0.41f * k; c[2] = 0.43f * k
            }
            Floors.WAX -> {
                val k = 0.4f + n * 0.3f
                c[0] = 0.75f * k; c[1] = 0.62f * k; c[2] = 0.4f * k
            }
            else -> { c[0] = 0.2f; c[1] = 0.2f; c[2] = 0.2f }
        }
    }

    private fun wallColor(style: Int, u: Float, v: Float, mx: Int, my: Int, t: Float, dread: Float, c: FloatArray) {
        // v: 0 at floor upward
        c[3] = 0f
        val n = Noise.value(u * 6f + mx * 13, v * 6f + my * 7, style)
        when (style) {
            Walls.STONE, Walls.RUIN -> {
                val row = floor(v * 4f).toInt()
                val bu = u * 2f + (if (row % 2 == 0) 0.5f else 0f)
                val mortar = (v * 4f - floor(v * 4f)) < 0.08f || (bu - floor(bu)) < 0.05f
                var k = if (mortar) 0.12f else 0.42f + n * 0.2f
                if (style == Walls.RUIN) {
                    val moss = Noise.value(u * 4f + mx, v * 3f, 11)
                    if (moss > 0.6f && v < 0.6f) { c[0] = 0.22f * k * 1.5f; c[1] = 0.35f * k * 1.5f; c[2] = 0.18f * k * 1.5f; return }
                    if (v > 0.75f && Noise.hash(floor(u * 8).toInt() + mx * 3, my, 2) > 0.5f) k *= 0.15f
                }
                c[0] = 0.5f * k; c[1] = 0.48f * k; c[2] = 0.46f * k
            }
            Walls.WOOD -> {
                val plank = u * 5f - floor(u * 5f)
                val k = if (plank < 0.08f) 0.1f else 0.3f + n * 0.25f
                c[0] = 0.5f * k; c[1] = 0.34f * k; c[2] = 0.2f * k
                // a lit window
                val wu = abs(u - 0.5f); val wv = abs(v - 0.62f)
                if (wu < 0.14f && wv < 0.14f) {
                    val bar = abs(u - 0.5f) < 0.015f || abs(v - 0.62f) < 0.015f
                    if (!bar && Noise.hash(mx, my, 3) > 0.35f) {
                        val f = 0.8f + 0.2f * sin(t * 5 + mx)
                        c[0] = 0.9f * f; c[1] = 0.55f * f; c[2] = 0.2f * f; c[3] = 0.6f * f
                    }
                }
            }
            Walls.CATHEDRAL -> {
                val k = 0.22f + n * 0.12f
                c[0] = 0.3f * k; c[1] = 0.3f * k; c[2] = 0.36f * k
                // gothic window: pointed arch with stained glass glow
                val wu = abs(u - 0.5f)
                val arch = 1.2f + (0.18f - wu) * 2.5f
                if (wu < 0.18f && v > 0.5f && v < arch) {
                    val leaded = (floor((u + v) * 9).toInt() + floor((u - v) * 9).toInt()) % 2 == 0
                    val hue = Noise.hash(floor(u * 9).toInt(), floor(v * 9).toInt(), mx)
                    val k2 = if (leaded) 0.4f else 0.75f
                    c[0] = (0.6f + hue * 0.4f) * k2; c[1] = 0.12f * k2; c[2] = (0.3f + (1 - hue) * 0.5f) * k2; c[3] = 0.35f
                }
            }
            Walls.CLIFF -> {
                val strata = sin(v * 9f + Noise.value(u * 3f + mx, v, 4) * 4f)
                val k = 0.28f + n * 0.2f + strata * 0.06f
                c[0] = 0.4f * k; c[1] = 0.37f * k; c[2] = 0.34f * k
            }
            Walls.BONE -> {
                // stacked skulls: rows of circles with eye sockets
                val su = u * 3f - floor(u * 3f); val sv = v * 3f - floor(v * 3f)
                val dx = su - 0.5f; val dy = sv - 0.5f
                val inSkull = dx * dx + dy * dy < 0.18f
                val eye = (abs(abs(dx) - 0.15f) < 0.07f && abs(dy + 0.02f) < 0.07f)
                val k = if (!inSkull) 0.1f else if (eye) 0.05f else 0.55f + n * 0.2f
                c[0] = 0.7f * k; c[1] = 0.65f * k; c[2] = 0.52f * k
            }
            Walls.TOWER -> {
                val k = 0.13f + n * 0.08f
                c[0] = 0.22f * k; c[1] = 0.2f * k; c[2] = 0.25f * k
                // veins of pale light crawling upward
                val vein = abs(Noise.value(u * 5f + mx * 3, v * 0.7f - t * 0.05f, 21) - 0.5f)
                if (vein < 0.02f) { c[0] = 0.6f; c[1] = 0.55f; c[2] = 0.75f; c[3] = 0.5f }
                // the bell-chamber openings near the top
                if (v > 5.6f && v < 6.6f && abs(u - 0.5f) < 0.22f) { c[0] = 0.02f; c[1] = 0.02f; c[2] = 0.03f }
            }
            Walls.THORN -> {
                val k = 0.15f + Noise.value(u * 14f, v * 14f, 31) * 0.3f
                c[0] = 0.3f * k; c[1] = 0.22f * k; c[2] = 0.2f * k
            }
            Walls.GATE -> {
                val bars = (u * 8f - floor(u * 8f)) < 0.25f
                val k = if (bars) 0.4f else 0.06f
                c[0] = 0.35f * k; c[1] = 0.33f * k; c[2] = 0.38f * k
                if (abs(v - 1.6f) < 0.12f && abs(u - 0.5f) < 0.12f) { c[0] = 0.8f; c[1] = 0.7f; c[2] = 0.4f; c[3] = 0.6f }
            }
            Walls.WAX -> {
                val drip = Noise.value(u * 7f + mx * 5, 0f, 41)
                val k = 0.45f + n * 0.25f - (if (v < drip * 0.6f) 0.15f else 0f)
                c[0] = 0.8f * k; c[1] = 0.68f * k; c[2] = 0.48f * k
                if (v > 0.92f && abs(u - 0.5f) < 0.05f) {
                    val f = 0.7f + 0.3f * sin(t * 9 + mx * 2)
                    c[0] = 1f * f; c[1] = 0.6f * f; c[2] = 0.2f * f; c[3] = 0.8f
                }
            }
            Walls.SALT -> {
                val k = 0.5f + n * 0.3f
                c[0] = 0.78f * k; c[1] = 0.8f * k; c[2] = 0.82f * k
            }
            else -> { c[0] = 0.3f; c[1] = 0.3f; c[2] = 0.3f }
        }
        if (dread > 0.7f) {
            val breathe = sin(t * 2f + v * 3f + u * 2f) * (dread - 0.7f)
            c[0] += breathe * 0.4f
        }
    }
}

fun angleTo(fromX: Float, fromY: Float, toX: Float, toY: Float) = atan2(toY - fromY, toX - fromX)
