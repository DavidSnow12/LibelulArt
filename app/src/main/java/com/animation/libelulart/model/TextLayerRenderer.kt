package com.animation.libelulart.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, Side-effect-free renderer for [TextLayerContent] (Fase 17).
 *
 * Takes a [TextLayerContent] + the canvas dimensions + an optional projectDir
 * (used to resolve [TextLayerContent.fontPathRelativeToProject] for custom
 * `.ttf`/`.otf` typefaces) and returns an ARGB_8888 [Bitmap] containing the
 * baked text and its vector bubble.
 *
 * The returned bitmap is sized to the *natural* bounds of the text+bubble
 * (not the whole project canvas) so it can be placed and transformed by the
 * caller. The caller is responsible for positioning it on the stage.
 *
 * All methods are testable with Robolectric because they only touch
 * `android.graphics.*` classes that Robolectric shadows.
 */
object TextLayerRenderer {

    /**
     * Resolve a [Typeface] for the [TextLayerContent]'s font settings.
     *
     * Custom fonts (`.ttf`/`.otf`) take priority over system families when
     * [TextLayerContent.fontPathRelativeToProject] is non-null and the file
     * exists inside [projectDir]. Missing custom fonts fall back gracefully
     * to [TextLayerContent.fontFamily].
     */
    fun resolveTypeface(
        content: TextLayerContent,
        context: Context? = null,
        projectDir: File? = null
    ): Typeface {
        val customPath = content.fontPathRelativeToProject
        if (customPath != null && projectDir != null) {
            val resolved = resolveSafeChild(projectDir, customPath)
            if (resolved != null && resolved.exists() && resolved.canRead()) {
                return runCatching { Typeface.createFromFile(resolved) }
                    .getOrElse { resolveSystemTypeface(content) }
            }
        }
        return resolveSystemTypeface(content)
    }

    private fun resolveSystemTypeface(content: TextLayerContent): Typeface {
        val family = when (content.fontFamily) {
            "serif" -> Typeface.SERIF
            "monospace", "sans-serif-condensed" -> Typeface.MONOSPACE
            "cursive" -> Typeface.create("cursive", content.fontStyle)
            else -> Typeface.SANS_SERIF
        }
        return if (content.fontStyle != Typeface.NORMAL && family !== Typeface.DEFAULT)
            Typeface.create(family, content.fontStyle)
        else family
    }

    /** Convert editor "sp" sizes to canvas pixels (density-aware when [context] is set). */
    fun textSizePx(sizeSp: Float, context: Context? = null): Float {
        val density = context?.resources?.displayMetrics?.scaledDensity?.takeIf { it > 0f } ?: 1f
        return (sizeSp.coerceAtLeast(4f) * density).coerceIn(4f, 512f)
    }

    private fun buildTextPaint(
        content: TextLayerContent,
        typeface: Typeface,
        context: Context? = null
    ): TextPaint {
        return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = content.color
            this.typeface = typeface
            textSize = textSizePx(content.sizeSp, context)
            isFakeBoldText = (content.fontStyle and Typeface.BOLD) != 0
            isUnderlineText = false
            isStrikeThruText = false
        }
    }

    /**
     * Measures the natural bounds (without bubble) of [content] at its current
     * size, returning [TextMetrics] used by [render] for the bubble wrapping.
     *
     * Uses [StaticLayout] so multi-line text with embedded newlines wraps the
     * same way the final bake does. Width is the **intrinsic** text width
     * (max line), not the layout max-width — otherwise every bake was 4096px
     * wide and got stretched across the stage.
     */
    fun measureText(
        content: TextLayerContent,
        typeface: Typeface,
        maxCanvasWidth: Int = 4096,
        context: Context? = null
    ): TextMetrics {
        val text = content.text.ifBlank { " " }
        val textPaint = buildTextPaint(content, typeface, context)
        // Prefer measureText / getDesiredWidth for intrinsic width. Never use
        // StaticLayout.getWidth() — that returns the *max* wrap width (e.g. 4096).
        val desired = max(
            Layout.getDesiredWidth(text, textPaint),
            textPaint.measureText(text.take(256))
        ).coerceAtLeast(textPaint.textSize * 0.5f)
        val wrapWidth = min(
            ceil(desired).toInt().coerceAtLeast(1),
            maxCanvasWidth.coerceAtLeast(1)
        ).coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, wrapWidth)
            .setAlignment(layoutAlignmentFor(content.align))
            .setLineSpacing(0f, 1.05f)
            .setIncludePad(true)
            .build()
        var maxLineW = 0f
        for (i in 0 until layout.lineCount) {
            maxLineW = max(maxLineW, layout.getLineMax(i))
            maxLineW = max(maxLineW, layout.getLineWidth(i))
        }
        // Robolectric / some backends report 0 line metrics — fall back to desired.
        if (maxLineW < 1f) maxLineW = desired
        // Include a little slack so anti-alias fringes aren't clipped.
        val height = layout.height.toFloat().coerceAtLeast(textPaint.textSize * 1.2f)
        return TextMetrics(
            width = ceil(maxLineW + 2f),
            height = height,
            lineCount = layout.lineCount.coerceAtLeast(1)
        )
    }

    /**
     * Renders [content] to an ARGB_8888 [Bitmap] sized to the content's
     * natural bounds + the bubble padding/stroke. The canvas is transparent
     * outside the bubble so it can be composited over other layers.
     *
     * Returns a non-null, non-recycled, mutable bitmap.
     */
    fun render(
        content: TextLayerContent,
        typeface: Typeface,
        context: Context? = null,
        projectDir: File? = null,
        maxCanvasWidth: Int = 4096
    ): Bitmap {
        val text = content.text.ifBlank { " " }
        // Measure in unscaled space; stretch is applied via canvas.scale so
        // glyphs are re-rasterized at the final size (crisp deform).
        val sx = content.scaleX.coerceIn(0.05f, 8f)
        val sy = content.scaleY.coerceIn(0.05f, 8f)
        val textMetrics = measureText(content, typeface, maxCanvasWidth, context)
        val pad = content.bubblePadding.coerceAtLeast(0f)
        val stroke = content.bubbleStrokeWidth.coerceAtLeast(0f)
        val textW = textMetrics.width.coerceAtLeast(1f)
        val textH = textMetrics.height.coerceAtLeast(1f)
        val bubbleW = textW + pad * 2f
        val bubbleH = textH + pad * 2f
        // Speech/thought tails extend below the body — reserve vertical room.
        val tailExtra = when (content.backgroundBubble) {
            BubbleShape.SPEECH -> min(bubbleW * 0.28f, 48f) + stroke
            BubbleShape.THOUGHT -> min(bubbleW, bubbleH) * 0.4f + stroke
            BubbleShape.SHOUT -> min(bubbleW, bubbleH) * 0.08f
            BubbleShape.NONE -> 0f
        }
        val localW = bubbleW + stroke * 2f
        val localH = bubbleH + stroke * 2f + tailExtra
        val maxSide = maxCanvasWidth.coerceAtLeast(1)
        val bitmapW = ceil(localW * sx).toInt().coerceIn(1, maxSide)
        val bitmapH = ceil(localH * sy).toInt().coerceIn(1, maxSide)
        val bitmap = TiledLayerRaster.createArgbBitmap(bitmapW, bitmapH)
            ?: return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(sx, sy)

        val bubble = content.backgroundBubble
        val bubbleRect = RectF(stroke, stroke, stroke + bubbleW, stroke + bubbleH)
        if (bubble != BubbleShape.NONE) {
            drawBubble(
                canvas,
                bubbleRect,
                content,
                stroke
            )
        }

        val textPaint = buildTextPaint(content, typeface, context)
        val layout = StaticLayout.Builder.obtain(
            text,
            0,
            text.length,
            textPaint,
            textW.toInt().coerceAtLeast(1)
        )
            .setAlignment(layoutAlignmentFor(content.align))
            .setLineSpacing(0f, 1.05f)
            .setIncludePad(true)
            .build()
        canvas.save()
        canvas.translate(stroke + pad, stroke + pad)
        layout.draw(canvas)
        canvas.restore()

        return bitmap
    }

    /**
     * Draw the requested [BubbleShape] into [canvas] inside [rect].
     * Fills with [TextLayerContent.bubbleColor] and strokes with
     * [TextLayerContent.bubbleStrokeColor] at [strokeWidth].
     */
    private fun drawBubble(
        canvas: Canvas,
        rect: RectF,
        content: TextLayerContent,
        strokeWidth: Float
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = content.bubbleColor
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = content.bubbleStrokeColor
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
        }
        val path = when (content.backgroundBubble) {
            BubbleShape.NONE -> null
            BubbleShape.SPEECH -> speechBubblePath(rect, content.tailAnchor)
            BubbleShape.THOUGHT -> thoughtBubblePath(rect, content.tailAnchor)
            BubbleShape.SHOUT -> shoutBubblePath(rect)
        }
        if (path != null) {
            canvas.drawPath(path, fill)
            canvas.drawPath(path, stroke)
        }
    }

    /**
     * Classic speech bubble: rounded rectangle body + triangular tail.
     */
    private fun speechBubblePath(rect: RectF, anchor: BubbleTailAnchor): Path {
        val path = Path()
        val corner = minOf(rect.width(), rect.height()) * 0.15f
        path.addRoundRect(rect, corner, corner, Path.Direction.CW)
        val tailBaseX = rect.left + rect.width() * anchor.xRatio
        val tailBaseY = rect.top + rect.height() * (anchor.yRatio.coerceIn(0f, 1f))
        val tailTipX = tailBaseX
        val tailTipY = rect.bottom + minOf(rect.width() * 0.25f, 40f)
        val tailHalfWidth = minOf(rect.width() * 0.1f, 18f)
        path.moveTo(tailBaseX - tailHalfWidth, tailBaseY)
        path.lineTo(tailTipX, tailTipY)
        path.lineTo(tailBaseX + tailHalfWidth, tailBaseY)
        path.close()
        return path
    }

    /**
     * Thought bubble: cloud composed of small arcs plus a tail of 2-3
     * diminishing circles drifting toward the anchor corner.
     */
    private fun thoughtBubblePath(rect: RectF, anchor: BubbleTailAnchor): Path {
        val path = Path()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = rect.width() / 2f
        val ry = rect.height() / 2f
        val bumps = 8
        val bumpRadius = minOf(rx, ry) * 0.25f
        for (i in 0 until bumps) {
            val angle = (Math.PI * 2 * i / bumps).toFloat()
            val bx = cx + Math.cos(angle.toDouble()).toFloat() * rx
            val by = cy + Math.sin(angle.toDouble()).toFloat() * ry
            path.addCircle(bx, by, bumpRadius, Path.Direction.CW)
        }
        path.addOval(RectF(cx - rx + bumpRadius, cy - ry + bumpRadius, cx + rx - bumpRadius, cy + ry - bumpRadius), Path.Direction.CW)
        val tailDirX = (anchor != BubbleTailAnchor() && anchor.xRatio > 0.5f ||
            (anchor.xRatio <= 0.5f && anchor == BubbleTailAnchor())).let { if (it) 1 else -1 }
        val tailDirY = 1
        var dotR = bumpRadius * 0.6f
        var dotX = cx + tailDirX * (rx - bumpRadius) * 0.3f
        var dotY = rect.bottom + dotR * 0.8f
        for (i in 0 until 3) {
            path.addCircle(dotX, dotY, dotR, Path.Direction.CW)
            dotR *= 0.7f
            dotX += tailDirX * dotR * 1.2f
            dotY += dotR * 1.5f * tailDirY
        }
        return path
    }

    /**
     * Shout bubble: starburst/explosion polygon with random-feeling but
     * deterministic radii derived from rect dimensions.
     */
    private fun shoutBubblePath(rect: RectF): Path {
        val path = Path()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val baseR = minOf(rect.width(), rect.height()) / 2f
        val points = 16
        for (i in 0 until points * 2) {
            val angle = (Math.PI * i / points).toFloat()
            val r = if (i % 2 == 0) baseR else baseR * 0.7f
            val px = cx + Math.cos(angle.toDouble()).toFloat() * r
            val py = cy + Math.sin(angle.toDouble()).toFloat() * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return path
    }

    private fun layoutAlignmentFor(align: TextAlignMode): Layout.Alignment =
        when (align) {
            TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

    /**
     * Resolves `relativePath` against [projectDir] rejecting absolute paths,
     * parent traversal, and paths that escape [projectDir] via `..`.
     *
     * Returns null when the path is unsafe. Mirrors the spirit of
     * `ProjectFileRepository.resolveSafeChild` but lives here so the renderer
     * has no dependency cycle on the repository package.
     */
    internal fun resolveSafeChild(projectDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath == "null") return null
        // Reject absolute / URI-like paths on all platforms (Windows drive letters too).
        if (relativePath.startsWith("/") ||
            relativePath.startsWith("\\") ||
            relativePath.contains("://") ||
            (relativePath.length >= 2 && relativePath[1] == ':')
        ) {
            return null
        }
        if (relativePath.contains("..")) return null
        val canonicalProject = runCatching { projectDir.canonicalFile }.getOrNull() ?: return null
        val candidate = File(canonicalProject, relativePath)
        val canonicalTarget = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val prefix = canonicalProject.absolutePath.trimEnd(File.separatorChar) + File.separator
        if (!canonicalTarget.absolutePath.startsWith(prefix) &&
            canonicalTarget.absolutePath != canonicalProject.absolutePath
        ) {
            return null
        }
        return canonicalTarget
    }

    data class TextMetrics(
        val width: Float,
        val height: Float,
        val lineCount: Int
    )
}
