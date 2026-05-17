package gay.depau.gmapstileoverlaydemo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import java.io.ByteArrayOutputStream

/**
 * A TileProvider that renders debug overlay tiles entirely on-device.
 *
 * Each tile is transparent with:
 *  - A solid black border around the tile edge
 *  - Tile coordinates and zoom level in the top-left corner
 *  - A fixed 4×4 semi-transparent black inner grid (2 lines per axis, always centered)
 *
 * Settings are mutable so the same instance can be updated and the overlay cache cleared
 * without removing/re-adding the overlay.
 *
 * @param tileSize  Tile dimension in pixels. Powers of two from 256 to 8192.
 * @param showGrid  Whether to draw the inner 4×4 sub-grid.
 */
class DebugTileProvider(
    tileSize: Int = 256,
    showGrid: Boolean = true,
) : TileProvider {

    // Volatile so reads from the Maps SDK tile worker threads always see the latest values.
    @Volatile var tileSize: Int = tileSize
        set(value) { field = value; invalidatePaints() }

    @Volatile var showGrid: Boolean = showGrid

    // ---------------------------------------------------------------------------
    // Paint objects — rebuilt when tileSize changes
    // ---------------------------------------------------------------------------

    @Volatile private var borderPaint: Paint = makeBorderPaint()
    @Volatile private var gridPaint: Paint = makeGridPaint()
    @Volatile private var textOutlinePaint: Paint = makeTextOutlinePaint()
    @Volatile private var textPaint: Paint = makeTextPaint()

    private fun invalidatePaints() {
        borderPaint = makeBorderPaint()
        gridPaint = makeGridPaint()
        textOutlinePaint = makeTextOutlinePaint()
        textPaint = makeTextPaint()
    }

    private fun scale(base256: Float): Float = base256 * tileSize / 256f

    private fun makeBorderPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = scale(1f)
    }

    private fun makeGridPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(80, 0, 0, 0)
        strokeWidth = scale(1f)
    }

    private fun makeTextOutlinePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = scale(4f)
        typeface = Typeface.MONOSPACE
        textSize = scale(22f)
    }

    private fun makeTextPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
        typeface = Typeface.MONOSPACE
        textSize = scale(22f)
    }

    // ---------------------------------------------------------------------------
    // TileProvider implementation
    // ---------------------------------------------------------------------------

    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        // Snapshot volatile fields so a concurrent settings update doesn't cause
        // a mix of old/new values within a single tile render.
        val size = tileSize
        val border = borderPaint
        val grid = gridPaint
        val textOutline = textOutlinePaint
        val text = textPaint
        val drawGrid = showGrid

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (drawGrid) drawGrid(canvas, size, grid)
        drawBorder(canvas, size, border)
        drawLabel(canvas, x, y, zoom, size, text, textOutline)

        val bytes = ByteArrayOutputStream().use { baos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bitmap.recycle()
            baos.toByteArray()
        }
        return Tile(size, size, bytes)
    }

    // ---------------------------------------------------------------------------
    // Drawing helpers
    // ---------------------------------------------------------------------------

    private fun drawBorder(canvas: Canvas, size: Int, paint: Paint) {
        val half = paint.strokeWidth / 2f
        val s = size.toFloat()
        canvas.drawRect(half, half, s - half, s - half, paint)
    }

    private fun drawGrid(canvas: Canvas, size: Int, paint: Paint) {
        val s = size.toFloat()
        val mid = s / 2f
        canvas.drawLine(mid, 0f, mid, s, paint)
        canvas.drawLine(0f, mid, s, mid, paint)
    }

    private fun drawLabel(
        canvas: Canvas, x: Int, y: Int, zoom: Int,
        size: Int, text: Paint, outline: Paint,
    ) {
        val margin = scale(6f)
        val lineHeight = text.fontSpacing
        val lines = listOf("z=$zoom", "x=$x", "y=$y")
        lines.forEachIndexed { i, line ->
            val tx = margin
            val ty = margin - text.ascent() + i * lineHeight
            canvas.drawText(line, tx, ty, outline)
            canvas.drawText(line, tx, ty, text)
        }
    }
}
