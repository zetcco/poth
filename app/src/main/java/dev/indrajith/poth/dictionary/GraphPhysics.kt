package dev.indrajith.poth.dictionary

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * The graph moving: [EntryGraph]'s forces, run a [step] a frame from its settled layout. An
 * entry held and dragged pulls the ones it links with after it; let go, they settle again. Entries
 * that link nowhere feel no forces, so they stay in their ring, or where they are put. Points can
 * be hidden and brought back one by one, each next to one it links with, the rest making room.
 * Plain Kotlin: the screen calls [step] each frame while the graph is [moving], and draws [point]s.
 */
class GraphPhysics(layout: EntryGraph.Layout, heat: Double = OPEN_HEAT) {
    private val ids = layout.points.keys.sorted()
    private val index = ids.withIndex().associate { (i, id) -> id to i }
    private val n = ids.size
    private val x = DoubleArray(n) { layout.points.getValue(ids[it]).x.toDouble() }
    private val y = DoubleArray(n) { layout.points.getValue(ids[it]).y.toDouble() }
    private val vx = DoubleArray(n)
    private val vy = DoubleArray(n)
    private val dx = DoubleArray(n)
    private val dy = DoubleArray(n)
    private val links = layout.edges.map { index.getValue(it.a) to index.getValue(it.b) }
    private val neighbours = Array(n) { i -> layout.neighbours[ids[i]].orEmpty().map(index::getValue) }
    private val linked = BooleanArray(n) { neighbours[it].isNotEmpty() }
    private val shown = BooleanArray(n) { true }
    private val acting = linked.copyOf() // shown and linked
    private var held = -1
    private var revealed = 0

    /** How much the points still move: high while one is held, falling to nothing once let go. */
    var heat = heat
        private set
    private var warmth = 0.0

    val moving get() = held >= 0 || heat > 0

    /** Where [id] is now; null while it is hidden. */
    fun point(id: Long): EntryGraph.Point? = index[id]?.takeIf { shown[it] }?.let { EntryGraph.Point(x[it].toFloat(), y[it].toFloat()) }

    /** Hides every point, to [reveal] them one by one. */
    fun hideAll() {
        release()
        shown.fill(false)
        acting.fill(false)
        vx.fill(0.0)
        vy.fill(0.0)
        revealed = 0
    }

    /** Shows [id] again: next to a shown point it links with, if there is one, or where it was. */
    fun reveal(id: Long) {
        val i = index[id] ?: return
        if (shown[i]) return
        val near = neighbours[i].firstOrNull { shown[it] }
        if (near != null) {
            val angle = revealed * EntryGraph.GOLDEN_ANGLE
            x[i] = x[near] + NEAR * cos(angle)
            y[i] = y[near] + NEAR * sin(angle)
        }
        revealed++
        shown[i] = true
        acting[i] = linked[i]
        heat = max(heat, REVEAL_HEAT)
    }

    /** Shows the points still hidden, where they were. */
    fun showAll() {
        if (shown.all { it }) return
        for (i in 0 until n) {
            shown[i] = true
            acting[i] = linked[i]
        }
        heat = max(heat, REVEAL_HEAT)
    }

    /** Takes hold of [id], to [drag] it about. */
    fun hold(id: Long) {
        val i = index[id] ?: return
        held = i
        vx[i] = 0.0
        vy[i] = 0.0
        warmth = DRAG_HEAT
        heat = max(heat, DRAG_HEAT)
    }

    fun drag(to: EntryGraph.Point) {
        if (held < 0) return
        x[held] = to.x.toDouble()
        y[held] = to.y.toDouble()
    }

    fun release() {
        held = -1
        warmth = 0.0
    }

    /** Moves the points one frame on; false once they have settled. */
    fun step(): Boolean {
        if (!moving) return false
        EntryGraph.forces(x, y, links, acting, dx, dy)
        for (i in 0 until n) {
            if (!acting[i] || i == held) continue
            vx[i] = (vx[i] + dx[i] * heat * STRENGTH) * (1 - FRICTION)
            vy[i] = (vy[i] + dy[i] * heat * STRENGTH) * (1 - FRICTION)
            val speed = hypot(vx[i], vy[i])
            if (speed > MAX_SPEED) {
                vx[i] *= MAX_SPEED / speed
                vy[i] *= MAX_SPEED / speed
            }
            x[i] += vx[i]
            y[i] += vy[i]
        }
        heat += (warmth - heat) * COOLING
        if (held < 0 && heat < SETTLED) {
            heat = 0.0
            vx.fill(0.0)
            vy.fill(0.0)
        }
        return moving
    }

    companion object {
        /** A little on opening, so the graph eases into place. */
        const val OPEN_HEAT = 0.1
        private const val DRAG_HEAT = 0.3
        private const val REVEAL_HEAT = 0.4

        /** How far from the one it links with a point comes back, in units. */
        private const val NEAR = 0.5
        private const val STRENGTH = 0.05
        private const val FRICTION = 0.4

        /** In units a frame: a point pushed hard, by one put right on it, doesn't fly off. */
        private const val MAX_SPEED = 0.5

        // About three seconds from a drag's heat to settled, at 60 frames a second.
        private const val COOLING = 0.0228
        private const val SETTLED = 0.005
    }
}
