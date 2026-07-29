package com.animation.libelulart.model

/**
 * Sprint 5 (D-8): one-handle cubic dynamics curve (legacy pressure curve shape).
 * Control point (x,y) in unit square maps input 0..1 → output 0..1.
 */
data class DynamicsCurve(
    val x: Float = 0.5f,
    val y: Float = 0.5f
) {
    fun evaluate(input: Float): Float = evaluateBezierUnit(input, x, y)

    companion object {
        val LINEAR = DynamicsCurve(0.5f, 0.5f)

        /**
         * Quadratic Bézier through (0,0), (ctrlX, ctrlY), (1,1) — same math as
         * [com.animation.libelulart.ui.canvas.DrawingView] pressure curve.
         */
        fun evaluateBezierUnit(x: Float, ctrlX: Float, ctrlY: Float): Float {
            val input = x.coerceIn(0f, 1f)
            val cx = ctrlX.coerceIn(0f, 1f)
            val cy = ctrlY.coerceIn(0f, 1f)
            val a = 1f - 2f * cx
            val b = 2f * cx
            val c = -input
            val t: Float = if (kotlin.math.abs(a) < 1e-4f) {
                if (kotlin.math.abs(b) > 1e-4f) input / b else input
            } else {
                val disc = b * b - 4f * a * c
                if (disc < 0f) {
                    input
                } else {
                    val sqrt = kotlin.math.sqrt(disc)
                    val t1 = (-b + sqrt) / (2f * a)
                    val t2 = (-b - sqrt) / (2f * a)
                    when {
                        t1 in 0f..1f -> t1
                        t2 in 0f..1f -> t2
                        else -> input
                    }
                }
            }
            val clamped = t.coerceIn(0f, 1f)
            val u = 1f - clamped
            // B(t) y: (1-t)^2 * 0 + 2(1-t)t * cy + t^2 * 1
            return (2f * u * clamped * cy + clamped * clamped).coerceIn(0f, 1f)
        }
    }
}

enum class DynamicsChannel(val labelEs: String) {
    SIZE("Tamaño"),
    OPACITY("Opacidad"),
    FLOW("Flow"),
    SCATTER("Scatter"),
    ROTATION("Rotación")
}

/**
 * Sprint5 D-12 / D-13: pure per-stamp jitter math (unit-testable, no Android deps).
 *
 * All random inputs are in 0..1 (caller supplies [Random.nextFloat] or fixed seeds).
 */
object StampJitter {
    /**
     * D-12: jitter HSV channels.
     * - [hueJitter] 0..1 → ±180° at full
     * - [satJitter] / [lumJitter] 0..1 → ±1.0 in sat/value at full
     */
    fun jitterHsv(
        hue: Float,
        sat: Float,
        value: Float,
        hueJitter: Float,
        satJitter: Float,
        lumJitter: Float,
        rHue: Float,
        rSat: Float,
        rLum: Float
    ): FloatArray {
        var h = hue
        var s = sat.coerceIn(0f, 1f)
        var v = value.coerceIn(0f, 1f)
        val hj = hueJitter.coerceIn(0f, 1f)
        val sj = satJitter.coerceIn(0f, 1f)
        val lj = lumJitter.coerceIn(0f, 1f)
        if (hj > 0f) {
            val delta = (rHue.coerceIn(0f, 1f) - 0.5f) * 2f * hj * 180f
            h = ((h + delta) % 360f + 360f) % 360f
        }
        if (sj > 0f) {
            s = (s + (rSat.coerceIn(0f, 1f) - 0.5f) * 2f * sj).coerceIn(0f, 1f)
        }
        if (lj > 0f) {
            v = (v + (rLum.coerceIn(0f, 1f) - 0.5f) * 2f * lj).coerceIn(0f, 1f)
        }
        return floatArrayOf(h, s, v)
    }

    /** D-13: size multiplier in ~[1-j, 1+j], clamped. */
    fun sizeScale(sizeJitter: Float, random01: Float): Float {
        val j = sizeJitter.coerceIn(0f, 1f)
        if (j <= 0f) return 1f
        return (1f + (random01.coerceIn(0f, 1f) - 0.5f) * 2f * j).coerceIn(0.15f, 2.5f)
    }

    /** D-13: angle offset in radians; full jitter = ±π. */
    fun angleOffsetRad(rotationJitter: Float, random01: Float): Float {
        val j = rotationJitter.coerceIn(0f, 1f)
        if (j <= 0f) return 0f
        return (random01.coerceIn(0f, 1f) - 0.5f) * 2f * j * Math.PI.toFloat()
    }

    /**
     * D-13: XY offset in bitmap space.
     * [scatterAmount] × [scatterDynamics] scale max offset ≈ 1.25 × brush width.
     */
    fun scatterOffset(
        scatterAmount: Float,
        scatterDynamics: Float,
        brushWidth: Float,
        rX: Float,
        rY: Float
    ): Pair<Float, Float> {
        val amp = scatterAmount.coerceIn(0f, 1f) * scatterDynamics.coerceIn(0f, 1f)
        if (amp <= 0.001f) return 0f to 0f
        val maxOffset = brushWidth.coerceAtLeast(1f) * amp * 1.25f
        val ox = (rX.coerceIn(0f, 1f) - 0.5f) * 2f * maxOffset
        val oy = (rY.coerceIn(0f, 1f) - 0.5f) * 2f * maxOffset
        return ox to oy
    }

    fun clampStampCount(count: Int): Int = count.coerceIn(1, 8)
}
