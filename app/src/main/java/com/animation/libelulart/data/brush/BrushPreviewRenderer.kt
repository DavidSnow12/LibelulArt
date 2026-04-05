package com.animation.libelulart.data.brush

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.animation.libelulart.data.brush.resolvedTipDensity
import com.animation.libelulart.data.brush.resolvedGapRatio
import com.animation.libelulart.data.brush.resolvedStrokeIntervalDistance
import com.animation.libelulart.data.brush.resolvedTextureDensity
import com.animation.libelulart.data.brush.resolvedTextureToneAlpha
import com.animation.libelulart.data.brush.resolvedTipAngleRadians
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.model.effectivePaperTextureReference
import com.animation.libelulart.model.effectiveBrushTipReference
import com.animation.libelulart.model.isSketchProfile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import com.animation.libelulart.data.brush.sketchBodyAlphaFactor
import com.animation.libelulart.data.brush.sketchCoreAlphaFactor
import com.animation.libelulart.data.brush.sketchCoreHeightScale
import com.animation.libelulart.data.brush.sketchCoreWidthScale
import com.animation.libelulart.data.brush.sketchEdgeAlphaFactor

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

enum class BrushStrokePersonality {
    SKETCH,
    INKING,
    MARKER,
    CALLIGRAPHY,
    TEXTURED,
    IMPORTED
}

private enum class BrushPreviewMode {
    IDENTITY_PREVIEW,
    LIVE_PREVIEW,
    TOOLBAR_ICON
}

private data class SketchPreviewTuning(
    val lineTop: Float,
    val lineWave: Float,
    val hatchCount: Int,
    val hatchStartX: Float,
    val hatchSpacing: Float,
    val hatchBaseY: Float,
    val hatchRise: Float,
    val shadeY: Float,
    val shadeLift: Float,
    val shadeOpacity: Float,
    val shadowWidthFactor: Float
)

data class BrushPreviewSpec(
    val stableId: String,
    val previewKind: BrushPreviewKind,
    val family: BrushBrowserCategory,
    val tool: DrawingTool,
    val shape: BrushShape,
    val size: Float,
    val opacity: Float,
    val flow: Float,
    val hardness: Float,
    val textureStrength: Float,
    val spacing: Float,
    val pressureSizeEnabled: Boolean,
    val pressureOpacityEnabled: Boolean,
    val textureReference: String?,
    val paperTextureReference: String? = null,
    val textureSubtype: BrushTexturePreviewSubtype = BrushTexturePreviewSubtype.NONE,
    val strokePersonality: BrushStrokePersonality = BrushStrokePersonality.INKING,
    val textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
    val textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL,
    val tipDensity: Float = 1f,
    val tiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE,
    val adjustDensityByGap: Boolean = false,
    val textureDensity: Float = 1f,
    val textureEmphasizeDensity: Boolean = false,
    val textureBrightness: Float = 0f,
    val textureContrast: Float = 0f,
    val textureScaleRatio: Float = 1f,
    val textureRotationAngle: Float = 0f,
    val strokeIntervalMode: BrushStrokeIntervalMode = BrushStrokeIntervalMode.NORMAL,
    val fixedStrokeInterval: Float = 0.08f,
    val continuousSpraying: Boolean = false,
    val tipAngleMode: BrushTipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
    val tipRepeatMethod: BrushTipRepeatMethod = BrushTipRepeatMethod.REPEAT,
    val engineProfile: BrushEngineProfile? = null,
    val isTextureEntry: Boolean = false,
    val source: BrushTextureSource? = null,
    val isFavorite: Boolean = false
) {
    companion object {
        fun fromPreset(
            preset: BrushPreset,
            previewKind: BrushPreviewKind
        ): BrushPreviewSpec {
            val family = resolveVisualBrushFamily(preset)
            val textureReference = preset.effectiveBrushTipReference()
            val source = if (textureReference?.startsWith("asset://") == true) {
                BrushTextureSource.FACTORY_ASSET
            } else if (textureReference.isNullOrBlank()) {
                BrushTextureSource.PROCEDURAL
            } else {
                BrushTextureSource.IMPORTED
            }
            val textureSubtype = resolveTexturePreviewSubtype(
                reference = textureReference,
                name = preset.name,
                source = source
            )
            return BrushPreviewSpec(
                stableId = preset.id,
                previewKind = previewKind,
                family = family,
                tool = preset.tool,
                shape = preset.shape,
                size = preset.size,
                opacity = preset.opacity,
                flow = preset.flow,
                hardness = preset.hardness,
                textureStrength = preset.textureStrength,
                spacing = preset.spacing,
                pressureSizeEnabled = preset.pressureSizeEnabled,
                pressureOpacityEnabled = preset.pressureOpacityEnabled,
                textureReference = textureReference,
                paperTextureReference = preset.effectivePaperTextureReference(),
                textureSubtype = textureSubtype,
                strokePersonality = resolveStrokePersonality(
                    family = family,
                    textureSubtype = textureSubtype,
                    source = source
                ),
                textureApplicationMode = preset.textureApplicationMode,
                textureBlendMode = preset.textureBlendMode,
                tipDensity = preset.tipDensity,
                tiltResponseProfile = preset.tiltResponseProfile,
                adjustDensityByGap = preset.adjustDensityByGap,
                textureDensity = preset.textureDensity,
                textureEmphasizeDensity = preset.textureEmphasizeDensity,
                textureBrightness = preset.textureBrightness,
                textureContrast = preset.textureContrast,
                textureScaleRatio = preset.textureScaleRatio,
                textureRotationAngle = preset.textureRotationAngle,
                strokeIntervalMode = preset.strokeIntervalMode,
                fixedStrokeInterval = preset.fixedStrokeInterval,
                continuousSpraying = preset.continuousSpraying,
                tipAngleMode = preset.tipAngleMode,
                tipRepeatMethod = preset.tipRepeatMethod,
                engineProfile = preset.engineProfile,
                isFavorite = preset.isFavorite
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
                flow = when (subtype) {
                    BrushTexturePreviewSubtype.WASH -> 0.62f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN,
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 0.72f
                    else -> 0.9f
                },
                hardness = when (subtype) {
                    BrushTexturePreviewSubtype.WASH -> 0.36f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN -> 0.58f
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 0.48f
                    BrushTexturePreviewSubtype.IMPORTED -> 0.68f
                    else -> 0.84f
                },
                textureStrength = when (subtype) {
                    BrushTexturePreviewSubtype.INK_TIP -> 0.34f
                    BrushTexturePreviewSubtype.WASH -> 0.82f
                    BrushTexturePreviewSubtype.IMPORTED -> 0.92f
                    else -> 1f
                },
                spacing = when (subtype) {
                    BrushTexturePreviewSubtype.INK_TIP -> 0.02f
                    BrushTexturePreviewSubtype.PENCIL_GRAIN -> 0.14f
                    BrushTexturePreviewSubtype.CHARCOAL_EDGE -> 0.24f
                    BrushTexturePreviewSubtype.WASH -> 0.3f
                    BrushTexturePreviewSubtype.IMPORTED -> 0.18f
                    else -> 0.12f
                },
                pressureSizeEnabled = subtype != BrushTexturePreviewSubtype.INK_TIP,
                pressureOpacityEnabled = subtype != BrushTexturePreviewSubtype.INK_TIP,
                textureReference = entry.reference,
                textureSubtype = subtype,
                strokePersonality = resolveStrokePersonality(
                    family = entry.browserCategory(),
                    textureSubtype = subtype,
                    source = entry.source
                ),
                isTextureEntry = true,
                source = entry.source,
                isFavorite = entry.isFavorite
            )
        }
    }
}

class BrushPreviewRenderer(context: Context) {

    private val appContext = context.applicationContext
    private val textureLoader = BrushTextureReferenceLoader(appContext)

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

    fun render(
        spec: BrushPreviewSpec,
        widthPx: Int,
        heightPx: Int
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

        drawBackground(canvas, bounds, corner)
        if (spec.isTextureEntry) {
            drawTextureEntryPreview(canvas, spec, bounds)
        } else {
            drawBrushPreview(canvas, spec, bounds)
        }
        drawFrame(canvas, spec, bounds, corner)
        return bitmap
    }

    fun signatureFor(spec: BrushPreviewSpec): String {
        return listOf(
            "stroke-hero-v10",
            spec.previewKind.name,
            spec.family.name,
            spec.tool.name,
            spec.shape.name,
            spec.textureSubtype.name,
            spec.strokePersonality.name,
            spec.size.roundToInt().toString(),
            (spec.opacity * 100f).roundToInt().toString(),
            (spec.flow * 100f).roundToInt().toString(),
            (spec.hardness * 100f).roundToInt().toString(),
            (spec.textureStrength * 100f).roundToInt().toString(),
            (spec.spacing * 100f).roundToInt().toString(),
            spec.pressureSizeEnabled.toString(),
            spec.pressureOpacityEnabled.toString(),
            spec.textureReference ?: "procedural",
            spec.paperTextureReference ?: "paper:none",
            spec.textureApplicationMode.name,
            spec.textureBlendMode.name,
            (spec.tipDensity * 100f).roundToInt().toString(),
            spec.tiltResponseProfile.name,
            spec.adjustDensityByGap.toString(),
            (spec.textureDensity * 100f).roundToInt().toString(),
            spec.textureEmphasizeDensity.toString(),
            (spec.textureBrightness * 100f).roundToInt().toString(),
            (spec.textureContrast * 100f).roundToInt().toString(),
            (spec.textureScaleRatio * 100f).roundToInt().toString(),
            spec.strokeIntervalMode.name,
            (spec.fixedStrokeInterval * 1000f).roundToInt().toString(),
            spec.continuousSpraying.toString(),
            spec.tipAngleMode.name,
            spec.tipRepeatMethod.name,
            spec.engineProfile?.name ?: "legacy-profile",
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
        canvas.drawRoundRect(
            RectF(
                bounds.left + bounds.width() * 0.045f,
                bounds.top + bounds.height() * 0.1f,
                bounds.right - bounds.width() * 0.045f,
                bounds.bottom - bounds.height() * 0.12f
            ),
            corner * 0.7f,
            corner * 0.7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(18, 255, 255, 255)
                style = Paint.Style.FILL
            }
        )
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
        val paperTexture = spec.paperTextureReference?.let(textureLoader::load)
        drawEngineStrokePreview(
            canvas = canvas,
            spec = spec,
            bounds = bounds,
            texture = texture,
            paperTexture = paperTexture,
            previewMode = previewModeFor(spec.previewKind),
            drawTextureBadge = false
        )
    }

    private fun drawTextureEntryPreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF
    ) {
        val texture = spec.textureReference?.let(textureLoader::load)
        drawEngineStrokePreview(
            canvas = canvas,
            spec = spec,
            bounds = bounds,
            texture = texture,
            paperTexture = null,
            previewMode = BrushPreviewMode.IDENTITY_PREVIEW,
            drawTextureBadge = true
        )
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
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 226 }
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

    private fun drawEngineStrokePreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?,
        paperTexture: Bitmap?,
        previewMode: BrushPreviewMode,
        drawTextureBadge: Boolean
    ) {
        val previewBounds = bounds.insetCopy(bounds.width() * 0.045f, bounds.height() * 0.14f)
        val strokeBounds = if (drawTextureBadge && texture != null && !spec.textureReference.isNullOrBlank()) {
            RectF(
                previewBounds.left,
                previewBounds.top,
                previewBounds.right - previewBounds.width() * 0.19f,
                previewBounds.bottom
            )
        } else {
            previewBounds
        }
        val path = previewStrokePath(strokeBounds, spec, previewMode)
        val config = strokeConfigFor(spec, texture != null)
        val previewProfile = previewProfileFor(spec, config)
        if (previewProfile.isSketchProfile() || previewProfile == BrushRenderProfile.CHARCOAL) {
            drawSketchGesturePreview(canvas, spec, strokeBounds, texture, paperTexture, previewMode, config)
            if (drawTextureBadge && texture != null && !spec.textureReference.isNullOrBlank()) {
                val swatchBounds = RectF(
                    previewBounds.right - previewBounds.width() * 0.16f,
                    previewBounds.bottom - previewBounds.height() * 0.28f,
                    previewBounds.right - previewBounds.width() * 0.03f,
                    previewBounds.bottom - previewBounds.height() * 0.04f
                )
                drawTextureSwatch(canvas, spec, texture, swatchBounds)
            }
            return
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (previewMode == BrushPreviewMode.TOOLBAR_ICON) 48 else 38, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokeBounds.height() * 0.12f
        }
        canvas.drawPath(path, shadowPaint)
        if (config.hasTexture && effectiveBrushSpacing(config) <= 0f) {
            val baseSpec = spec.copy(
                opacity = (spec.opacity * texturedBaseFillAlphaFactor(config)).coerceIn(0.08f, 1f),
                textureStrength = 0f
            )
            drawContinuousEngineStroke(canvas, baseSpec, strokeBounds, path, previewMode, config.copy(hasTexture = false))
        }
        if (config.hasTexture || effectiveBrushSpacing(config) > 0f || spec.shape == BrushShape.CALLIGRAPHY) {
            drawStampedEngineStroke(canvas, spec, strokeBounds, path, texture, paperTexture, previewMode, config)
        } else {
            drawContinuousEngineStroke(canvas, spec, strokeBounds, path, previewMode, config)
        }

        if (paperTexture != null && spec.family == BrushBrowserCategory.SKETCHING) {
            drawSketchPaperAccent(canvas, paperTexture, strokeBounds)
        }

        if (drawTextureBadge && texture != null && !spec.textureReference.isNullOrBlank()) {
            val swatchBounds = RectF(
                previewBounds.right - previewBounds.width() * 0.16f,
                previewBounds.bottom - previewBounds.height() * 0.28f,
                previewBounds.right - previewBounds.width() * 0.03f,
                previewBounds.bottom - previewBounds.height() * 0.04f
            )
            drawTextureSwatch(canvas, spec, texture, swatchBounds)
        }
    }

    private fun drawSketchGesturePreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        texture: Bitmap?,
        paperTexture: Bitmap?,
        previewMode: BrushPreviewMode,
        config: BrushStrokeConfig
    ) {
        val tuning = sketchPreviewTuning(resolveSketchPreviewProfile(spec, config))
        val paths = buildList {
            add(
                Path().apply {
                    moveTo(bounds.left + bounds.width() * 0.08f, bounds.top + bounds.height() * tuning.lineTop)
                    cubicTo(
                        bounds.left + bounds.width() * 0.24f,
                        bounds.top + bounds.height() * (tuning.lineTop - tuning.lineWave),
                        bounds.left + bounds.width() * 0.58f,
                        bounds.top + bounds.height() * (tuning.lineTop + tuning.lineWave),
                        bounds.right - bounds.width() * 0.08f,
                        bounds.top + bounds.height() * (tuning.lineTop + tuning.lineWave * 0.18f)
                    )
                }
            )
            repeat(tuning.hatchCount) { index ->
                val startX = bounds.left + bounds.width() * (tuning.hatchStartX + index * tuning.hatchSpacing)
                val startY = bounds.top + bounds.height() * (tuning.hatchBaseY + index * 0.02f)
                add(
                    Path().apply {
                        moveTo(startX, startY)
                        lineTo(startX + bounds.width() * 0.18f, startY - bounds.height() * tuning.hatchRise)
                    }
                )
            }
            add(
                Path().apply {
                    moveTo(bounds.left + bounds.width() * 0.18f, bounds.bottom - bounds.height() * tuning.shadeY)
                    cubicTo(
                        bounds.left + bounds.width() * 0.34f,
                        bounds.bottom - bounds.height() * tuning.shadeLift,
                        bounds.left + bounds.width() * 0.58f,
                        bounds.bottom - bounds.height() * (tuning.shadeLift + 0.04f),
                        bounds.right - bounds.width() * 0.12f,
                        bounds.bottom - bounds.height() * (tuning.shadeY - 0.02f)
                    )
                }
            )
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (previewMode == BrushPreviewMode.TOOLBAR_ICON) 40 else 34, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = bounds.height() * tuning.shadowWidthFactor
        }
        paths.forEach { canvas.drawPath(it, shadowPaint) }
        paths.forEachIndexed { index, path ->
            val gestureSpec = if (index == paths.lastIndex) {
                spec.copy(opacity = (spec.opacity * tuning.shadeOpacity).coerceIn(0.16f, 1f))
            } else {
                spec
            }
            drawStampedEngineStroke(canvas, gestureSpec, bounds, path, texture, paperTexture, previewMode, config)
        }
    }

    private fun resolveSketchPreviewProfile(
        spec: BrushPreviewSpec,
        config: BrushStrokeConfig
    ): BrushRenderProfile {
        val fingerprint = buildString {
            append(spec.engineProfile?.name.orEmpty())
            append('|')
            append(spec.textureReference.orEmpty())
            append('|')
            append(spec.paperTextureReference.orEmpty())
            append('|')
            append(spec.stableId)
        }.lowercase()
        return when {
            "charcoal" in fingerprint -> BrushRenderProfile.CHARCOAL
            "dry_edge" in fingerprint || "dry_pencil" in fingerprint -> BrushRenderProfile.DRY_PENCIL
            "soft_tip" in fingerprint || "draft_2b" in fingerprint || "2b" in fingerprint -> BrushRenderProfile.DRAFT_2B
            "hybrid_tip" in fingerprint || "real_pencil" in fingerprint -> BrushRenderProfile.REAL_PENCIL
            "sharp_tip" in fingerprint || "hb_sketch" in fingerprint || "hb" in fingerprint -> BrushRenderProfile.HB_SKETCH
            else -> previewProfileFor(spec, config)
        }
    }

    private fun sketchPreviewTuning(profile: BrushRenderProfile): SketchPreviewTuning {
        return when (profile) {
            BrushRenderProfile.HB_SKETCH -> SketchPreviewTuning(
                lineTop = 0.2f,
                lineWave = 0.038f,
                hatchCount = 3,
                hatchStartX = 0.22f,
                hatchSpacing = 0.09f,
                hatchBaseY = 0.56f,
                hatchRise = 0.11f,
                shadeY = 0.19f,
                shadeLift = 0.1f,
                shadeOpacity = 0.7f,
                shadowWidthFactor = 0.068f
            )

            BrushRenderProfile.DRAFT_2B -> SketchPreviewTuning(
                lineTop = 0.24f,
                lineWave = 0.062f,
                hatchCount = 4,
                hatchStartX = 0.16f,
                hatchSpacing = 0.1f,
                hatchBaseY = 0.58f,
                hatchRise = 0.16f,
                shadeY = 0.24f,
                shadeLift = 0.08f,
                shadeOpacity = 0.96f,
                shadowWidthFactor = 0.086f
            )

            BrushRenderProfile.REAL_PENCIL -> SketchPreviewTuning(
                lineTop = 0.22f,
                lineWave = 0.03f,
                hatchCount = 3,
                hatchStartX = 0.2f,
                hatchSpacing = 0.11f,
                hatchBaseY = 0.54f,
                hatchRise = 0.12f,
                shadeY = 0.2f,
                shadeLift = 0.1f,
                shadeOpacity = 0.78f,
                shadowWidthFactor = 0.072f
            )

            BrushRenderProfile.DRY_PENCIL -> SketchPreviewTuning(
                lineTop = 0.26f,
                lineWave = 0.05f,
                hatchCount = 4,
                hatchStartX = 0.18f,
                hatchSpacing = 0.1f,
                hatchBaseY = 0.6f,
                hatchRise = 0.13f,
                shadeY = 0.22f,
                shadeLift = 0.12f,
                shadeOpacity = 0.58f,
                shadowWidthFactor = 0.078f
            )

            BrushRenderProfile.CHARCOAL -> SketchPreviewTuning(
                lineTop = 0.27f,
                lineWave = 0.072f,
                hatchCount = 5,
                hatchStartX = 0.14f,
                hatchSpacing = 0.095f,
                hatchBaseY = 0.62f,
                hatchRise = 0.18f,
                shadeY = 0.26f,
                shadeLift = 0.06f,
                shadeOpacity = 1f,
                shadowWidthFactor = 0.092f
            )

            else -> SketchPreviewTuning(
                lineTop = 0.24f,
                lineWave = 0.04f,
                hatchCount = 3,
                hatchStartX = 0.18f,
                hatchSpacing = 0.1f,
                hatchBaseY = 0.56f,
                hatchRise = 0.14f,
                shadeY = 0.2f,
                shadeLift = 0.08f,
                shadeOpacity = 0.82f,
                shadowWidthFactor = 0.08f
            )
        }
    }

    private fun drawContinuousEngineStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        path: Path,
        previewMode: BrushPreviewMode,
        config: BrushStrokeConfig
    ) {
        val measure = PathMeasure(path, false)
        val length = measure.length.coerceAtLeast(1f)
        val pos = FloatArray(2)
        val nextPos = FloatArray(2)
        val segments = when (previewMode) {
            BrushPreviewMode.TOOLBAR_ICON -> 18
            BrushPreviewMode.LIVE_PREVIEW -> 26
            BrushPreviewMode.IDENTITY_PREVIEW -> 22
        }
        for (index in 0 until segments) {
            val startT = index / segments.toFloat()
            val endT = (index + 1) / segments.toFloat()
            measure.getPosTan(length * startT, pos, null)
            measure.getPosTan(length * endT, nextPos, null)
            val pressure = previewPressureAt(spec, (startT + endT) * 0.5f, previewMode)
            val state = createDynamicStrokeState(config, pressure)
            val paint = previewPaintFor(spec, state)
            if (spec.shape == BrushShape.CALLIGRAPHY) {
                drawCalligraphySegmentPreview(canvas, pos[0], pos[1], nextPos[0], nextPos[1], paint)
            } else {
                canvas.drawLine(pos[0], pos[1], nextPos[0], nextPos[1], paint)
            }
        }
        drawHighlight(canvas, spec, bounds, path)
    }

    private fun drawStampedEngineStroke(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        path: Path,
        texture: Bitmap?,
        paperTexture: Bitmap?,
        previewMode: BrushPreviewMode,
        config: BrushStrokeConfig
    ) {
        val measure = PathMeasure(path, false)
        val length = measure.length.coerceAtLeast(1f)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        var distance = 0f
        while (distance <= length) {
            val t = (distance / length).coerceIn(0f, 1f)
            measure.getPosTan(distance, pos, tan)
            val pressure = previewPressureAt(spec, t, previewMode)
            val state = createDynamicStrokeState(config, pressure)
            val paint = previewPaintFor(spec, state)
            val footprint = effectiveStampFootprint(config, state.strokeWidth)
            val step = if (config.hasTexture || effectiveBrushSpacing(config) > 0f) {
                resolvedPreviewStep(config, state.strokeWidth)
            } else {
                (footprint * 0.1f).coerceAtLeast(1f)
            }
            val angle = atan2(tan[1], tan[0])
            drawPreviewStamp(
                canvas = canvas,
                spec = spec,
                config = config,
                texture = texture,
                paperTexture = paperTexture,
                x = pos[0],
                y = pos[1],
                angle = angle,
                paint = paint,
                previewMode = previewMode
            )
            distance += step
        }
        drawHighlight(canvas, spec, bounds, path)
    }

    private fun resolvedPreviewStep(
        config: BrushStrokeConfig,
        strokeWidth: Float
    ): Float {
        val footprint = effectiveStampFootprint(config, strokeWidth)
        return if (resolveBrushRenderProfile(config).isSketchProfile() || resolveBrushRenderProfile(config) == BrushRenderProfile.CHARCOAL) {
            resolvedStrokeIntervalDistance(config, strokeWidth).coerceAtLeast(footprint * 0.08f)
        } else if (effectiveBrushSpacing(config) > 0f) {
            spacingDistance(config, strokeWidth).coerceAtLeast(footprint * 0.1f)
        } else {
            continuousTexturedStepDistance(config, strokeWidth).coerceAtMost(footprint * 0.06f)
        }
    }

    private fun drawHighlight(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        bounds: RectF,
        path: Path
    ) {
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    if (spec.previewKind == BrushPreviewKind.TOOLBAR_ICON) 30 else 24,
                    255,
                    255,
                    255
                )
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = bounds.height() * 0.026f
            }
        )
    }

    private fun drawPreviewStamp(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        config: BrushStrokeConfig,
        texture: Bitmap?,
        paperTexture: Bitmap?,
        x: Float,
        y: Float,
        angle: Float,
        paint: Paint,
        previewMode: BrushPreviewMode
    ) {
        when {
            texture != null && !spec.textureReference.isNullOrBlank() -> drawTextureStampPreview(canvas, spec, texture, paperTexture, config, x, y, paint, angle)
            spec.shape == BrushShape.CALLIGRAPHY -> drawCalligraphyStampPreview(canvas, x, y, paint, angle)
            spec.shape == BrushShape.SQUARE -> {
                val half = paint.strokeWidth * 0.5f
                canvas.drawRect(x - half, y - half, x + half, y + half, Paint(paint).apply { style = Paint.Style.FILL })
            }
            spec.shape == BrushShape.AIRBRUSH && previewMode != BrushPreviewMode.TOOLBAR_ICON -> drawAirbrushStampPreview(canvas, x, y, paint)
            else -> {
                val fillPaint = Paint(paint).apply { style = Paint.Style.FILL }
                canvas.drawOval(
                    x - paint.strokeWidth * 0.5f,
                    y - paint.strokeWidth * 0.5f,
                    x + paint.strokeWidth * 0.5f,
                    y + paint.strokeWidth * 0.5f,
                    fillPaint
                )
            }
        }
    }

    private fun drawTextureStampPreview(
        canvas: Canvas,
        spec: BrushPreviewSpec,
        texture: Bitmap,
        paperTexture: Bitmap?,
        config: BrushStrokeConfig,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        if (
            spec.family == BrushBrowserCategory.SKETCHING &&
            spec.textureApplicationMode == BrushTextureApplicationMode.PER_STAMP &&
            (
                resolveBrushRenderProfile(config).isSketchProfile() ||
                    resolveBrushRenderProfile(config) == BrushRenderProfile.CHARCOAL
                )
        ) {
            drawSketchTextureStampPreview(canvas, texture, paperTexture, config, x, y, paint, angle)
            return
        }
        val stampSize = paint.strokeWidth.coerceAtLeast(1f)
        val half = stampSize * 0.5f
        val scale = stampSize / max(texture.width, texture.height).toFloat().coerceAtLeast(1f)
        val matrix = Matrix().apply {
            postTranslate(-texture.width / 2f, -texture.height / 2f)
            postScale(scale, scale)
            postRotate(Math.toDegrees(angle.toDouble()).toFloat())
            postTranslate(x, y)
        }
        val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (paint.alpha * textureInkAlphaFactor(config)).roundToInt().coerceIn(1, 255)
        }
        canvas.drawBitmap(texture, matrix, stampPaint)
        canvas.drawOval(x - half, y - half, x + half, y + half, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((paint.alpha * 0.16f).roundToInt().coerceIn(0, 255), 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        })
    }

    private fun drawSketchTextureStampPreview(
        canvas: Canvas,
        texture: Bitmap,
        paperTexture: Bitmap?,
        config: BrushStrokeConfig,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val gapRatio = resolvedGapRatio(config, paint.strokeWidth)
        val density = resolvedTipDensity(config, gapRatio = gapRatio)
        val textureDensity = resolvedTextureDensity(config)
        val stampSize = paint.strokeWidth.coerceAtLeast(1f)
        val scale = stampSize / max(texture.width, texture.height).toFloat().coerceAtLeast(1f)
        val graphiteShade = if (config.tiltResponseProfile == BrushTiltResponseProfile.GRAPHITE_SHADE) 0.34f else 0f
        val widthScale = 1f + graphiteShade * 0.38f
        val heightScale = (1f - graphiteShade * 0.1f).coerceAtLeast(0.78f)
        val scaledWidth = texture.width * scale * widthScale
        val scaledHeight = texture.height * scale * heightScale
        val bounds = RectF(
            x - scaledWidth * 0.5f,
            y - scaledHeight * 0.5f,
            x + scaledWidth * 0.5f,
            y + scaledHeight * 0.5f
        )
        val tipRotation = resolvedTipAngleRadians(config, BrushStylusSample.Neutral, angle, x, y)
        val matrix = Matrix().apply {
            postTranslate(-texture.width / 2f, -texture.height / 2f)
            postScale(scale * widthScale, scale * heightScale)
            postRotate(Math.toDegrees(tipRotation.toDouble()).toFloat())
            postTranslate(x, y)
        }
        val bodyAlpha = (paint.alpha * density * sketchBodyAlphaFactor(config)).roundToInt().coerceIn(1, 255)
        val edgeAlpha = (bodyAlpha * sketchEdgeAlphaFactor(config))
            .roundToInt()
            .coerceIn(1, 255)
        val graphiteColor = Color.argb(255, 248, 248, 244)

        val graphiteLayer = canvas.saveLayer(bounds, null)
        canvas.drawRect(
            bounds,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = graphiteColor
                alpha = bodyAlpha
                style = Paint.Style.FILL
                isDither = true
            }
        )
        canvas.drawBitmap(
            texture,
            matrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                isDither = true
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        canvas.restoreToCount(graphiteLayer)

        val coreAlpha = (bodyAlpha * sketchCoreAlphaFactor(config)).roundToInt().coerceIn(0, 255)
        if (coreAlpha > 0) {
            canvas.drawBitmap(
                texture,
                Matrix().apply {
                    postTranslate(-texture.width / 2f, -texture.height / 2f)
                    postScale(
                        scale * widthScale * sketchCoreWidthScale(config),
                        scale * heightScale * sketchCoreHeightScale(config)
                    )
                    postRotate(Math.toDegrees(tipRotation.toDouble()).toFloat())
                    postTranslate(x, y)
                },
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(graphiteColor, PorterDuff.Mode.SRC_IN)
                    alpha = coreAlpha
                    isDither = true
                }
            )
        }

        canvas.drawBitmap(
            texture,
            matrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(graphiteColor, PorterDuff.Mode.SRC_IN)
                alpha = edgeAlpha
                isDither = true
            }
        )
        val paperAlpha = (paint.alpha * textureDensity * resolvedTextureToneAlpha(config)).roundToInt().coerceIn(0, 255)
        if (paperAlpha <= 0 || paperTexture == null || config.textureApplicationMode != BrushTextureApplicationMode.PER_STAMP) {
            return
        }
        val checkpoint = canvas.saveLayer(bounds, null)
        canvas.drawRect(
            bounds,
            createSketchPreviewFillPaint(
                config = config,
                paperTexture = paperTexture,
                bounds = bounds,
                color = Color.argb(paperAlpha, 248, 248, 244),
                rotation = config.textureRotationAngle
            )
        )
        canvas.drawBitmap(
            texture,
            matrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        canvas.restoreToCount(checkpoint)
    }

    private fun createSketchPreviewFillPaint(
        config: BrushStrokeConfig,
        paperTexture: Bitmap?,
        bounds: RectF,
        color: Int,
        rotation: Float
    ): Paint {
        if (paperTexture == null || config.textureApplicationMode != BrushTextureApplicationMode.PER_STAMP) {
            return Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.FILL
            }
        }
        val shader = BitmapShader(paperTexture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val paperScale = (
            bounds.width().coerceAtLeast(bounds.height()) /
                max(paperTexture.width, paperTexture.height).toFloat().coerceAtLeast(1f) *
                config.textureScaleRatio.coerceIn(0.25f, 3f)
            ).coerceIn(0.14f, 2.2f)
        val matrix = Matrix().apply {
            setScale(paperScale, paperScale)
            if (rotation != 0f) {
                postRotate(rotation, 0f, 0f)
            }
            postTranslate(bounds.left * 0.37f, bounds.top * 0.37f)
        }
        shader.setLocalMatrix(matrix)
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
            colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            alpha = Color.alpha(color)
            style = Paint.Style.FILL
            isDither = true
        }
    }

    private fun drawSketchPaperAccent(
        canvas: Canvas,
        paperTexture: Bitmap,
        bounds: RectF
    ) {
        val accentBounds = RectF(
            bounds.left + bounds.width() * 0.08f,
            bounds.top + bounds.height() * 0.1f,
            bounds.right - bounds.width() * 0.08f,
            bounds.bottom - bounds.height() * 0.12f
        )
        canvas.drawRect(
            accentBounds,
            createSketchPreviewFillPaint(
                config = BrushStrokeConfig(
                    tool = DrawingTool.PEN,
                    shape = BrushShape.PENCIL,
                    size = accentBounds.width().coerceAtLeast(accentBounds.height()),
                    opacity = 1f,
                    flow = 1f,
                    hardness = 1f,
                    textureStrength = 1f,
                    spacing = 0f,
                    pressureSizeEnabled = false,
                    pressureOpacityEnabled = false,
                    hasTexture = true,
                    textureApplicationMode = BrushTextureApplicationMode.PER_STAMP
                ),
                paperTexture = paperTexture,
                bounds = accentBounds,
                color = Color.argb(24, 255, 255, 255),
                rotation = 0f
            )
        )
    }

    private fun drawCalligraphyStampPreview(
        canvas: Canvas,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val nibAngle = angle + Math.toRadians(45.0).toFloat()
        val halfWidth = (paint.strokeWidth * 0.45f).coerceAtLeast(0.75f)
        val offsetX = cos(nibAngle) * halfWidth
        val offsetY = sin(nibAngle) * halfWidth
        val shapePath = Path().apply {
            moveTo(x - offsetX, y - offsetY)
            lineTo(x + offsetX, y + offsetY)
            lineTo(x + offsetX * 0.4f, y + offsetY * 0.4f)
            lineTo(x - offsetX * 0.4f, y - offsetY * 0.4f)
            close()
        }
        canvas.drawPath(shapePath, Paint(paint).apply { style = Paint.Style.FILL; strokeWidth = 0f })
    }

    private fun drawCalligraphySegmentPreview(
        canvas: Canvas,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        paint: Paint
    ) {
        val dx = toX - fromX
        val dy = toY - fromY
        val angle = atan2(dy, dx)
        val nibAngle = angle + Math.toRadians(45.0).toFloat()
        val halfWidth = (paint.strokeWidth * 0.45f).coerceAtLeast(0.75f)
        val offsetX = cos(nibAngle) * halfWidth
        val offsetY = sin(nibAngle) * halfWidth
        val shapePath = Path().apply {
            moveTo(fromX - offsetX, fromY - offsetY)
            lineTo(fromX + offsetX, fromY + offsetY)
            lineTo(toX + offsetX, toY + offsetY)
            lineTo(toX - offsetX, toY - offsetY)
            close()
        }
        canvas.drawPath(shapePath, Paint(paint).apply { style = Paint.Style.FILL; strokeWidth = 0f })
    }

    private fun drawAirbrushStampPreview(
        canvas: Canvas,
        x: Float,
        y: Float,
        paint: Paint
    ) {
        repeat(8) { index ->
            val alpha = (paint.alpha * (0.12f + previewNoise(index + 83) * 0.12f)).roundToInt().coerceIn(8, 84)
            val radius = paint.strokeWidth * (0.16f + previewNoise(index + 41) * 0.22f)
            canvas.drawCircle(
                x + (previewNoise(index * 7 + 19) - 0.5f) * paint.strokeWidth * 0.55f,
                y + (previewNoise(index * 11 + 23) - 0.5f) * paint.strokeWidth * 0.55f,
                radius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(alpha, 248, 248, 244)
                    style = Paint.Style.FILL
                }
            )
        }
    }

    private fun previewPaintFor(
        spec: BrushPreviewSpec,
        state: BrushDynamicStrokeState
    ): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(state.alpha, 248, 248, 244)
            alpha = state.alpha
            style = Paint.Style.STROKE
            strokeCap = strokeCapForShape(spec.shape)
            strokeJoin = strokeJoinForShape(spec.shape)
            strokeWidth = state.strokeWidth * previewWidthScale(spec.previewKind)
        }
    }

    private fun strokeConfigFor(
        spec: BrushPreviewSpec,
        hasTexture: Boolean
    ): BrushStrokeConfig {
        return BrushStrokeConfig(
            tool = spec.tool,
            shape = spec.shape,
            size = spec.size,
            opacity = spec.opacity,
            flow = spec.flow,
            hardness = spec.hardness,
            textureStrength = spec.textureStrength,
            spacing = spec.spacing,
            pressureSizeEnabled = spec.pressureSizeEnabled,
            pressureOpacityEnabled = spec.pressureOpacityEnabled,
            hasTexture = hasTexture,
            textureApplicationMode = spec.textureApplicationMode,
            textureBlendMode = spec.textureBlendMode,
            tipDensity = spec.tipDensity,
            tiltResponseProfile = spec.tiltResponseProfile,
            adjustDensityByGap = spec.adjustDensityByGap,
            textureDensity = spec.textureDensity,
            textureEmphasizeDensity = spec.textureEmphasizeDensity,
            textureBrightness = spec.textureBrightness,
            textureContrast = spec.textureContrast,
            textureScaleRatio = spec.textureScaleRatio,
            textureRotationAngle = spec.textureRotationAngle,
            strokeIntervalMode = spec.strokeIntervalMode,
            fixedStrokeInterval = spec.fixedStrokeInterval,
            continuousSpraying = spec.continuousSpraying,
            tipAngleMode = spec.tipAngleMode,
            tipRepeatMethod = spec.tipRepeatMethod,
            engineProfile = spec.engineProfile
        )
    }

    private fun previewModeFor(kind: BrushPreviewKind): BrushPreviewMode {
        return when (kind) {
            BrushPreviewKind.LIVE_PREVIEW -> BrushPreviewMode.LIVE_PREVIEW
            BrushPreviewKind.TOOLBAR_ICON -> BrushPreviewMode.TOOLBAR_ICON
            else -> BrushPreviewMode.IDENTITY_PREVIEW
        }
    }

    private fun previewPressureAt(
        spec: BrushPreviewSpec,
        t: Float,
        previewMode: BrushPreviewMode
    ): Float {
        val clamped = t.coerceIn(0f, 1f)
        val body = sin(clamped * PI).toFloat().coerceAtLeast(0f)
        return when (previewProfileFor(spec, strokeConfigFor(spec, hasTexture = !spec.textureReference.isNullOrBlank()))) {
            BrushRenderProfile.TECHNICAL_PEN -> if (previewMode == BrushPreviewMode.IDENTITY_PREVIEW) 0.96f else 0.92f
            BrushRenderProfile.HB_SKETCH,
            BrushRenderProfile.DRAFT_2B,
            BrushRenderProfile.REAL_PENCIL,
            BrushRenderProfile.DRY_PENCIL,
            BrushRenderProfile.CHARCOAL -> 0.24f + body.pow(1.28f) * if (previewMode == BrushPreviewMode.LIVE_PREVIEW) 0.7f else 0.6f
            BrushRenderProfile.BRUSH_PEN,
            BrushRenderProfile.G_PEN,
            BrushRenderProfile.TURNIP_PEN,
            BrushRenderProfile.STUDIO_BRUSH -> 0.14f + body.pow(0.66f) * 0.82f
            BrushRenderProfile.MARKER_FILL,
            BrushRenderProfile.DRY_MARKER -> 0.54f + body.pow(0.9f) * 0.34f
            BrushRenderProfile.SCRIPT_NIB -> 0.3f + body.pow(0.82f) * 0.62f
            BrushRenderProfile.CLEAN_LINER -> 0.7f + body.pow(0.92f) * 0.24f
        }.coerceIn(0.05f, 1f)
    }

    private fun previewStrokePath(
        bounds: RectF,
        spec: BrushPreviewSpec,
        previewMode: BrushPreviewMode
    ): Path {
        val variant = previewVariant(spec)
        return when (previewProfileFor(spec, strokeConfigFor(spec, hasTexture = !spec.textureReference.isNullOrBlank()))) {
            BrushRenderProfile.HB_SKETCH,
            BrushRenderProfile.DRAFT_2B,
            BrushRenderProfile.REAL_PENCIL,
            BrushRenderProfile.DRY_PENCIL,
            BrushRenderProfile.CHARCOAL -> heroPath(bounds, variant, 0.72f, 0.36f, 0.7f, 0.42f)
            BrushRenderProfile.SCRIPT_NIB -> heroPath(bounds, variant, 0.67f, 0.28f, 0.72f, 0.34f)
            BrushRenderProfile.MARKER_FILL,
            BrushRenderProfile.DRY_MARKER -> heroPath(bounds, variant, 0.66f, 0.42f, 0.64f, 0.44f)
            BrushRenderProfile.TECHNICAL_PEN -> heroPath(bounds, variant, 0.58f, 0.49f, 0.57f, 0.46f)
            BrushRenderProfile.BRUSH_PEN,
            BrushRenderProfile.G_PEN,
            BrushRenderProfile.TURNIP_PEN,
            BrushRenderProfile.STUDIO_BRUSH -> heroPath(bounds, variant, 0.66f, 0.34f, 0.64f, 0.38f)
            BrushRenderProfile.CLEAN_LINER -> {
                if (previewMode == BrushPreviewMode.TOOLBAR_ICON) heroPath(bounds, variant, 0.6f, 0.46f, 0.6f, 0.43f)
                else heroPath(bounds, variant, 0.59f, 0.44f, 0.57f, 0.43f)
            }
        }
    }

    private fun previewWidthScale(kind: BrushPreviewKind): Float {
        return when (kind) {
            BrushPreviewKind.TOOLBAR_ICON -> 0.9f
            BrushPreviewKind.LIVE_PREVIEW -> 0.96f
            else -> 0.92f
        }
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

    private fun previewProfileFor(
        spec: BrushPreviewSpec,
        config: BrushStrokeConfig
    ): BrushRenderProfile {
        return spec.engineProfile ?: resolveBrushRenderProfile(config)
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
        fun accentFor(category: BrushBrowserCategory): Int {
            return when (category) {
                BrushBrowserCategory.FAVORITES -> Color.rgb(255, 196, 87)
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
            preset.effectiveBrushTipReference()?.contains("pencil", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
            preset.effectiveBrushTipReference()?.contains("graphite", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
            preset.effectiveBrushTipReference()?.contains("charcoal", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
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
    val normalized = (reference.ifBlank { name }).lowercase()
    return when {
        "ink" in normalized || "leather" in normalized -> BrushTexturePreviewSubtype.INK_TIP
        "pencil" in normalized || "grain" in normalized || "concrete" in normalized || "polystyrene" in normalized -> BrushTexturePreviewSubtype.PENCIL_GRAIN
        "charcoal" in normalized || "bark" in normalized || "rock" in normalized -> BrushTexturePreviewSubtype.CHARCOAL_EDGE
        "water" in normalized || "wash" in normalized -> BrushTexturePreviewSubtype.WASH
        source == BrushTextureSource.IMPORTED -> BrushTexturePreviewSubtype.IMPORTED
        else -> BrushTexturePreviewSubtype.GENERIC
    }
}

fun resolveStrokePersonality(
    family: BrushBrowserCategory,
    textureSubtype: BrushTexturePreviewSubtype,
    source: BrushTextureSource?
): BrushStrokePersonality {
    return when {
        source == BrushTextureSource.IMPORTED && textureSubtype == BrushTexturePreviewSubtype.IMPORTED -> BrushStrokePersonality.IMPORTED
        source == BrushTextureSource.IMPORTED -> when (textureSubtype) {
            BrushTexturePreviewSubtype.PENCIL_GRAIN,
            BrushTexturePreviewSubtype.CHARCOAL_EDGE -> BrushStrokePersonality.SKETCH
            BrushTexturePreviewSubtype.WASH -> BrushStrokePersonality.MARKER
            else -> BrushStrokePersonality.IMPORTED
        }

        family == BrushBrowserCategory.SKETCHING -> BrushStrokePersonality.SKETCH
        family == BrushBrowserCategory.CALLIGRAPHY -> BrushStrokePersonality.CALLIGRAPHY
        family == BrushBrowserCategory.MARKERS -> BrushStrokePersonality.MARKER
        textureSubtype == BrushTexturePreviewSubtype.PENCIL_GRAIN || textureSubtype == BrushTexturePreviewSubtype.CHARCOAL_EDGE -> BrushStrokePersonality.SKETCH
        textureSubtype == BrushTexturePreviewSubtype.WASH -> BrushStrokePersonality.MARKER
        textureSubtype == BrushTexturePreviewSubtype.INK_TIP -> BrushStrokePersonality.INKING
        textureSubtype == BrushTexturePreviewSubtype.GENERIC -> BrushStrokePersonality.TEXTURED
        family == BrushBrowserCategory.TEXTURES || family == BrushBrowserCategory.IMPORTED -> BrushStrokePersonality.TEXTURED
        else -> BrushStrokePersonality.INKING
    }
}

private fun RectF.insetCopy(dx: Float, dy: Float): RectF {
    return RectF(left + dx, top + dy, right - dx, bottom - dy)
}
