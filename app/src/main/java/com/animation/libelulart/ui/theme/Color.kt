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
val DividerColor = Color(0xFF48484A)

val TextPrimaryDark = Color(0xFFFFFFFF)
val TextSecondaryDark = Color(0xFFAEAEB2)
val TextDimmedDark = Color(0xFF636366)

val TimelineBackgroundDark = DarkBackground
val TimelineFrameBorder = DividerColor
val TimelineSelectedFrame = Color(0xFFFF3B6F)
val TimelineTrackDark = DarkSurface

val ToolActiveDark = Color(0xFFFF3B6F)
val ToolInactiveDark = Color(0xFF8E8E93)
val ToolBackgroundDark = DarkSurface

val SliderTrackDark = DarkSurfaceVariant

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
val CanvasBorder = DividerColor
val OnionSkinPrevious = Color(0xFFFF6B8A)
val OnionSkinNext = Color(0xFF6BCB77)
val SliderThumb = Color(0xFFFFFFFF)
val RecordRed = Color(0xFFFF3B30)
val AudioTeal = Color(0xFF4DD0E1)
val AudioTealDim = Color(0xFF37474F)

// === Semantic tokens for hardcoded colors found across UI ===
val ErrorRed = Color(0xFFFF8A80)
val ErrorRedDim = Color(0x33FF8A80)
val ErrorRedBorder = Color(0x66FF8A80)
val WarmAccent = Color(0xFFE1A36C)
val WarmAccentDark = Color(0xFFF09A54)
val BlueAccent = Color(0xFF5798FF)
val PlaceholderGradientEnd = Color(0xFF1E1E22)
val LightDivider = Color(0xFFD1D1D6)
val LightGrayText = Color(0xFF8E8E93)
val MidGray = Color(0xFF636366)
val DarkDivider = DividerColor
val SurfaceDeep = Color(0xFF232427)
val LightSurfaceBright = Color(0xFFF8F8F5)
val LightSurfaceBorder = Color(0xFFE5E5EA)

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