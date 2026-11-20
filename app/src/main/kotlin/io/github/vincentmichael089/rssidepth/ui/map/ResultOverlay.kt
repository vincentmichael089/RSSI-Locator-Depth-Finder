package io.github.vincentmichael089.rssidepth.ui.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.util.TypedValue
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot
import androidx.compose.ui.graphics.toArgb
import io.github.vincentmichael089.rssidepth.format.UnitFormatter
import io.github.vincentmichael089.rssidepth.ui.capture.MyLocation
import io.github.vincentmichael089.rssidepth.ui.theme.DeviceColors
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** One device marker: label is the depth text only. */
data class MapDevice(val id: Int, val isKnown: Boolean, val label: String, val position: GeoPoint)

/**
 * Draws the triangle P1-P3, round depth-labelled dots, the optional distance grid and the scale bar
 * on top of the tiles. Dot overlap handling and hit testing live in the pure [MapMath].
 */
class ResultOverlay(
    context: Context,
    formatter: UnitFormatter,
    private val onSelect: (Int?) -> Unit,
    private val onExpandedChange: (Set<Int>) -> Unit,
    private val onOrientation: (Float) -> Unit,
) : Overlay() {
    /** Replaced when the user switches between meters and feet. */
    var formatter: UnitFormatter = formatter
    var triangle: List<GeoPoint> = emptyList()
    var devices: List<MapDevice> = emptyList()
    var selectedId: Int? = null
    var expandedIds: Set<Int> = emptySet()
    var showGrid: Boolean = false

    /** Latest GPS fix and compass heading (degrees clockwise from north) for the position arrow. */
    var myLocation: MyLocation? = null
    var heading: Float? = null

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
        fontFeatureSettings = "tnum" // equal-width digits, so depth labels do not jitter
    }
    private val textHalo = Paint(textPaint).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(4f); color = 0xFFFFFFFF.toInt()
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(1f); color = 0x66607080
    }
    private val accuracyFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val accuracyStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f) }
    private val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val arrowOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(3f); color = 0xFFFFFFFF.toInt(); strokeJoin = Paint.Join.ROUND
    }
    private val attributionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
    private val attributionPill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt() }
    private val tmp = Point()

    private var placed: List<PlacedDot> = emptyList()

    /** Map rotation (degrees, clockwise) of the draw in progress; text is turned back by it. */
    private var orientation = 0f
    private var lastReported = Float.NaN

    /** True while drawing the screen-space furniture (scale bar, attribution): no text compensation then. */
    private var inScreenSpace = false

    override fun draw(c: Canvas, osmv: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = osmv.projection
        val metersPerPixel = metersPerPixel(osmv)
        orientation = osmv.mapOrientation
        if (lastReported.isNaN() || abs(orientation - lastReported) > 0.01f) {
            lastReported = orientation
            onOrientation(orientation)
        }

        var gridStep: Double? = null
        if (showGrid && metersPerPixel > 0) gridStep = drawGrid(c, osmv, proj, metersPerPixel)

        if (triangle.size == 3) {
            val px = triangle.map { val p = proj.toPixels(it, Point()); p.x.toFloat() to p.y.toFloat() }
            val path = Path().apply {
                moveTo(px[0].first, px[0].second); lineTo(px[1].first, px[1].second)
                lineTo(px[2].first, px[2].second); close()
            }
            c.drawPath(path, haloPaint)
            c.drawPath(path, linePaint)
            // Corner labels go outward from the triangle's centre and avoid each other.
            val names = List(px.size) { "P${it + 1}" }
            val rotated = abs(orientation % 360f) > 1f
            val sizes = names.map {
                val w = textPaint.measureText(it)
                val h = textPaint.textSize
                // Turned text is not axis-aligned in the rotated canvas: use a square that always contains it.
                if (rotated) maxOf(w, h).let { m -> m to m } else w to h
            }
            MapMath.placeLabels(px, sizes, dp(10f)).forEachIndexed { i, box ->
                val w = textPaint.measureText(names[i])
                val cx = box.x + box.width / 2
                val cy = box.y + box.height / 2
                labelUpright(c, names[i], cx - w / 2, cy + textPaint.textSize * 0.35f, cx, cy)
            }
        }

        drawMyLocation(c, proj, metersPerPixel)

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
            // The label sits to the right of the dot on screen, whatever the map rotation.
            val (ox, oy) = MapRotation.rotateVector(dotRadius + dp(4f), dp(5f), -orientation)
            label(c, d.label + suffix, dot.x + ox, dot.y + oy)
        }

        // Scale bar, grid scale and attribution are screen furniture: draw them upright.
        c.save()
        c.concat(proj.invertedScaleRotateCanvasMatrix)
        inScreenSpace = true
        if (metersPerPixel > 0) drawScaleBar(c, osmv, metersPerPixel)
        gridStep?.let { label(c, formatter.formatScale(it), dp(8f), dp(20f)) }
        drawAttribution(c, osmv)
        inScreenSpace = false
        c.restore()
    }

    /** The OSM attribution, bottom-right, always upright and never covered by other overlays. */
    private fun drawAttribution(c: Canvas, osmv: MapView) {
        val text = "\u00A9 OpenStreetMap contributors"
        attributionPaint.textSize = dp(12f)
        val width = attributionPaint.measureText(text)
        val x = osmv.width - width - dp(10f)
        val y = osmv.height - dp(8f)
        // A small translucent pill keeps the attribution readable over map labels.
        val pad = dp(4f)
        c.drawRoundRect(
            x - pad, y - attributionPaint.textSize - pad * 0.5f, x + width + pad, y + pad,
            dp(6f), dp(6f), attributionPill,
        )
        c.drawText(text, x, y, attributionPaint)
    }

    /**
     * A dark navigation arrow with a white outline (not round, not blue or orange, so it cannot be
     * mistaken for a device), rotated by the compass heading, inside a translucent accuracy circle.
     * Greyed when the fix is stale. Without a heading it is a plain dark dot.
     */
    private fun drawMyLocation(c: Canvas, proj: org.osmdroid.views.Projection, mpp: Double) {
        val loc = myLocation ?: return
        val p = proj.toPixels(GeoPoint(loc.position.latitude, loc.position.longitude), Point())
        val x = p.x.toFloat()
        val y = p.y.toFloat()
        val radius = accuracyRadiusPx(loc.accuracyMeters, mpp, dp(14f))
        if (radius > 0f) {
            accuracyFill.color = if (loc.stale) 0x22808080 else 0x331B1B1B
            accuracyStroke.color = if (loc.stale) 0x66808080 else 0x881B1B1B.toInt()
            c.drawCircle(x, y, radius, accuracyFill)
            c.drawCircle(x, y, radius, accuracyStroke)
        }
        val body = if (loc.stale) 0xFF8A8A8A.toInt() else 0xFF1B1B1B.toInt()
        val h = heading
        if (h == null) {
            c.drawCircle(x, y, dp(8f), arrowOutline.also { it.style = Paint.Style.FILL })
            arrowFill.color = body
            c.drawCircle(x, y, dp(6f), arrowFill)
            return
        }
        val r = dp(14f)
        val arrow = Path().apply {
            moveTo(0f, -r)
            lineTo(0.72f * r, 0.85f * r)
            lineTo(0f, 0.4f * r)
            lineTo(-0.72f * r, 0.85f * r)
            close()
        }
        c.save()
        c.translate(x, y)
        c.rotate(h)
        arrowOutline.style = Paint.Style.STROKE
        c.drawPath(arrow, arrowOutline)
        arrowFill.color = body
        c.drawPath(arrow, arrowFill)
        c.restore()
    }

    /** Draws the distance grid (turning with the map, so it stays aligned with north) and returns its step. */
    private fun drawGrid(c: Canvas, osmv: MapView, proj: org.osmdroid.views.Projection, mpp: Double): Double? {
        val origin = triangle.firstOrNull() ?: osmv.mapCenter as GeoPoint
        val o = proj.toPixels(origin, Point())
        val step = MapMath.niceLength(mpp * dp(48f), formatter.unit).takeIf { it > 0 } ?: return null
        val stepPx = (step / mpp).toFloat()
        if (stepPx < dp(8f)) return null
        // A rotated map shows corners outside the unrotated screen rectangle: cover the diagonal.
        val extent = hypot(osmv.width.toDouble(), osmv.height.toDouble()).toFloat()
        var x = o.x - kotlin.math.ceil((o.x + extent) / stepPx) * stepPx
        while (x < osmv.width + extent) { c.drawLine(x, -extent, x, osmv.height + extent, gridPaint); x += stepPx }
        var y = o.y - kotlin.math.ceil((o.y + extent) / stepPx) * stepPx
        while (y < osmv.height + extent) { c.drawLine(-extent, y, osmv.width + extent, y, gridPaint); y += stepPx }
        return step
    }

    private fun drawScaleBar(c: Canvas, osmv: MapView, mpp: Double) {
        val length = MapMath.niceLength(mpp * dp(120f), formatter.unit)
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

    /** Text at (x, y) on the (possibly rotated) canvas, turned back so it reads upright. */
    private fun label(c: Canvas, text: String, x: Float, y: Float) = labelUpright(c, text, x, y, x, y)

    private fun labelUpright(c: Canvas, text: String, x: Float, y: Float, pivotX: Float, pivotY: Float) {
        c.save()
        c.rotate(MapRotation.textCompensation(inScreenSpace, orientation), pivotX, pivotY)
        c.drawText(text, x, y, textHalo)
        c.drawText(text, x, y, textPaint)
        c.restore()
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
        // Dot positions are in the rotated canvas frame; bring the tap into it.
        val tap = mapView.projection.unrotateAndScalePoint(e.x.toInt(), e.y.toInt(), Point())
        val hit = MapMath.hitTest(placed, tap.x.toFloat(), tap.y.toFloat(), dotRadius * 2f)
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
