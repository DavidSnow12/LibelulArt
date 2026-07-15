package com.animation.libelulart.ui.theme

import androidx.compose.ui.graphics.Color

// === Dark Theme - Procreate Dreams Inspired ===

// Accent - Pink/Red (matching Procreate Dreams)
val AccentPink = Color(0xFFFF3B6F)
val AccentPinkLight = Color(0xFFFF6B8A)
val AccentPinkDark = Color(0xFFCC2D58)

// === Dark palette ===
val DarkBackground = Color(0xFF1C1C1E)
val DarkSurface = Color(0xFF2C2C2E)
val DarkSurfaceVariant = Color(0xFF3A3A3C)
val DarkPanel = Color(0xFF252528)

val TextPrimaryDark = Color(0xFFFFFFFF)
val TextSecondaryDark = Color(0xFFAEAEB2)
val TextDimmedDark = Color(0xFF636366)

val TimelineBackgroundDark = Color(0xFF1C1C1E)
val TimelineFrameBorder = Color(0xFF48484A)
val TimelineSelectedFrame = Color(0xFFFF3B6F)
val TimelineTrackDark = Color(0xFF2C2C2E)

val ToolActiveDark = Color(0xFFFF3B6F)
val ToolInactiveDark = Color(0xFF8E8E93)
val ToolBackgroundDark = Color(0xFF2C2C2E)

val SliderTrackDark = Color(0xFF3A3A3C)

// === Light palette (20.1) ===
val LightBackground = Color(0xFFFAFAFA)
val LightSurface = Color(0xFFE5E5EA)
val LightSurfaceVariant = Color(0xFFD1D1D6)
val LightPanel = Color(0xFFF2F2F7)

val TextPrimaryLight = Color(0xFF1C1C1E)
val TextSecondaryLight = Color(0xFF636366)
val TextDimmedLight = Color(0xFF8E8E93)

val TimelineBackgroundLight = Color(0xFFE5E5EA)
val TimelineTrackLight = Color(0xFFD1D1D6)

val ToolActiveLight = Color(0xFFFF3B6F)
val ToolInactiveLight = Color(0xFF8E8E93)
val ToolBackgroundLight = Color(0xFFD1D1D6)

val SliderTrackLight = Color(0xFFD1D1D6)

// === Theme-neutral tokens (same in both themes) ===
val CanvasWhite = Color(0xFFF5F5F5)
val CanvasBorder = Color(0xFF48484A)
val OnionSkinPrevious = Color(0xFFFF6B8A)
val OnionSkinNext = Color(0xFF6BCB77)
val SliderThumb = Color(0xFFFFFFFF)
val DividerColor = Color(0xFF48484A)
val RecordRed = Color(0xFFFF3B30)
val AudioTeal = Color(0xFF4DD0E1)
val AudioTealDim = Color(0xFF37474F)

// === Deprecated: old names kept for callers (refer to dark palette) ===
@Deprecated("Use TextPrimaryDark", ReplaceWith("TextPrimaryDark"))
val TextPrimary: Color get() = TextPrimaryDark
@Deprecated("Use TextSecondaryDark", ReplaceWith("TextSecondaryDark"))
val TextSecondary: Color get() = TextSecondaryDark
@Deprecated("Use TextDimmedDark", ReplaceWith("TextDimmedDark"))
val TextDimmed: Color get() = TextDimmedDark
@Deprecated("Use TimelineTrackDark", ReplaceWith("TimelineTrackDark"))
val TimelineTrack: Color get() = TimelineTrackDark
@Deprecated("Use ToolActiveDark", ReplaceWith("ToolActiveDark"))
val ToolActive: Color get() = ToolActiveDark
@Deprecated("Use ToolInactiveDark", ReplaceWith("ToolInactiveDark"))
val ToolInactive: Color get() = ToolInactiveDark
@Deprecated("Use ToolBackgroundDark", ReplaceWith("ToolBackgroundDark"))
val ToolBackground: Color get() = ToolBackgroundDark
@Deprecated("Use SliderTrackDark", ReplaceWith("SliderTrackDark"))
val SliderTrack: Color get() = SliderTrackDark
@Deprecated("Use TimelineBackgroundDark", ReplaceWith("TimelineBackgroundDark"))
val TimelineBackground: Color get() = TimelineBackgroundDark