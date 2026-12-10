package com.videodownloader.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * The faded pastel collage behind the home hero: large soft-coloured rounded
 * tiles with simple original glyphs (play triangle, camera, chat bubble,
 * music note, letters) scattered diagonally and rotated slightly, drawn very
 * pale — the same *idea* as the reference home screen, drawn from scratch.
 */
class CollageView(context: Context) : View(context) {

    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    // x, y (fractions), size fraction, rotation, colour, glyph kind
    private data class Tile(
        val x: Float, val y: Float, val s: Float, val rot: Float,
        val color: Int, val glyph: Int
    )

    private val tiles = listOf(
        Tile(0.02f, 0.02f, 0.20f, -10f, 0xFFDCEEFF.toInt(), GLYPH_F),
        Tile(0.30f, -0.04f, 0.24f, 8f, 0xFFFFE3EC.toInt(), GLYPH_PLAY),
        Tile(0.62f, 0.00f, 0.21f, -6f, 0xFFE4F7E9.toInt(), GLYPH_CHAT),
        Tile(0.86f, 0.06f, 0.19f, 12f, 0xFFF1E9FF.toInt(), GLYPH_CAMERA),
        Tile(0.10f, 0.34f, 0.22f, 7f, 0xFFFFF3D6.toInt(), GLYPH_NOTE),
        Tile(0.40f, 0.30f, 0.20f, -12f, 0xFFE9ECEF.toInt(), GLYPH_X),
        Tile(0.68f, 0.36f, 0.23f, 5f, 0xFFDFF6F2.toInt(), GLYPH_PLAY),
        Tile(0.90f, 0.55f, 0.18f, -8f, 0xFFFFE9E0.toInt(), GLYPH_CAMERA),
        Tile(0.22f, 0.58f, 0.19f, 10f, 0xFFE3F0FF.toInt(), GLYPH_CHAT),
        Tile(0.52f, 0.60f, 0.21f, -5f, 0xFFFDE7F3.toInt(), GLYPH_F),
        Tile(0.80f, 0.78f, 0.20f, 9f, 0xFFEAF7E3.toInt(), GLYPH_NOTE),
        Tile(0.05f, 0.80f, 0.18f, -11f, 0xFFF3EFFF.toInt(), GLYPH_PLAY)
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        for (tile in tiles) {
            val size = tile.s * w
            val cx = tile.x * w + size / 2
            val cy = tile.y * h + size / 2
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(tile.rot)
            tilePaint.color = tile.color
            tilePaint.alpha = 150
            val rect = RectF(-size / 2, -size / 2, size / 2, size / 2)
            canvas.drawRoundRect(rect, size * 0.24f, size * 0.24f, tilePaint)
            glyphPaint.alpha = 200
            glyphStroke.alpha = 200
            letterPaint.alpha = 200
            drawGlyph(canvas, tile.glyph, size)
            canvas.restore()
        }
    }

    private fun drawGlyph(canvas: Canvas, glyph: Int, size: Float) {
        val r = size * 0.26f
        when (glyph) {
            GLYPH_PLAY -> {
                val p = Path()
                p.moveTo(-r * 0.55f, -r * 0.8f)
                p.lineTo(r * 0.85f, 0f)
                p.lineTo(-r * 0.55f, r * 0.8f)
                p.close()
                canvas.drawPath(p, glyphPaint)
            }
            GLYPH_CAMERA -> {
                val rect = RectF(-r, -r * 0.72f, r, r * 0.72f)
                canvas.drawRoundRect(rect, r * 0.3f, r * 0.3f, glyphStroke)
                canvas.drawCircle(0f, 0f, r * 0.42f, glyphStroke)
            }
            GLYPH_CHAT -> {
                val rect = RectF(-r, -r * 0.75f, r, r * 0.55f)
                canvas.drawRoundRect(rect, r * 0.35f, r * 0.35f, glyphPaint)
                val p = Path()
                p.moveTo(-r * 0.3f, r * 0.5f)
                p.lineTo(r * 0.15f, r * 0.5f)
                p.lineTo(-r * 0.3f, r * 1.05f)
                p.close()
                canvas.drawPath(p, glyphPaint)
            }
            GLYPH_NOTE -> {
                canvas.drawCircle(-r * 0.3f, r * 0.6f, r * 0.34f, glyphPaint)
                canvas.drawLine(r * 0.05f, r * 0.6f, r * 0.05f, -r * 0.75f, glyphStroke)
                val p = Path()
                p.moveTo(r * 0.05f, -r * 0.75f)
                p.quadTo(r * 0.7f, -r * 0.55f, r * 0.75f, -r * 0.05f)
                p.quadTo(r * 0.45f, -r * 0.3f, r * 0.05f, -r * 0.3f)
                p.close()
                canvas.drawPath(p, glyphPaint)
            }
            GLYPH_F -> {
                letterPaint.textSize = size * 0.52f
                canvas.drawText("f", 0f, size * 0.19f, letterPaint)
            }
            GLYPH_X -> {
                glyphStroke.strokeWidth = size * 0.07f
                canvas.drawLine(-r * 0.6f, -r * 0.6f, r * 0.6f, r * 0.6f, glyphStroke)
                canvas.drawLine(r * 0.6f, -r * 0.6f, -r * 0.6f, r * 0.6f, glyphStroke)
                glyphStroke.strokeWidth = 7f
            }
        }
    }

    companion object {
        private const val GLYPH_PLAY = 0
        private const val GLYPH_CAMERA = 1
        private const val GLYPH_CHAT = 2
        private const val GLYPH_NOTE = 3
        private const val GLYPH_F = 4
        private const val GLYPH_X = 5
    }
}
