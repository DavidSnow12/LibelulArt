package com.animation.libelulart.data.brush

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class BrushPreviewKind {
    LIBRARY_PRESET,
    LIBRARY_TEXTURE,
    LIVE_PREVIEW,
    TOOLBAR_ICON
}

enum class BrushTexturePreviewSubtype {
    NONE,
    PROCEDURAL,
    INK_TIP,
    PENCIL_GRAIN,
    CHARCOAL_EDGE,
    WASH,
    IMPORTED,
    GENERIC
}

/**
 * Specification of a brush thumbnail render.
 *
 * v2:携带 el [color] real del preset y la curva de presión del usuario
 * ([pressureCurveX], [pressureCurveY], [pressureSizeEnabled],
 * [pressureOpacityEnabled]) para que la miniatura y el stroke simulado
 * coincidan con lo que el artista verá al pintar. Antes se aplicaba un
 * color fijo por familia (azul/violeta/naranja), lo que hacía que dos
 * presets con distintos colores se vieran idénticos.
 */
data class BrushPreviewSpec(
    val stableId: String,
    val previewKind: BrushPreviewKind,
    val family: BrushBrowserCategory,
    val tool: DrawingTool,
    val shape: BrushShape,
    val size: Float,
    val opacity: Float,
    val spacing: Float,
    val textureReference: String?,
    val textureSubtype: BrushTexturePreviewSubtype = BrushTexturePreviewSubtype.NONE,
    val isTextureEntry: Boolean = false,
    val source: BrushTextureSource? = null,
    val color: Int = DEFAULT_PREVIEW_COLOR,
    val pressureCurveX: Float = 0.5f,
    val pressureCurveY: Float = 0.5f,
    val pressureSizeEnabled: Boolean = true,
    val pressureOpacityEnabled: Boolean = true
) {
    companion object {
        /**
         * Color por defecto para miniaturas de texturas (que no tienen un
         * color de preset asociado). Es un blanco hueso cálido para que se
         * distinga bien sobre el fondo oscuro.
         */
        const val DEFAULT_PREVIEW_COLOR: Int = 0xFFF5F1E6.toInt()

        fun fromPreset(
            preset: BrushPreset,
            previewKind: BrushPreviewKind
        ): BrushPreviewSpec {
            return BrushPreviewSpec(
                stableId = preset.id,
                previewKind = previewKind,
                family = resolveVisualBrushFamily(preset),
                tool = preset.tool,
                shape = preset.shape,
                size = preset.size,
                opacity = preset.opacity,
                spacing = preset.spacing,
                textureReference = preset.customTexturePath,
                color = preset.color,
                pressureCurveX = preset.pressureCurveX,
                pressureCurveY = preset.pressureCurveY,
                pressureSizeEnabled = preset.pressureSizeEnabled,
                pressureOpacityEnabled = preset.pressureOpacityEnabled
            )
        }

        fun fromTextureEntry(
            entry: BrushTextureEntry,
            previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_TEXTURE
        ): BrushPreviewSpec {
            val subtype = resolveTexturePreviewSubtype(entry.reference, entry.name, entry.source)
            return BrushPreviewSpec(
                stableId = entry.id,
                previewKind = previewKind,
                family = entry.browserCategory(),
                tool = DrawingTool.PEN,
                shape = when (subtype) {
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE,
                    BrushTexturePreviewSubtype.PENCIL_GRAIN -> BrushShape.PENCIL

                    BrushTexturePreviewSubtype.WASH,
                    BrushTexturePreviewSubtype.IMPORTED -> BrushShape.AIRBRUSH

                    else -> BrushShape.ROUND
                },
                size = when (subtype) {
                    BrushTexturePreviewSubtype.INK_TIP -> 4f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN -> 7f
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 11f
                    BrushTexturePreviewSubtype.WASH -> 18f
                    BrushTexturePreviewSubtype.IMPORTED -> 10f
                    else -> 8f
                },
                opacity = when (subtype) {
                    BrushTexturePreviewSubtype.WASH -> 0.62f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN,
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 0.72f

                    else -> 0.94f
                },
                spacing = when (subtype) {
                    BrushTexturePreviewSubtype.INK_TIP -> 0.02f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN -> 0.14f
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 0.24f
                    BrushTexturePreviewSubtype.WASH -> 0.3f
                    BrushTexturePreviewSubtype.IMPORTED -> 0.18f
                    else -> 0.12f
                },
                textureReference = entry.reference,
                textureSubtype = subtype,
                isTextureEntry = true,
                source = entry.source,
                color = DEFAULT_PREVIEW_COLOR
            )
        }
    }
}

class BrushPreviewRenderer(context: Context) {

    private val appContext = context.applicationContext
    private val textureLoader = BrushTextureReferenceLoader(appContext)
    /** U-10: fraction of the hero stroke drawn (1f = full). Set by [render]. */
    private var strokeProgress: Float = 1f

    // BUG-BR.6: bounded LRU cache of procedurally drawn stamp bitmaps. The
    // key is `shape|family|textureSubtype|size`. With 6 shapes × 7 families
    // × 7 subtypes × ~5 distinct sizes the upper bound under the previous
    // unbounded map reached ~1,400 entries × ~20KB ≈ 28MB RAM after a long
    // library browsing session. Each distinct preset the user creates adds
    // a new entry (because size is part of the key), and the cache was
    // never cleared between sessions — previews rendered for the toolbar
    // icon (small) and the library card (large) both kept their own
    // variants. Switch to an access-ordered LRU with a hard cap of 64
    // entries (~1.3MB worst-case), big enough to hold the live working set
    // of a single preview kind sweep while protecting against unbounded
    // growth. Recycled bitmaps are evicted on lookup so a renderer that
    // recycled a procedural stamp doesn't poison the cache with an entry
    // that throws IllegalStateException on next draw.
    private val proceduralStampCache: MutableMap<String, Bitmap> = object :
        LinkedHashMap<String, Bitmap>(MAX_PROCEDURAL_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Bitmap>): Boolean {
            return size > MAX_PROCEDURAL_CACHE_ENTRIES || eldest.value.isRecycled
        }
    }

    fun renderPresetBitmap(
        preset: BrushPreset,
        previewKind: BrushPreviewKind,
        widthPx: Int,
        heightPx: Int
    ): Bitmap = render(BrushPreviewSpec.fromPreset(preset, previewKind), widthPx, heightPx)

    fun renderTextureBitmap(
        entry: BrushTextureEntry,
        previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_TEXTURE,
        widthPx: Int,
        heightPx: Int
    ): Bitmap = render(BrushPreviewSpec.fromTextureEntry(entry, previewKind), widthPx, heightPx)

    /**
     * U-10: [strokeProgress] 0..1 draws a partial stroke (animated live preview).
     * Library thumbs and icons always pass 1f (full stroke).
     */
    fun render(
        spec: BrushPreviewSpec,
        widthPx: Int,
        heightPx: Int,
        strokeProgress: Float = 1f
    ): Bitmap {
        val safeWidth = widthPx.coerceAtLeast(24)
        val safeHeight = heightPx.coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bounds = RectF(0f, 0f, safeWidth.toFloat(), safeHeight.toFloat())
        val corner = if (spec.previewKind == BrushPreviewKind.TOOLBAR_ICON) {
            safeWidth.coerceAtMost(safeHeight) * 0.5f
        } else {
            safeHeight * 0.14f
        }

        this.strokeProgress = strokeProgress.coerceIn(0f, 1f)

        drawBackground(canvas, bounds, corner)
        if (spec.isTextureEntry) {
            drawTextureEntryPreview(canvas, spec, bounds)
        } else {
            drawBrushPreview(canvas, spec, bounds)
        }
        // Tip cursor while the stroke is mid-draw (live preview only).
        if (spec.previewKind == BrushPreviewKind.LIVE_PREVIEW &&
            this.strokeProgress > 0.02f &&
            this.strokeProgress < 0.98f
        ) {
            drawStrokeTipCursor(canvas, spec, bounds)
        }
        drawFrame(canvas, spec, bounds, corner)
        return bitmap
    }

    fun signatureFor(spec: BrushPreviewSpec): String {
        // v7: color + pressure curve + higher precision size/opacity/spacing so
        // fine slider tweaks and real preset color invalidate the disk cache.
        return listOf(
            "stroke-hero-v7",
            spec.previewKind.name,
            spec.family.name,
            spec.tool.name,
            spec.shape.name,
            spec.textureSubtype.name,
            ((spec.size * 10f).roundToInt()).toString(),
            (spec.opacity * 1000f).roundToInt().toString(),
            (spec.spacing * 1000f).roundToInt().toString(),
            Integer.toHexString(spec.color),
            (spec.pressureCurveX * 100f).roundToInt().toString(),
            (spec.pressureCurveY * 100f).roundToInt().toString(),
            if (spec.pressureSizeEnabled) "1" else "0",
            if (spec.pressureOpacityEnabled) "1" else "0",
            spec.textureReference ?: "procedural",
            spec.stableId
        ).joinToString("|").hashCode().toUInt().toString(16)
    }

    private fun drawBackground(
        canvas: Canvas,
        bounds: RectF,
        corner: Float
    ) {
        val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                bounds.top,
                bounds.right,
                bounds.bottom,
                Color.rgb(45, 45, 48),
                Color.rgb(30, 31, 34),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(bounds, corner, corner, gradientPaint)
        
        val insetLeft = bounds.left + bounds.width() * 0.045f
        val insetTop = bounds.top + bounds.height() * 0.1f
        val insetRight = bounds.right - bounds.width() * 0.045f
        val insetBottom = bounds.bottom - bounds.height() * 0.12f
        val washBounds = RectF(insetLeft, insetTop, insetRight, insetBottom)

        canvas.drawRoundRect(
            washBounds,
            corner * 0.7f,
            corner * 0.7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(18, 255, 255, 255)
                style = Paint.Style.FILL
            }
        )

        // Draw modern grid dots texture inside the wash area
        val texturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(14, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val step = 8f
        var x = insetLeft + 5f
        while (x < insetRight - 2f) {
            var y = insetTop + 5f
            while (y < insetBottom - 2f) {
                canvas.drawPoint(x, y, texturePaint)
                y += step
            }
            x += step
        }
    }

    private fun drawFrame(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        corner: Float
    ) {
        val accent = accentFor(spec.family)
        canvas.drawRoundRect(
            RectF(bounds.left + 1f, bounds.top + 1f, bounds.right - 1f, bounds.bottom - 1f),
            corner,
            corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (spec.previewKind == BrushPreviewKind.TOOLBAR_ICON) 0.32f else 0.22f)
                style = Paint.Style.STROKE
                strokeWidth = if (spec.previewKind == BrushPreviewKind.TOOLBAR_ICON) 3.2f else 2.2f
            }
        )
    }

    private fun drawBrushPreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF
    ) {
        val texture = spec.textureReference?.let(textureLoader::load)
        when (spec.family) {
            BrushBrowserCategory.SKETCHING -> drawSketchStroke(canvas, spec, bounds, texture)
            BrushBrowserCategory.CALLIGRAPHY -> drawCalligraphyStroke(canvas, spec, bounds, texture)
            BrushBrowserCategory.MARKERS -> drawMarkerStroke(canvas, spec, bounds, texture)
            else -> drawInkingStroke(canvas, spec, bounds, texture)
        }
    }

    private fun drawTextureEntryPreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF
    ) {
        val texture = spec.textureReference?.let(textureLoader::load)
        val previewBounds = bounds.insetCopy(bounds.width() * 0.04f, bounds.height() * 0.11f)
        if (spec.textureSubtype == BrushTexturePreviewSubtype.PROCEDURAL || texture == null) {
            drawInkingStroke(canvas, spec.copy(shape = BrushShape.ROUND), previewBounds, null)
            return
        }

        val swatchWidth = when (spec.previewKind) {
            BrushPreviewKind.TOOLBAR_ICON -> previewBounds.width() * 0.22f
            else -> previewBounds.width() * 0.24f
        }
        val swatchBounds = RectF(
            previewBounds.left,
            previewBounds.top,
            previewBounds.left + swatchWidth,
            previewBounds.bottom
        )
        val strokeBounds = RectF(
            swatchBounds.right + previewBounds.width() * 0.03f,
            previewBounds.top,
            previewBounds.right,
            previewBounds.bottom
        )
        drawTextureSwatch(canvas, spec, texture, swatchBounds)
        when (spec.textureSubtype) {
            BrushTexturePreviewSubtype.PENCIL_GRAIN,
            BrushTexturePreviewSubtype.CHARCOAL_EDGE -> drawSketchStroke(canvas, spec, strokeBounds, texture)

            BrushTexturePreviewSubtype.WASH,
            BrushTexturePreviewSubtype.IMPORTED -> drawMarkerStroke(canvas, spec.copy(shape = BrushShape.AIRBRUSH), strokeBounds, texture)

            else -> drawInkingStroke(canvas, spec, strokeBounds, texture)
        }
    }

    private fun drawTextureSwatch(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        texture: Bitmap,
        bounds: RectF
    ) {
        canvas.drawRoundRect(
            bounds,
            bounds.height() * 0.18f,
            bounds.height() * 0.18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(22, 255, 255, 255)
                style = Paint.Style.FILL
            }
        )
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = 226
            colorFilter = android.graphics.PorterDuffColorFilter(
                spec.color,
                android.graphics.PorterDuff.Mode.SRC_ATOP
            )
        }
        val tileSize = max(bounds.width() * 0.44f, bounds.height() * 0.22f)
        var top = bounds.top + bounds.height() * 0.14f
        while (top < bounds.bottom - tileSize * 0.4f) {
            var left = bounds.left + bounds.width() * 0.12f
            while (left < bounds.right - tileSize * 0.35f) {
                canvas.drawBitmap(texture, null, RectF(left, top, left + tileSize, top + tileSize), tilePaint)
                left += tileSize * 0.72f
            }
            top += tileSize * 0.72f
        }
        canvas.drawRoundRect(
            bounds,
            bounds.height() * 0.18f,
            bounds.height() * 0.18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accentFor(spec.family), 0.18f)
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
            }
        )
    }

    private fun drawSketchStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?
    ) {
        if (strokeProgress <= 0.001f) return
        val variant = previewVariant(spec)
        val shadowPath = partialPath(heroPath(bounds, variant, 0.72f, 0.34f, 0.68f, 0.38f))
        canvas.drawPath(
            shadowPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(40, 0, 0, 0)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = bounds.height() * 0.18f
            }
        )
        val stamp = texture ?: proceduralStampFor(spec, (bounds.height() * 0.28f).roundToInt())
        stampStroke(
            canvas = canvas,
            spec = spec,
            bounds = bounds,
            texture = stamp,
            baseWidth = bounds.height() * 0.2f,
            tStart = 0.06f,
            tEnd = 0.96f,
            alphaBase = 210,
            jitter = bounds.height() * 0.03f,
            taper = 0.22f,
            elongation = 1.05f,
            roughness = 0.18f
        )
        repeat(18) { index ->
            val grainT = 0.12f + index / 20f * 0.72f
            if (grainT > strokeProgress) return@repeat
            val point = pointOnHeroPath(bounds, variant, grainT)
            canvas.drawCircle(
                point.x,
                point.y + (previewNoise(index + spec.stableId.hashCode()) - 0.5f) * bounds.height() * 0.16f,
                bounds.height() * 0.012f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    val accent = accentFor(spec.family)
                    color = withAlpha(accent, (28f + previewNoise(index + 49) * 42f) / 255f)
                }
            )
        }
    }

    private fun drawInkingStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?
    ) {
        if (strokeProgress <= 0.001f) return
        val variant = previewVariant(spec)
        val mainPath = partialPath(heroPath(bounds, variant, 0.58f, 0.42f, 0.56f, 0.44f))
        canvas.drawPath(
            mainPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(54, 0, 0, 0)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = bounds.height() * 0.14f
            }
        )
        if (texture == null) {
            canvas.drawPath(
                mainPath,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    // v2: stroke body uses the preset's real color.
                    color = withAlpha(spec.color, 0.92f * spec.opacity.coerceIn(0.35f, 1f))
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = bounds.height() * 0.12f * widthFactor(spec)
                }
            )
        } else {
            stampStroke(
                canvas = canvas,
                spec = spec,
                bounds = bounds,
                texture = texture,
                baseWidth = bounds.height() * 0.13f,
                tStart = 0.08f,
                tEnd = 0.94f,
                alphaBase = 228,
                jitter = bounds.height() * 0.008f,
                taper = 0.34f,
                elongation = 1.28f,
                roughness = 0.04f
            )
        }
        if (strokeProgress > 0.55f) {
            canvas.drawPath(
                partialPath(heroPath(bounds, variant, 0.64f, 0.56f, 0.62f, 0.52f)),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(34, 255, 255, 255)
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = bounds.height() * 0.035f
                }
            )
        }
    }

    private fun drawCalligraphyStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?
    ) {
        if (strokeProgress <= 0.001f) return
        val variant = previewVariant(spec)
        // Ribbons are filled polygons — horizontal clip approximates progressive draw.
        canvas.save()
        applyStrokeProgressClip(canvas, bounds)
        val band = heroRibbonPath(bounds, variant, 0.58f, 0.18f)
        canvas.drawPath(
            band,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                // v2: calligraphy ribbon uses the preset's real color.
                color = withAlpha(spec.color, 0.35f)
                style = Paint.Style.FILL
            }
        )
        val stamp = texture ?: proceduralStampFor(spec.copy(shape = BrushShape.CALLIGRAPHY), (bounds.height() * 0.24f).roundToInt())
        stampStroke(
            canvas = canvas,
            spec = spec.copy(shape = BrushShape.CALLIGRAPHY),
            bounds = bounds,
            texture = stamp,
            baseWidth = bounds.height() * 0.18f,
            tStart = 0.1f,
            tEnd = 0.92f,
            alphaBase = 176,
            jitter = bounds.height() * 0.006f,
            taper = 0.28f,
            elongation = 1.6f,
            roughness = 0.03f
        )
        canvas.drawPath(
            partialPath(heroPath(bounds, variant, 0.62f, 0.26f, 0.74f, 0.34f)),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(28, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = bounds.height() * 0.03f
            }
        )
        canvas.restore()
    }

    private fun drawMarkerStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?
    ) {
        if (strokeProgress <= 0.001f) return
        val variant = previewVariant(spec)
        canvas.save()
        applyStrokeProgressClip(canvas, bounds)
        val band = heroRibbonPath(bounds, variant, 0.62f, 0.24f)
        canvas.drawPath(
            band,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                // v2: marker ribbon uses the preset's real color.
                color = withAlpha(spec.color, 0.42f * spec.opacity.coerceIn(0.45f, 1f))
                style = Paint.Style.FILL
            }
        )
        val stamp = texture ?: proceduralStampFor(spec.copy(shape = BrushShape.MARKER), (bounds.height() * 0.3f).roundToInt())
        stampStroke(
            canvas = canvas,
            spec = spec.copy(shape = BrushShape.MARKER),
            bounds = bounds,
            texture = stamp,
            baseWidth = bounds.height() * 0.22f,
            tStart = 0.08f,
            tEnd = 0.9f,
            alphaBase = 150,
            jitter = bounds.height() * 0.004f,
            taper = 0.12f,
            elongation = 1.34f,
            roughness = if (texture != null) 0.06f else 0.02f
        )
        if (strokeProgress > 0.4f) {
            repeat(12) { index ->
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    val accent = accentFor(spec.family)
                    color = withAlpha(accent, (14f + previewNoise(index + spec.stableId.hashCode()) * 24f) / 255f)
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                }
                val startX = bounds.left + bounds.width() * (0.16f + index * 0.048f)
                canvas.drawLine(
                    startX,
                    bounds.top + bounds.height() * 0.3f,
                    startX + bounds.width() * 0.34f,
                    bounds.top + bounds.height() * 0.72f,
                    linePaint
                )
            }
        }
        canvas.restore()
    }

    private fun stampStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap,
        baseWidth: Float,
        tStart: Float,
        tEnd: Float,
        alphaBase: Int,
        jitter: Float,
        taper: Float,
        elongation: Float,
        roughness: Float
    ) {
        if (strokeProgress <= 0.001f) return
        val variant = previewVariant(spec)
        val spacingFactor = when (spec.previewKind) {
            BrushPreviewKind.TOOLBAR_ICON -> 0.2f + spec.spacing.coerceIn(0f, 0.5f) * 0.35f
            BrushPreviewKind.LIVE_PREVIEW -> 0.16f + spec.spacing.coerceIn(0f, 0.6f) * 0.45f
            else -> 0.18f + spec.spacing.coerceIn(0f, 0.8f) * 0.6f
        }
        val stepPx = (baseWidth * max(spacingFactor, 0.12f)).coerceIn(5f, bounds.width() * 0.1f)
        val estimatedLength = bounds.width() * 0.76f
        val steps = (estimatedLength / stepPx).roundToInt().coerceIn(18, if (spec.previewKind == BrushPreviewKind.TOOLBAR_ICON) 34 else 72)
        val matrix = Matrix()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            // v2: tint the stamp with the preset's actual color. SRC_ATOP
            // paints the opaque pixels of the texture with [color], preserving
            // alpha — the texture's grain pattern still shows through.
            // Previously this used SRC_IN with the family accent, which made
            // every preset of a family look the same color regardless of the
            // user's chosen brush color.
            colorFilter = android.graphics.PorterDuffColorFilter(
                spec.color,
                android.graphics.PorterDuff.Mode.SRC_ATOP
            )
        }
        val maxIndex = ((steps - 1) * strokeProgress).roundToInt().coerceIn(0, steps - 1)
        for (index in 0..maxIndex) {
            val localT = index / (steps - 1f).coerceAtLeast(1f)
            val t = tStart + (tEnd - tStart) * localT
            val point = pointOnHeroPath(bounds, variant, t)
            val nextPoint = pointOnHeroPath(bounds, variant, (t + 0.015f).coerceAtMost(1f))
            val angle = Math.toDegrees(atan2((nextPoint.y - point.y).toDouble(), (nextPoint.x - point.x).toDouble())).toFloat()
            val widthProfile = widthProfile(spec, localT, taper)
            val stampWidth = (baseWidth * widthProfile * widthFactor(spec)).coerceAtLeast(bounds.height() * 0.05f)
            val stampHeight = (stampWidth / elongation).coerceAtLeast(bounds.height() * 0.04f)
            val jitterX = (previewNoise(index + spec.stableId.hashCode()) - 0.5f) * jitter * 0.4f
            val jitterY = (previewNoise(index * 17 + spec.stableId.hashCode()) - 0.5f) * jitter
            val alphaJitter = (previewNoise(index * 29 + spec.stableId.hashCode()) - 0.5f) * 64f * roughness
            paint.alpha = (alphaBase + alphaJitter).roundToInt().coerceIn(80, 255)
            matrix.reset()
            matrix.postTranslate(-texture.width / 2f, -texture.height / 2f)
            matrix.postScale(stampWidth / texture.width, stampHeight / texture.height)
            matrix.postRotate(angle + angleBias(spec))
            matrix.postTranslate(point.x + jitterX, point.y + jitterY)
            canvas.drawBitmap(texture, matrix, paint)
        }
    }

    /** U-10: clip filled ribbons to the current stroke progress (L→R hero path). */
    private fun applyStrokeProgressClip(canvas: Canvas, bounds: RectF) {
        if (strokeProgress >= 0.999f) return
        val minX = bounds.left + bounds.width() * 0.08f
        val maxX = bounds.left + bounds.width() * 0.96f
        val cutX = minX + (maxX - minX) * strokeProgress
        canvas.clipRect(bounds.left - 2f, bounds.top - 2f, cutX, bounds.bottom + 2f)
    }

    /** U-10: extract a prefix of [source] matching [strokeProgress]. */
    private fun partialPath(source: Path): Path {
        if (strokeProgress >= 0.999f) return source
        if (strokeProgress <= 0.001f) return Path()
        val measure = PathMeasure(source, false)
        val length = measure.length
        if (length <= 0.5f) return source
        val out = Path()
        measure.getSegment(0f, length * strokeProgress, out, true)
        return out
    }

    /** U-10: soft cursor at the tip of the in-progress hero stroke. */
    private fun drawStrokeTipCursor(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF
    ) {
        val tip = pointOnHeroPath(bounds, previewVariant(spec), strokeProgress.coerceIn(0.06f, 0.96f))
        val radius = (bounds.height() * 0.045f).coerceIn(4f, 14f)
        canvas.drawCircle(
            tip.x,
            tip.y,
            radius * 1.6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(spec.color, 0.22f)
                style = Paint.Style.FILL
            }
        )
        canvas.drawCircle(
            tip.x,
            tip.y,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(spec.color, 0.92f)
                style = Paint.Style.FILL
            }
        )
        canvas.drawCircle(
            tip.x,
            tip.y,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
        )
    }

    private fun proceduralStampFor(spec: BrushPreviewSpec, targetSize: Int): Bitmap {
        // v2: allow larger procedural stamps for the 720px-wide library thumbs.
        val size = targetSize.coerceIn(24, 160)
        val key = "${spec.shape.name}|${spec.family.name}|${spec.textureSubtype.name}|$size"
        // BUG-BR.6: drop recycled entries on lookup, then re-insert the
        // freshly generated bitmap to update LRU access order.
        proceduralStampCache[key]?.let { cached ->
            if (!cached.isRecycled) return cached
            proceduralStampCache.remove(key)
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (spec.shape) {
            BrushShape.SQUARE -> canvas.drawRoundRect(
                RectF(size * 0.16f, size * 0.16f, size * 0.84f, size * 0.84f),
                size * 0.1f,
                size * 0.1f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            )

            BrushShape.CALLIGRAPHY -> {
                canvas.save()
                canvas.rotate(-22f, size / 2f, size / 2f)
                canvas.drawRoundRect(
                    RectF(size * 0.2f, size * 0.34f, size * 0.8f, size * 0.66f),
                    size * 0.16f,
                    size * 0.16f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                )
                canvas.restore()
            }

            BrushShape.MARKER -> canvas.drawRoundRect(
                RectF(size * 0.08f, size * 0.28f, size * 0.92f, size * 0.72f),
                size * 0.18f,
                size * 0.18f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            )

            BrushShape.AIRBRUSH -> {
                repeat(180) { index ->
                    val radius = size * (0.04f + previewNoise(index + 91) * 0.1f)
                    canvas.drawCircle(
                        size * (0.22f + previewNoise(index * 13) * 0.56f),
                        size * (0.22f + previewNoise(index * 17) * 0.56f),
                        radius,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.argb((12 + previewNoise(index * 19) * 34f).roundToInt(), 255, 255, 255)
                        }
                    )
                }
            }

            BrushShape.PENCIL -> drawDistressedCircle(canvas, size, 0.72f, 0.26f)
            else -> {
                val roughness = when (spec.family) {
                    BrushBrowserCategory.SKETCHING -> 0.2f
                    BrushBrowserCategory.MARKERS -> 0.04f
                    else -> 0.08f
                }
                drawDistressedCircle(canvas, size, 0.72f, roughness)
            }
        }
        proceduralStampCache[key] = bitmap
        return bitmap
    }

    private fun drawDistressedCircle(
        canvas: Canvas,
        size: Int,
        radiusFactor: Float,
        roughness: Float
    ) {
        canvas.drawCircle(
            size / 2f,
            size / 2f,
            size * radiusFactor * 0.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )
        if (roughness <= 0f) return
        repeat((size * roughness * 1.8f).roundToInt().coerceAtLeast(14)) { index ->
            val alpha = (28 + previewNoise(index * 31) * 46f).roundToInt()
            canvas.drawCircle(
                size * (0.14f + previewNoise(index * 11) * 0.72f),
                size * (0.14f + previewNoise(index * 17) * 0.72f),
                size * (0.015f + previewNoise(index * 19) * 0.05f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(alpha, 0, 0, 0)
                }
            )
        }
    }

    private fun widthFactor(spec: BrushPreviewSpec): Float {
        return when (spec.previewKind) {
            BrushPreviewKind.TOOLBAR_ICON -> 0.76f
            BrushPreviewKind.LIVE_PREVIEW -> (0.82f + (spec.size / 22f).coerceIn(0.08f, 1.18f) * 0.16f).coerceIn(0.8f, 1.14f)
            else -> (0.78f + (spec.size / 18f).coerceIn(0.08f, 1.45f) * 0.2f).coerceIn(0.76f, 1.22f)
        }
    }

    /**
     * Angle bias for the stamp shape relative to the path direction. The
     * stamp's local axis is rotated by this many degrees so the nib's
     * long edge tilts at a calligraphic / marker angle relative to the
     * stroke. The path's actual direction ([stampStroke]'s `angle`)
     * already rotates the stamp so it follows the cursor — this bias
     * tilts the nib itself within the stroke direction.
     */
    private fun angleBias(spec: BrushPreviewSpec): Float {
        return when (spec.shape) {
            BrushShape.CALLIGRAPHY -> -22f
            BrushShape.MARKER -> -12f
            BrushShape.PENCIL -> 4f
            else -> 0f
        }
    }

    /**
     * Simulated stroke width as a function of progress [t] (0=start,
     * 1=end). v2: ahora usa la curva de presión del preset
     * ([BrushPreviewSpec.pressureCurveX], [pressureCurveY],
     * [pressureSizeEnabled]) en vez de una envolvente genérica
     * `sin(t·PI)^0.75`, para que la miniatura refleje cómo el artista
     * configuró la sensibilidad del pincel.
     *
     * Sin la presión dinámica, el ancho es constante a lo largo del
     * stroke (igual a `bodyBaseline`). Con ella, modula a lo largo del
     * path según una curva bezier cúbica desde (0,0) vía (pcx,pcy)
     * * 2 puntos de control hasta (1,1), multiplicada por una envolvente
     * `sin(πt)^0.6` que simula el gesto natural de entrar y salir.
     */
    private fun widthProfile(
        spec: BrushPreviewSpec,
        t: Float,
        taper: Float
    ): Float {
        val head = (t / taper.coerceAtLeast(0.02f)).coerceIn(0f, 1f)
        val tail = ((1f - t) / taper.coerceAtLeast(0.02f)).coerceIn(0f, 1f)
        val body: Float = if (!spec.pressureSizeEnabled) {
            // Sin sensibilidad → ancho uniforme.
            1.0f
        } else {
            // Curva de presión del usuario como bezier cúbica con dos
            // puntos de control idénticos en (pcx, pcy). Devuelve
            // presión en [0,1]; la envolvente `sin(πt)^0.6` introduce la
            // típica subida-bajada del gesto, centrada en t=0.5.
            val pcx = spec.pressureCurveX.coerceIn(0f, 1f)
            val pcy = spec.pressureCurveY.coerceIn(0f, 1f)
            val u = 1f - t
            val bezierY = 3f * u * u * t * pcy +
                3f * u * t * t * pcy +
                t * t * t
            val envelope = (sin(t * PI).toFloat()).pow(0.6f).coerceAtLeast(0f)
            bezierY * 0.7f + envelope * 0.3f + 0.18f
        }
        return (body * minOf(head, tail, 1f)).coerceAtLeast(0.28f)
    }

    private fun heroPath(
        bounds: RectF,
        variant: Int,
        startY: Float,
        ctrl1Y: Float,
        ctrl2Y: Float,
        endY: Float
    ): Path {
        val offset = when (variant) {
            1 -> -0.03f
            2 -> 0.03f
            else -> 0f
        }
        return Path().apply {
            moveTo(bounds.left + bounds.width() * 0.12f, bounds.top + bounds.height() * (startY + offset * 0.4f))
            cubicTo(
                bounds.left + bounds.width() * 0.32f,
                bounds.top + bounds.height() * (ctrl1Y + offset),
                bounds.left + bounds.width() * 0.62f,
                bounds.top + bounds.height() * (ctrl2Y - offset * 0.8f),
                bounds.left + bounds.width() * 0.9f,
                bounds.top + bounds.height() * (endY - offset * 0.3f)
            )
        }
    }

    private fun heroRibbonPath(
        bounds: RectF,
        variant: Int,
        centerY: Float,
        thickness: Float
    ): Path {
        val top = heroPath(bounds, variant, centerY, centerY - thickness, centerY + thickness * 0.2f, centerY - thickness * 0.15f)
        val bottom = heroPath(bounds, variant, centerY + thickness * 0.9f, centerY + thickness * 1.08f, centerY + thickness, centerY + thickness * 0.44f)
        val measure = PathMeasure(bottom, false)
        val point = FloatArray(2)
        return Path(top).apply {
            for (index in 23 downTo 0) {
                measure.getPosTan(measure.length * (index / 23f), point, null)
                lineTo(point[0], point[1])
            }
            close()
        }
    }

    private fun pointOnHeroPath(
        bounds: RectF,
        variant: Int,
        t: Float
    ): PointF {
        val clampedT = t.coerceIn(0f, 1f)
        val p0 = pointFor(bounds, variant, 0.12f, 0.64f)
        val p1 = pointFor(bounds, variant, 0.32f, 0.34f)
        val p2 = pointFor(bounds, variant, 0.62f, 0.66f)
        val p3 = pointFor(bounds, variant, 0.9f, 0.4f)
        val oneMinus = 1f - clampedT
        val x = p0.x * (oneMinus * oneMinus * oneMinus) +
            p1.x * (3f * oneMinus * oneMinus * clampedT) +
            p2.x * (3f * oneMinus * clampedT * clampedT) +
            p3.x * (clampedT * clampedT * clampedT)
        val y = p0.y * (oneMinus * oneMinus * oneMinus) +
            p1.y * (3f * oneMinus * oneMinus * clampedT) +
            p2.y * (3f * oneMinus * clampedT * clampedT) +
            p3.y * (clampedT * clampedT * clampedT)
        return PointF(x, y)
    }

    private fun pointFor(bounds: RectF, variant: Int, x: Float, y: Float): PointF {
        val variantY = when (variant) {
            1 -> y - 0.028f
            2 -> y + 0.032f
            else -> y
        }
        return PointF(
            bounds.left + bounds.width() * x,
            bounds.top + bounds.height() * variantY
        )
    }

    private fun previewVariant(spec: BrushPreviewSpec): Int {
        return abs(
            spec.stableId.hashCode() +
                (spec.textureReference?.hashCode() ?: 0) +
                (spec.spacing * 1000f).roundToInt() +
                (spec.opacity * 100f).roundToInt()
        ) % 3
    }

    private fun previewNoise(seed: Int): Float {
        val angle = (seed * 12.9898f) % 360f
        return ((sin(angle) + 1f) * 0.5f).coerceIn(0f, 1f)
    }

    companion object {
        // BUG-BR.6: hard cap on the procedural stamp LRU.
        internal const val MAX_PROCEDURAL_CACHE_ENTRIES = 64

        fun accentFor(category: BrushBrowserCategory): Int {
            return when (category) {
                BrushBrowserCategory.SKETCHING -> Color.rgb(192, 170, 118)
                BrushBrowserCategory.INKING -> Color.rgb(87, 152, 255)
                BrushBrowserCategory.CALLIGRAPHY -> Color.rgb(173, 136, 246)
                BrushBrowserCategory.MARKERS -> Color.rgb(240, 154, 84)
                BrushBrowserCategory.USER_BRUSHES -> Color.rgb(99, 199, 214)
                BrushBrowserCategory.TEXTURES -> Color.rgb(87, 152, 255)
                BrushBrowserCategory.IMPORTED -> Color.rgb(240, 154, 84)
            }
        }

        fun withAlpha(color: Int, alpha: Float): Int {
            return Color.argb(
                (alpha.coerceIn(0f, 1f) * 255f).roundToInt(),
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
        }
    }
}

fun resolveVisualBrushFamily(preset: BrushPreset): BrushBrowserCategory {
    return when (val category = preset.browserCategory()) {
        BrushBrowserCategory.USER_BRUSHES -> when {
            preset.shape == BrushShape.MARKER -> BrushBrowserCategory.MARKERS
            preset.shape == BrushShape.CALLIGRAPHY -> BrushBrowserCategory.CALLIGRAPHY
            preset.customTexturePath?.contains("pencil", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
            preset.customTexturePath?.contains("charcoal", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
            preset.shape == BrushShape.PENCIL -> BrushBrowserCategory.SKETCHING
            preset.spacing > 0.2f -> BrushBrowserCategory.SKETCHING
            else -> BrushBrowserCategory.INKING
        }

        else -> category
    }
}

fun resolveTexturePreviewSubtype(
    reference: String?,
    name: String,
    source: BrushTextureSource
): BrushTexturePreviewSubtype {
    if (reference.isNullOrBlank()) return BrushTexturePreviewSubtype.PROCEDURAL
    if (source == BrushTextureSource.IMPORTED) return BrushTexturePreviewSubtype.IMPORTED
    val normalized = (reference.ifBlank { name }).lowercase()
    return when {
        "ink" in normalized || "leather" in normalized -> BrushTexturePreviewSubtype.INK_TIP
        "pencil" in normalized || "grain" in normalized || "concrete" in normalized || "polystyrene" in normalized -> BrushTexturePreviewSubtype.PENCIL_GRAIN
        "charcoal" in normalized || "bark" in normalized || "rock" in normalized -> BrushTexturePreviewSubtype.CHARCOAL_EDGE
        "water" in normalized || "wash" in normalized -> BrushTexturePreviewSubtype.WASH
        else -> BrushTexturePreviewSubtype.GENERIC
    }
}

private fun RectF.insetCopy(dx: Float, dy: Float): RectF {
    return RectF(left + dx, top + dy, right - dx, bottom - dy)
}
