package ru.musixai.app.core.designsystem.motion

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** What falls. */
enum class Falling { None, Rain, Snow }

/** Where the weather lands: a capsule (the assistant's field), dp from the layer's corner. */
data class WeatherBar(val x: Float, val y: Float, val w: Float, val h: Float)

/** What the falling things go round (the orb): its centre and radius, dp. */
data class WeatherBall(val x: Float, val y: Float, val r: Float)

/**
 * Rain and snow as bodies (the assistant's mock, 2026-12-30; `design/reference/android-assistant`).
 * One rule above all, the owner's: nothing appears or disappears in sight. A flake leaves by lying down
 * on the bar, by leaving the layer, or by thinning out in the warm zone under the bar.
 *
 * - **Rain** breaks on the bar: the crown flies along the surface's normal, falls, bounces once more; the
 *   rest gathers in beads that run to the round ends and drip.
 * - **Snow** falls in one shared wind and lies on the bar as a height field (1 dp cells) that cannot be
 *   steeper than the angle of repose, so on the round ends it thins out and slides off. The deeper it is,
 *   the faster it packs: it cannot outgrow [deep].
 * - **Loose** snow that left the bar keeps the speed it had, is braked by the air to its falling speed and
 *   may land again.
 * - **The finger** pushes snow along like a small plough, throws what will not stay ahead of it, and drags
 *   the air with the falling flakes.
 *
 * Units are dp and seconds. No Compose here: the page sets where things are, [step] moves them, the layer
 * (`WeatherLayer`) draws what it finds.
 */
class WeatherEngine(private val random: Random = Random.Default) {
    internal class Fall(
        val rain: Boolean, var x: Float, var y: Float, val z: Float, val v: Float, val l: Float, val r: Float,
        val ph: Float, val fl: Float, var a: Float, val sp: Float, val k: Int, var vx: Float = 0f, var vy: Float = 0f,
    )
    internal class Bit(
        var x: Float, var y: Float, var vx: Float, var vy: Float, var r: Float, val m: Float, val snow: Boolean, var n: Int = 0,
    )
    internal class Ring(val x: Float, val y: Float, val nx: Float, val ny: Float, val z: Float, var t: Float = 0f)
    internal class Bead(var u: Float, var m: Float, var v: Float = 0f, var on: Boolean = false)
    internal class Drip(val x: Float, var y: Float, var v: Float, val r: Float)
    private class Puff(val x: Float, val y: Float, val vx: Float, val vy: Float, var t: Float = 0f)
    private class Finger(var x: Float, var y: Float, var px: Float, var py: Float, var at: Long, var vx: Float = 0f, var vy: Float = 0f)

    var kind = Falling.None
    var bar: WeatherBar? = null
    var ball: WeatherBall? = null
    /** 1 the weather is on the page, 0 it has thinned out (the page is scrolled away from it). */
    var on = 1f
    /** How deep the snow may lie, dp. */
    var deep = 9f
    var width = 0f
    var height = 0f

    internal val fall = ArrayList<Fall>()
    internal val bits = ArrayList<Bit>()
    internal val rings = ArrayList<Ring>()
    internal val beads = ArrayList<Bead>()
    internal val drips = ArrayList<Drip>()
    private val puffs = ArrayList<Puff>()

    /** The lying snow, one cell a dp: its depth, the bar's own top under it, its grain. */
    internal var depth = FloatArray(0)
    internal var ground = FloatArray(0)
    internal var grain = FloatArray(0)

    private var t = 0f
    private var lit = false
    private var owed = 0f
    private var lastY = Float.NaN
    private var barV = 0f
    private var bank = 0f
    private var offL = 0f
    private var offR = 0f
    private var finger: Finger? = null
    // what the last call to top() and air() found (no pair is made a thousand times a frame)
    private var topY = 0f
    private var topNx = 0f
    private var topNy = -1f
    private var airX = 0f
    private var airY = 0f

    /** How much snow the finger moved in the last step, dp²: the page answers with a tick now and then. */
    var pushed = 0f
        private set

    private fun rnd() = random.nextFloat()

    private fun noise(x: Float): Float {
        val i = floor(x)
        val f = x - i
        fun h(n: Float): Float { val s = sin(n * 127.1 + 11.7) * 43758.5453; return ((s - floor(s)) * 2 - 1).toFloat() }
        val a = h(i)
        return a + (h(i + 1) - a) * f * f * (3 - 2 * f)
    }

    /** The bare top of the bar at [x] with its normal, into [topY], [topNx], [topNy]; false beside it. */
    private fun top(x: Float): Boolean {
        val b = bar ?: return false
        if (x <= b.x || x >= b.x + b.w) return false
        val r = b.h / 2
        val c = if (x < b.x + r) b.x + r else if (x > b.x + b.w - r) b.x + b.w - r else Float.NaN
        if (c.isNaN()) { topY = b.y; topNx = 0f; topNy = -1f; return true }
        val k = (x - c) / r
        val q = sqrt(1 - k * k)
        topY = b.y + r - q * r; topNx = k; topNy = -q
        return true
    }

    private fun cell(x: Float): Int = floor(x - (bar?.x ?: 0f)).toInt().coerceIn(0, max(0, depth.size - 1))

    /** How deep the snow lies at [x], dp. */
    fun snowAt(x: Float): Float = if (depth.isEmpty() || bar == null) 0f else depth[cell(x)]

    private fun born(rain: Boolean, first: Boolean): Fall {
        val z = rnd()
        val y = if (first) rnd() * (bar?.y ?: 300f) else -14f - rnd() * (if (rain) 260f else 60f)
        return if (rain) Fall(true, -40 + rnd() * (width + 50), y, z, 520 + 420 * z, 9 + 13 * z, 0f, 0f, 0f, 0f, 0f, 0)
        else Fall(false, -30 + rnd() * (width + 60), y, z, 0f, 0f, 0.75f + 1.75f * z * z, rnd() * 9, 1 + rnd() * 1.6f,
            rnd() * 6, (rnd() - .5f) * 1.4f, (rnd() * 3).toInt().coerceAtMost(2), 0f, 30 + 30 * z)
    }

    private fun splash(x: Float, y: Float, nx: Float, ny: Float, z: Float) {
        rings.add(Ring(x, y, nx, ny, z))
        val n = 2 + (rnd() * 2.4f).toInt() + (if (z > .8f) 1 else 0)
        val at = atan2(ny, nx)
        repeat(n) {
            val a = at + (if (rnd() < .5f) -1 else 1) * (.3f + rnd() * .85f)
            val v = (70 + rnd() * 120) * (.6f + .6f * z)
            bits.add(Bit(x, y - .8f, cos(a) * v, sin(a) * v, .5f + rnd() * .75f, 0f, snow = false))
        }
        if (rnd() < .34f) bead(x, .15f + rnd() * z * 1.5f)
    }

    private fun bead(x: Float, m: Float) {
        val b = bar ?: return
        val u = x - b.x
        for (q in beads) if (abs(q.u - u) < 5 + sqrt(q.m) * 2.6f) { q.m += m; return }
        if (beads.size <= 20) beads.add(Bead(u, m))
    }

    // ── the lying snow ──────────────────────────────────────────────────

    private fun field(n: Int) {
        val r = (bar ?: return).h / 2
        depth = FloatArray(n); ground = FloatArray(n); grain = FloatArray(n)
        for (i in 0 until n) {
            val x = i + .5f
            val c = if (x < r) r - x else if (x > n - r) x - (n - r) else 0f
            ground[i] = r - sqrt(max(0f, r * r - c * c))
            grain[i] = noise(i * .37f) * .5f + noise(i * 1.3f + 40) * .5f
            // it has been snowing for a while already: the page never opens on a bare bar
            if (kind == Falling.Snow && ground[i] < 5) depth[i] = max(0f, 2.6f + noise(i * .031f + 7) * 1.5f) * (1 - ground[i] / 5)
        }
    }

    private fun lay(u: Float, m: Float, r: Float) {
        val w = ceil(r * 2 + 2).toInt()
        var s = 0f
        for (j in -w..w) s += exp(-(j * j) / (w * w * .34f))
        val c = u.roundToInt()
        for (j in -w..w) depth[(c + j).coerceIn(0, depth.size - 1)] += m * exp(-(j * j) / (w * w * .34f)) / s
    }

    private fun loose(x: Float, y: Float, vx: Float, vy: Float, m: Float) {
        if (bits.size < MAX_BITS) bits.add(Bit(x, y, vx, vy, sqrt(m / 3.1f).coerceIn(.6f, 2f), m, snow = true))
    }

    private fun settle(dt: Float) {
        val h = depth
        val b = ground
        val n = h.size
        if (n < 12) return
        for (p in 0 until 4) for (q in 0 until n - 1) {
            val i = if (p and 1 == 1) n - 2 - q else q
            val d = (h[i] - b[i]) - (h[i + 1] - b[i + 1])
            if (d > REPOSE) { val m = min(h[i], (d - REPOSE) * .5f); h[i] -= m; h[i + 1] += m }
            else if (d < -REPOSE) { val m = min(h[i + 1], (-d - REPOSE) * .5f); h[i + 1] -= m; h[i] += m }
        }
        for (i in 0 until 3) { offL += h[i]; offR += h[n - 1 - i]; h[i] = 0f; h[n - 1 - i] = 0f }
        val cold = kind == Falling.Snow
        for (i in 0 until n) {
            val x = h[i]
            if (x <= 0) continue
            val q = x / deep
            h[i] = max(0f, x - ((if (cold) .012f * x + .42f * q * q * q else .5f * x + .35f) + max(0f, x - deep) * 1.6f) * dt)
        }
        // what slid off the round ends falls as lumps
        val bar = bar ?: return
        val r = bar.h / 2
        var c = 0
        while (offL > LUMP && c++ < 4) { offL -= LUMP; loose(bar.x + 2 - rnd() * 1.5f, bar.y + r * (.5f + rnd() * .3f), -(6 + rnd() * 12), 14 + rnd() * 20, LUMP) }
        c = 0
        while (offR > LUMP && c++ < 4) { offR -= LUMP; loose(bar.x + bar.w - 2 + rnd() * 1.5f, bar.y + r * (.5f + rnd() * .3f), 6 + rnd() * 12, 14 + rnd() * 20, LUMP) }
    }

    /** The bar was pulled from under the snow: a part of it stays in the air with the speed it had. */
    private fun leap(v0: Float, dv: Float) {
        val part = ((dv - 60) / 700).coerceIn(0f, 1f) * .5f
        val bar = bar ?: return
        var i = 10
        while (i < depth.size - 10) {
            val h = depth[i]
            if (h >= .9f && rnd() <= part) {
                val m = h * (.35f + rnd() * .4f)
                depth[i] -= m
                depth[i + 1] = max(0f, depth[i + 1] - m * .5f)
                loose(bar.x + i, bar.y - h, (rnd() - .5f) * 40, v0.coerceIn(-520f, 420f) * (.25f + rnd() * .75f) + (rnd() - .7f) * 60, m * 1.5f)
            }
            i += 2
        }
    }

    // ── the finger ──────────────────────────────────────────────────────

    /** The finger at ([x], [y]) at [nowMs]; the first call after [lift] puts it down. */
    fun touch(x: Float, y: Float, nowMs: Long) {
        val f = finger
        if (f == null) { finger = Finger(x, y, x, y, nowMs); return }
        val dt = max(4L, nowMs - f.at) / 1000f
        f.vx += ((x - f.x) / dt - f.vx) * .6f
        f.vy += ((y - f.y) / dt - f.vy) * .6f
        f.x = x; f.y = y; f.at = nowMs
    }

    fun lift() { finger = null }

    /** A tap on the pile at [x] kicks it up. */
    fun poke(x: Float) {
        val bar = bar ?: return
        if (depth.isEmpty()) return
        val c = x - bar.x
        val reach = 19f
        for (i in max(4, ceil(c - reach).toInt()) until min(depth.size - 4, ceil(c + reach).toInt())) {
            val k = (i - c) / reach
            val q = 1 - k * k
            val m = depth[i] * q * .85f
            if (m < .1f) continue
            depth[i] -= m
            bank += m
            if (bank > 2.4f) {
                val w = bank
                bank = 0f
                loose(bar.x + i, bar.y - depth[i] - 1, k * (70 + rnd() * 60) + (rnd() - .5f) * 24, -(70 + 110 * q) * (.6f + rnd() * .6f), w)
            }
        }
    }

    private fun brush(nowMs: Long) {
        pushed = 0f
        val f = finger ?: return
        val b = bar
        if (nowMs - f.at > 60) { f.vx *= .6f; f.vy *= .6f }
        if (hypot(f.vx, f.vy) > 90) {
            val last = puffs.lastOrNull()
            if (last == null || hypot(last.x - f.x, last.y - f.y) > 16) {
                puffs.add(Puff(f.x, f.y, f.vx.coerceIn(-1100f, 1100f) * .34f, f.vy.coerceIn(-1100f, 1100f) * .24f))
                if (puffs.size > 26) puffs.removeAt(0)
            }
        }
        if (b == null || depth.isEmpty()) { f.px = f.x; f.py = f.y; return }
        val reach = 23f
        val dx0 = f.x - f.px
        val steps = min(40, max(1, ceil(abs(dx0) / 6).toInt()))
        val dir = if (f.vx < 0) -1f else 1f
        val fast = (abs(f.vx) / 900).coerceIn(0f, 1f)
        var moved = 0f
        if (abs(dx0) > .4f) for (s in 1..steps) {
            val x = f.px + dx0 * s / steps
            val y = f.py + (f.y - f.py) * s / steps
            val c = x - b.x
            for (i in max(3, ceil(c - reach).toInt()) until min(depth.size - 3, ceil(c + reach).toInt())) {
                val h = depth[i]
                if (h < .15f) continue
                val dx = i - c
                val r = sqrt(max(0f, reach * reach - dx * dx))
                val surf = b.y + ground[i] - h
                if (y + r < surf || y - r > surf + h + 10) continue
                val cut = min(h, y + r - surf) * .5f
                if (cut <= .02f) continue
                depth[i] -= cut
                moved += cut
                val keep = cut * (.62f - .42f * fast)
                val to = (i + dir * (reach * .55f + rnd() * 7)).roundToInt()
                if (to > 3 && to < depth.size - 4 && depth[to] < deep * 1.7f) depth[to] += keep else bank += keep
                bank += cut - keep
                if (bank > 2.2f && bits.size < MAX_BITS) {
                    val m = bank
                    bank = 0f
                    loose(b.x + i + dir * 4, surf - 1, f.vx.coerceIn(-900f, 900f) * (.35f + rnd() * .4f) + (rnd() - .5f) * 40,
                        -(24 + abs(f.vx) * .14f) * (.4f + rnd()) + f.vy.coerceIn(-500f, 200f) * .3f, m)
                }
            }
            for (q in beads) if (abs(q.u - c) < reach && abs(y - b.y) < reach + 8) { q.v += (f.vx.coerceIn(-700f, 700f) - q.v) * .4f; q.on = true }
        }
        pushed = moved
        f.px = f.x; f.py = f.y
    }

    /** What the air does at a point: the shared wind and what the finger stirred up, into [airX], [airY]. */
    private fun air(x: Float, y: Float) {
        var vx = 15 * noise(y * .006f + t * .16f) + 11 * noise(x * .009f - t * .23f + 50)
        var vy = 0f
        for (p in puffs) {
            val dx = x - p.x
            val dy = y - p.y
            val r = 34 + p.t * 60
            val q = (dx * dx + dy * dy) / (r * r)
            if (q < 4) {
                val k = exp(-q * 1.3f) * (1 - p.t / .9f)
                vx += (p.vx - dy * p.vx * .004f) * k
                vy += (p.vy + dx * p.vx * .004f) * k
            }
        }
        airX = vx; airY = vy
    }

    // ── one step ────────────────────────────────────────────────────────

    /** Advances everything by [dtRaw] seconds. */
    fun step(dtRaw: Float, nowMs: Long) {
        if (width <= 0f) return
        val dt = min(dtRaw, .04f)
        t += dt
        val b = bar
        val snowing = kind == Falling.Snow
        val raining = kind == Falling.Rain
        if (b != null && depth.size != b.w.roundToInt()) field(b.w.roundToInt())
        val need = if (on > .02f && kind != Falling.None) (width * .27f).roundToInt() else 0
        // it starts — or comes back from full transparency — already falling everywhere, never as a front from the top
        if (need == 0) lit = false
        else {
            val mine = fall.count { it.rain == raining }
            if (!lit) { lit = true; for (i in mine until need) fall.add(born(raining, true)) }
            else if (mine < need) { owed += need / 5f * dt; while (owed >= 1) { owed--; fall.add(born(raining, false)) } }
        }
        if (b != null) {
            if (lastY.isNaN()) barV = 0f
            else {
                val v = (b.y - lastY) / dt
                val dv = v - barV
                if (dv > 90 && depth.isNotEmpty()) leap(barV, dv)
                barV = v
            }
            lastY = b.y
        }
        puffs.removeAll { p -> p.t += dt; p.t > .9f }
        brush(nowMs)
        stepFall(dt, raining, snowing, need)
        stepBits(dt)
        rings.removeAll { q -> q.t += dt; q.t > RING_S }
        if (b != null) { stepBeads(dt, raining); settle(dt) }
        val floor = height + 30
        drips.removeAll { q -> q.v += 1500 * dt; q.y += q.v * dt; q.y > floor }
    }

    private fun stepFall(dt: Float, raining: Boolean, snowing: Boolean, need: Int) {
        val b = bar
        val o = ball
        val wind = 62 + 34 * noise(t * .22f)
        val floor = height + 30
        var i = fall.size - 1
        while (i >= 0) {
            val p = fall[i]
            var gone = false
            if (p.rain) {
                val y0 = p.y
                p.y += p.v * dt
                p.x += wind * (.5f + .6f * p.z) * dt
                if (o != null && p.z > .55f && y0 < o.y) {
                    val dx = p.x - o.x
                    if (abs(dx) < o.r) {
                        val ys = o.y - sqrt(o.r * o.r - dx * dx)
                        if (y0 < ys && p.y >= ys) { if (rnd() < .6f) splash(p.x, ys, dx / o.r, (ys - o.y) / o.r, p.z * .6f); gone = true }
                    }
                }
                if (!gone && b != null && p.z > .34f && top(p.x) && y0 <= topY + 2 && p.y >= topY) {
                    if (snowAt(p.x) > .6f) depth[cell(p.x)] *= .4f else splash(p.x, topY, topNx, topNy, p.z)
                    gone = true
                }
            } else {
                air(p.x, p.y)
                val k = 2.6f + (if (puffs.isNotEmpty()) 3 else 0)
                var ax = airX * (.5f + .7f * p.z) + cos(p.ph + t * p.fl) * (12 - 5 * p.z)
                var ay = airY + 23 + 41 * p.z + sin(p.ph * 2 + t * p.fl * 1.7f) * 6
                if (o != null) {
                    val dx = p.x - o.x
                    val dy = p.y - o.y
                    val q = hypot(dx, dy).coerceAtLeast(1f)
                    val r = o.r * 1.32f
                    if (q < r) { val j = (1 - q / r) * 95; ax += dx / q * j; ay += dy / q * j * .45f }
                }
                p.vx += (ax - p.vx) * min(1f, dt * k)
                p.vy += (ay - p.vy) * min(1f, dt * k)
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.a += p.sp * dt
                if (b != null && p.z > .3f && p.vy > 0 && top(p.x)) {
                    val ys = topY - snowAt(p.x)
                    if (p.y >= ys && p.y < topY + 9 && topNy < -.5f) { lay(p.x - b.x, 3 * p.r * p.r, p.r); gone = true }
                }
            }
            if (p.y > floor || p.x > width + 70 || p.x < -70 || p.y < -400) gone = true
            if (gone) {
                val keep = (if (p.rain) raining else snowing) && need > 0 && fall.size <= need
                if (keep) fall[i] = born(p.rain, false) else fall.removeAt(i)
            }
            i--
        }
    }

    private fun stepBits(dt: Float) {
        val b = bar
        val low = if (b != null) b.y + b.h else 330f
        val floor = height + 30
        var i = bits.size - 1
        while (i >= 0) {
            val q = bits[i]
            val y0 = q.y
            var gone = false
            if (q.snow) {  // the air brakes it to its falling speed: 46–78 dp/s
                air(q.x, q.y)
                val vt = 38 + 20 * q.r
                val k = 2.3f / (.55f + q.r * .5f)
                q.vx += (airX * .8f - q.vx) * min(1f, k * dt)
                q.vy += (if (q.vy < vt) G * .55f * (1 - q.vy / vt) * (if (q.vy < 0) .7f else 1f) else (vt - q.vy) * k * 1.6f) * dt + airY * dt * 1.4f
                q.x += q.vx * dt
                q.y += q.vy * dt
                if (b != null && q.vy > 0 && top(q.x) && topNy < -.45f) {
                    val ys = topY - snowAt(q.x)
                    if (y0 <= ys + max(3f, -barV * dt + 3) && q.y >= ys) { lay(q.x - b.x, q.m, q.r); gone = true }
                }
                if (!gone && q.y > low) { q.r -= dt * 1.1f * ((q.y - low) / 60).coerceIn(0f, 1f); if (q.r <= .12f) gone = true }
            } else {
                q.vy += 820 * dt
                q.x += q.vx * dt
                q.y += q.vy * dt
                if (b != null && q.vy > 0 && top(q.x) && y0 <= topY + 1.5f && q.y >= topY) {
                    val vn = q.vx * topNx + q.vy * topNy
                    if (q.n++ < 1 && -vn > 46) { q.vx = (q.vx - 1.34f * vn * topNx) * .7f; q.vy -= 1.34f * vn * topNy; q.y = topY - .5f }
                    else { bead(q.x, q.r * .7f); gone = true }
                }
            }
            if (gone || q.y > floor || q.x < -60 || q.x > width + 60) bits.removeAt(i)
            i--
        }
    }

    private fun stepBeads(dt: Float, raining: Boolean) {
        val b = bar ?: return
        val r = b.h / 2
        val n = b.w
        var i = beads.size - 1
        while (i >= 0) {
            val q = beads[i]
            q.m -= (if (raining) .03f else .5f) * dt
            if (q.m <= .05f) { beads.removeAt(i); i--; continue }
            val k = if (q.u < r) -(r - q.u) / r else if (q.u > n - r) (q.u - n + r) / r else 0f
            var a = k * 760
            if (k == 0f) { if (q.m > 6.5f) q.on = true; a = if (q.on) (if (q.u > n / 2) 60f else -60f) else 0f }
            else if (abs(k) < .12f && q.m < 5) a = 0f
            q.v += (a - q.v * 7) * dt
            q.u += q.v * dt
            if (q.u < 1.4f || q.u > n - 1.4f) {
                drips.add(Drip(b.x + q.u.coerceIn(0f, n), b.y + r, 24f, min(2.3f, .8f + sqrt(q.m) * .36f)))
                beads.removeAt(i); i--; continue
            }
            for (j in 0 until i) {
                val w = beads[j]
                if (abs(w.u - q.u) < (sqrt(w.m) + sqrt(q.m)) * .9f) { w.m += q.m; w.v = (w.v + q.v) / 2; w.on = w.on || q.on; beads.removeAt(i); break }
            }
            i--
        }
    }

    /** The page was laid out anew or another page stood over it: the bar's next place is not a jolt. */
    fun forgetBar() { lastY = Float.NaN }

    /** Everything that falls and lies is gone at once: only for a picture that is drawn anew. */
    internal fun reset() { fall.clear(); bits.clear(); rings.clear(); beads.clear(); drips.clear(); depth = FloatArray(0); lit = false }

    /** Nothing moves and nothing will: the layer may stop asking for frames. */
    val still: Boolean
        get() = (kind == Falling.None || on <= .02f) && fall.isEmpty() && bits.isEmpty() && drips.isEmpty() && rings.isEmpty() &&
            puffs.isEmpty() && finger == null &&
            (kind != Falling.None || (depth.none { it > .02f } && beads.isEmpty()))

    internal companion object {
        const val G = 620f
        const val REPOSE = .73f
        const val LUMP = 3.4f
        const val MAX_BITS = 420
        const val RING_S = .19f
    }
}
