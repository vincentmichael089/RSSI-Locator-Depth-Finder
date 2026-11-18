package io.github.vincentmichael089.rssidepth.ui.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.util.TypedValue
import android.view.MotionEvent
import androidx.compose.ui.graphics.toArgb
import io.github.vincentmichael089.rssidepth.format.UnitFormatter
import io.github.vincentmichael089.rssidepth.ui.theme.DeviceColors
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** One device marker: label is the depth text only. */
data class MapDevice(val id: Int, val isKnown: Boolean, val label: String, val position: GeoPoint)

/**
 * Draws the triangle P1-P3, round depth-labelled dots, the optional meter grid and the scale bar
 * on top of the tiles. Dot overlap handling and hit testing live in the pure [MapMath].
 */
class ResultOverlay(
    context: Context,
    private val formatter: UnitFormatter,
    private val onSelect: (Int?) -> Unit,
    private val onExpandedChange: (Set<Int>) -> Unit,
) : Overlay() {
    var triangle: List<GeoPoint> = emptyList()
    var devices: List<MapDevice> = emptyList()
    var selectedId: Int? = null
    var expandedIds: Set<Int> = emptySet()
    var showGrid: Boolean = false

    private val metrics = context.resources.displayMetrics
    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, metrics)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, metrics)

    private val dotRadius = dp(11f)
    private val fanRadius = dp(40f)

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(3f); color = 0xFF202020.toInt()
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(6f); color = 0xCCFFFFFF.toInt()
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(3f); color = 0xFF000000.toInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(14f); color = 0xFF000000.toInt(); isFakeBoldText = true
    }
    private val textHalo = Paint(textPaint).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(4f); color = 0xFFFFFFFF.toInt()
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(1f); color = 0x66607080
    }
    private val tmp = Point()

    private var placed: List<PlacedDot> = emptyList()

    override fun draw(c: Canvas, osmv: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = osmv.projection
        val metersPerPixel = metersPerPixel(osmv)

        if (showGrid && metersPerPixel > 0) drawGrid(c, osmv, proj, metersPerPixel)

        if (triangle.size == 3) {
            val px = triangle.map { val p = proj.toPixels(it, Point()); p.x.toFloat() to p.y.toFloat() }
            val path = Path().apply {
                moveTo(px[0].first, px[0].second); lineTo(px[1].first, px[1].second)
                lineTo(px[2].first, px[2].second); close()
            }
            c.drawPath(path, haloPaint)
            c.drawPath(path, linePaint)
            px.forEachIndexed { i, (x, y) -> label(c, "P${i + 1}", x + dp(8f), y - dp(8f)) }
        }

        val inputs = devices.map {
            proj.toPixels(it.position, tmp)
            DotInput(it.id, tmp.x.toFloat(), tmp.y.toFloat())
        }
        placed = MapMath.layoutDots(inputs, dotRadius, fanRadius, expandedIds)
        val byId = devices.associateBy { it.id }
        placed.filter { it.visible && (it.x != it.anchorX || it.y != it.anchorY) }.forEach {
            c.drawLine(it.anchorX, it.anchorY, it.x, it.y, linePaint)
        }
        placed.filter { it.visible }.forEach { dot ->
            val d = byId[dot.id] ?: return@forEach
            dotPaint.color = (if (d.isKnown) DeviceColors.Known else DeviceColors.Unknown).toArgb()
            c.drawCircle(dot.x, dot.y, dotRadius + dp(2f), outlinePaint)
            c.drawCircle(dot.x, dot.y, dotRadius, dotPaint)
            if (d.id == selectedId) c.drawCircle(dot.x, dot.y, dotRadius + dp(3f), ringPaint)
            val suffix = if (dot.stackedCount > 0) " +${dot.stackedCount}" else ""
            label(c, d.label + suffix, dot.x + dotRadius + dp(4f), dot.y + dp(5f))
        }

        if (metersPerPixel > 0) drawScaleBar(c, osmv, metersPerPixel)
    }

    private fun drawGrid(c: Canvas, osmv: MapView, proj: org.osmdroid.views.Projection, mpp: Double) {
        val origin = triangle.firstOrNull() ?: osmv.mapCenter as GeoPoint
        val o = proj.toPixels(origin, Point())
        val step = MapMath.niceLength(mpp * dp(48f)).takeIf { it > 0 } ?: return
        val stepPx = (step / mpp).toFloat()
        if (stepPx < dp(8f)) return
        var x = ((o.x % stepPx) + stepPx) % stepPx
        while (x < osmv.width) { c.drawLine(x, 0f, x, osmv.height.toFloat(), gridPaint); x += stepPx }
        var y = ((o.y % stepPx) + stepPx) % stepPx
        while (y < osmv.height) { c.drawLine(0f, y, osmv.width.toFloat(), y, gridPaint); y += stepPx }
        label(c, formatter.formatScale(step), dp(8f), dp(20f))
    }

    private fun drawScaleBar(c: Canvas, osmv: MapView, mpp: Double) {
        val length = MapMath.niceLength(mpp * dp(120f))
        if (length <= 0) return
        val widthPx = (length / mpp).toFloat()
        val x0 = dp(12f)
        // Above the attribution row (bottom edge), so the two never overlap.
        val y = osmv.height - dp(56f)
        c.drawLine(x0, y, x0 + widthPx, y, haloPaint)
        c.drawLine(x0, y - dp(5f), x0, y + dp(5f), haloPaint)
        c.drawLine(x0 + widthPx, y - dp(5f), x0 + widthPx, y + dp(5f), haloPaint)
        c.drawLine(x0, y, x0 + widthPx, y, linePaint)
        c.drawLine(x0, y - dp(5f), x0, y + dp(5f), linePaint)
        c.drawLine(x0 + widthPx, y - dp(5f), x0 + widthPx, y + dp(5f), linePaint)
        label(c, formatter.formatScale(length), x0, y - dp(10f))
    }

    private fun label(c: Canvas, text: String, x: Float, y: Float) {
        c.drawText(text, x, y, textHalo)
        c.drawText(text, x, y, textPaint)
    }

    /** Meters per screen pixel at the map centre, measured between two points 100 px apart. */
    private fun metersPerPixel(osmv: MapView): Double {
        if (osmv.width == 0) return 0.0
        val proj = osmv.projection
        val y = osmv.height / 2
        val a = proj.fromPixels(osmv.width / 2 - 50, y) as GeoPoint
        val b = proj.fromPixels(osmv.width / 2 + 50, y) as GeoPoint
        return a.distanceToAsDouble(b) / 100.0
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val hit = MapMath.hitTest(placed, e.x, e.y, dotRadius * 2f)
        if (hit == null) {
            val had = expandedIds.isNotEmpty() || selectedId != null
            onExpandedChange(emptySet())
            onSelect(null)
            return had
        }
        val members = MapMath.clusterOf(placed, hit)
        if (members.size > 1 && members.none { it in expandedIds }) {
            onExpandedChange(members)
        } else {
            onSelect(if (hit == selectedId) null else hit)
        }
        return true
    }
}
