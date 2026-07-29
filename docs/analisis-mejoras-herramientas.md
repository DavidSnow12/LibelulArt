# LibelulArt — Análisis exhaustivo de mejoras a las herramientas ya implementadas

> Fecha: 2026-07-28
> Método: auditoría de código fuente de 15+ archivos (DrawingView, BrushStateCoordinator, Timeline.kt, TimelineStateCoordinator, TimelineLayoutEngine, PlaybackStateCoordinator, CameraMath, AnimationExporter, WorkspaceCompositor, Mp4Exporter, AlphaVideoExporter, AudioTrackMuxer, ProjectFileRepository, AnimationScreen, TopToolbar, BrushSettingsDropdown, ColorSpectrumControls, ScenesDialog, ExportDialog, TextLayerEditorDialog, StoryboardPanel, DrawingCanvas, theme, strings).
> Cobertura: 4 dominios — motores de dibujo, timeline/animación, exportación/persistencia, UI/UX.
> Hallazgos totales: **91 oportunidades** (37 P0, 32 P1, 22 P2) con referencias `file:line`.
> Las auditorías previas (Fase 18, 19, 22) ya están completadas — este análisis se centra en herramientas **ya implementadas** que pueden elevar su calidad.
>
> **Progreso 2026-07-29**: Sprint 0 + Sprint 1 + Sprint 2 (timeline pro) en código.
> - Sprint 0 ✅: D-1, D-6, E-2, T-3, T-7, U-1, U-3, U-13
> - Sprint 1 ✅: D-2, D-3, D-4, D-5, D-7, D-19, D-20, D-21, D-24
> - Sprint 2 ✅: T-1, T-2, T-4, T-5, T-15, T-26 (Timeline split completo)
> - Sprint 3 ✅: E-1 WorkManager+FG, E-3…E-9, E-11 (oversample cámara)
> - Sprint 4 ✅/parcial: U-2 tema claro real, U-4 harmony strip, U-5 multi-select + grupos carpetas, U-6 17 blend modes, U-7 a11y, U-16 toolbar compact, U-18 settings sheet
> - U-9 ✅: brush browser search + tags + favorites + sort
> - U-11 ✅: reference image overlay (tracing) con opacidad / underlay-onTop
> - U-14 ✅: magnifier loupe + eyedropper toolbar
> - U-10 ✅: brush live preview animado (stroke progress loop)
> - U-15 ✅: drag-and-drop import (proyecto / imagen / audio / fuente)
> - T-6 ✅: camera ease Bézier + per-axis (zoom/rot) overrides
> - T-26 ✅: Timeline split (Header/Ruler/Camera/Audio/Surface/Navigation/Footer)
> - U-12 ✅: radial quick menu (toolbar ◎ + two-finger hold)
> - U-17 ✅: long-press tooltips + keyboard shortcuts
> - U-20 ✅: mojibake fix (Transform HUD + timeline UI strings)
> - U-8 ✅: preview TTF real en editor de texto
> - U-19 ✅: i18n editor/layers/export/vector stroke (ES+EN resources)
> - Sprint 5 ✅: D-8…D-18 + D-22 (alpha lock, selection modes, wand, gradient)
> - E-12 ✅: chapters FFMETADATA desde markers
> - U-21 ✅: storyboard multi-select + swipe-delete
> - U-22 ✅: thumbnails con contentVersion freshness
> - D-23 ✅: Numeric Transform UI (X/Y/°/% + nudges en Transform HUD)
> - D-25 ✅: Eyedropper sample size 1×1 / 3×3 / 5×5 / 11×11
> - D-26 ✅: Loupe sharp + kernel overlay + size label
> - D-27 ✅: inset/expand numérico de máscara de selección
> - D-29 ✅: rotación viewport 2-dedos + T-9 fit selection
> - Dominio D ✅ cerrado (D-1…D-37; D-30 diferido por arquitectura software)
> - Dominio T ✅ cerrado (T-1…T-26)
> - Dominio E ✅ cerrado (E-1…E-25; Drive vía SAF/share, sin SDK nativo)
> - Dominio U ✅ cerrado (U-1…U-22)
> - **Hallazgos del análisis: 110/110 cubiertos** (1 ⏭️ intencional: D-30 GPU)

---

## Estado actual de las herramientas (resumen)

| Herramienta | Estado actual | Madurez |
|---|---|---|
| PEN / BRUSH / ERASER | Motor unificado con EMA + Lazy Mouse, curva Bézier 1-punto, 6 BrushShape | Buena, sin dynamics avanzadas |
| FILL | Flood fill scanline 4-conectado, tolerance=30 hardcodeado, closed-region heuristic | Básico |
| LASSO | Solo freehand, captura con `clipPath` binario, sin anti-alias | Básico |
| TRANSFORM | 3 handles (PIVOT/SCALE/ROTATE) + 4 corners + 4 edges free-deform, 2-finger combined | Bueno, sin numeric input |
| EYEDROPPER | Boolean flag, sample 1×1, walk visible-above→current→below | Básico |
| Camera perform | Keyframes (pan/zoom/rot), 5 interpolaciones predefinidas, lane cian | Bueno |
| Onion skin | Cache + renderer, prev/next opacidad/color, silhouette | Bueno, sin per-scene |
| Timeline blocks | Drag/resize/ripple on/off, multi-select, audio blocks native | Excelente |
| Markers | Modelo + persistencia + carril diamantes | Bueno, sin UI de edición |
| Audio | Import, waveform adaptativo, scrub AudioTrack+PCM, AAC muxer | Excelente |
| Export | MP4 / GIF / PNG-seq / Alpha HEVC, bitrate/dims manual, audio mix | Muy bueno, sin presets |

---

# A) MOTOR DE DIBUJO Y HERRAMIENTAS DE LIENZO

## A.1 Resumen crítico

`DrawingView.kt` (3372 líneas) usa `renderOnto` con `isAntiAlias = false` y `isFilterBitmap = false` en `TiledLayerRaster.kt:208-217`, lo cual es correcto para el compositado de tiles cacheados pero **degrada** cualquier transformación de selección. `stampSelection @ DrawingView.kt:3190` pasa `paint = null` a `drawBitmapTransformed`, así que cualquier rotación/escala de selección produce bordes pixelados (bug de calidad Nº1 del dominio).

## A.2 Oportunidades (Dominio dibujo)

| # | Pri | Título | file:line | Complejidad |
|---|---|---|---|---|
| **D-1** | **P0** | ✅ Activar `FILTER_BITMAP_FLAG` + `ANTI_ALIAS` en stamp de transformaciones | `selectionStampPaint` + stamp path | **S** |
| **D-2** | **P0** | ✅ Exponer Fill tolerance en UI | `BrushSettings.fillTolerance` + `BrushTuningPanel` | S-M |
| **D-3** | **P0** | ✅ Agregar Lasso poligonal / rectangular / elíptico | `LassoShape` + `DrawingView` geometric path | M |
| **D-4** | **P0** | ✅ Anti-alias en máscara de captura de selección | `captureSelection` DST_IN + `clearPath` DST_OUT AA | M |
| **D-5** | **P0** | ✅ Hardness / opacidad para borrador (DST_OUT con flow) | `eraserHardness` + soft radial stamps | M |
| **D-6** | **P0** | ✅ Pivot fuera del bounding de selección | clamp removido (Sprint0) | **S** |
| **D-7** | **P0** | ✅ Fill "Sample Merged" + conectividad 8-colindante | `fillSampleMerged` / `fillEightConnected` | M |
| **D-8** | **P0** | ✅ Multi-canal size/opacity/flow/scatter/rot (editor + persistencia) | `DynamicsCurve` + `BrushTuningPanel` + DrawingView | **L** |
| **D-9** | **P0** | ✅ Velocity → size amount | `DrawingView` velocityNorm + `velocitySizeAmount` | M |
| **D-10** | P1 | ✅ Tilt → size (AXIS_TILT) | `DrawingView` tiltNorm + `tiltSizeAmount` | M |
| **D-11** | P1 | ✅ Blend mode por trazo (pen/brush stamps) | `strokeBlendMode` + DrawingView paint | M |
| **D-12** | P1 | ✅ Color jitter (hue/sat/lum por stamp) | `StampJitter` + `BrushTuningPanel` + drawStamp | **S** |
| **D-13** | P1 | ✅ Shape dynamics: size/rotation/scatter jitter + stamp count | `StampJitter` + scatterAmount + drawStamp multi | M |
| **D-14** | P1 | ✅ Smudge (pickup + redeposit a lo largo del trazo) | `DrawingTool.SMUDGE` + strength | **L** |
| **D-15** | P1 | ✅ Alpha Lock por capa (SRC_ATOP) | `Layer.isAlphaLocked` + `αL` panel + DrawingView | M |
| **D-16** | P1 | ✅ Modos selección Replace/Add/Subtract/Intersect | `SelectionCombineMode` + captureSelection | M |
| **D-17** | P1 | ✅ Magic Wand (selección por rango de color) | `DrawingTool.MAGIC_WAND` + flood mask | M-L |
| **D-18** | P1 | ✅ Gradient fill linear/radial (drag) | `FillStyle` + applyGradientFill | M |
| **D-19** | P1 | ✅ Palm rejection / stylus-tool filtering | window post-stylus finger ignore | **S** |
| **D-20** | P1 | ✅ Stylus button side-switch (eraser) | inverted tip + `BUTTON_STYLUS_PRIMARY` → eraser override | **S** |
| **D-21** | P1 | ✅ Path Simplify (min-distance sample skip) | `pathSimplifyMinDistancePx` en stroke MOVE | **S** |
| **D-22** | P1 | ✅ Stroke vectorization / re-edit (sample log + undo+replay color/size/opacity) | `VectorStroke` + editor ↺ / tecla V | **L** |
| **D-23** | P1 | ✅ Numeric Transform UI (X/Y/rot/scale + flips) | `SelectionNumericTransform` + Transform HUD numérico | M |
| **D-24** | P1 | ✅ Stroke-history scrubbing (2-finger slide undo) | 2-finger horizontal scrub vs pan/zoom | **S** |
| **D-25** | P2 | ✅ Eyedropper sample size (1×1 / 3×3 / 5×5 / 11×11) | `ColorSample` + long-press gotero | **S** |
| **D-26** | P2 | ✅ Eyedropper magnifier loupe (sharp + kernel box) | `drawLoupe` nearest-neighbor + overlay | M |
| **D-27** | P2 | ✅ Numeric inset/expand de máscara (⊖/⊕ en Transform HUD) | `SelectionMaskMorph` + expand/contractSelectionMask | M |
| **D-28** | P2 | ✅ Pluma Bézier por nodos (toques + commit) MVP | `bezierPenMode` + Catmull bake | **L** |
| **D-29** | P2 | ✅ Rotación del viewport por gesto (2-finger twist) | `postRotate` + angle delta | **S** |
| **D-30** | P2 | ⏭️ GPU path diferido (pipeline software intencional para pixel-perfect) | N/A en arquitectura actual | **L** |
| **D-31** | P2 | ✅ Paint-pool en drawStamp / createDynamicPaint | `dynamicPaintPool` + stamp pools | **S** |
| **D-32** | P2 | ✅ Catmull-Rom densify + RDP en samples | `StrokePathMath` + pathSmoothAmount | S-M |
| **D-33** | P2 | ✅ Wet edge dilate (soft radial alpha) | `wetEdge` + airbrush/brush_pen auto | M |
| **D-34** | P2 | ✅ Dual-brush companion stamp | `dualBrushAmount` second softer stamp | **L** |
| **D-35** | P2 | ✅ Lazy Mouse pull-string | `StrokePathMath.pullString` + stabilization | **S** |
| **D-36** | P2 | ✅ Cursor hover preview (mouse) | `onHoverEvent` brush ring | **S** |
| **D-37** | P2 | ✅ Long-press durante draw → eyedropper | 450ms hold cancels stroke + pick | **S** |

---

# B) TIMELINE Y ANIMACIÓN

## B.1 Resumen crítico

`Timeline.kt` pesa 3671 líneas con surface completa, ruler, marker/camera/audio lane, range-overlay y menú long-press. La file se beneficia de extracciones paralelas antes que cualquier mejora UI nueva. La Fase 4 "Ripple proporcional" sigue pendiente: `isTimelineRippleMode` solo empuja `timeIndex`, nunca recalcula `durationMultiplier`. No hay infra de snapping compartida (markers/audio/keyframes/playhead). El playback usa `delay(1000/fps)` sin corrección de drift. Las onion settings son globales, no por escena.

## B.2 Oportunidades (Dominio timeline/animación)

| # | Pri | Título | file:line | Complejidad |
|---|---|---|---|---|
| **T-1** | **P0** | ✅ Ripple proporcional en resize multi-bloque | `applyResizeDelta` proportional share | **L** |
| **T-2** | **P0** | ✅ Infraestructura de snapping (markers/audio/keys/edges) | `TimelineSnapEngine` + block drag + camera | M |
| **T-3** | **P0** | ✅ Timecode SMPTE + modo frames/seconds | `TimecodeDisplayMode` + long-press timestamp | **S** |
| **T-4** | **P0** | ✅ AB / Loop-range brackets durante playback | `isLoopRangeEnabled` + chip Loop AB | M |
| **T-5** | **P0** | ✅ Onion skin per-scene + always-on-top + color-match-line | `Scene.onionSkinSettings` + DrawingView | M-L |
| **T-6** | **P0** | ✅ Camera cubic-bezier ease editor + per-axis zoom/rot overrides | `CameraMath` + `CameraEaseEditorDialog` + keyframe JSON | **L** |
| **T-7** | **P0** | ✅ Toggle "Audio scrub audition" (silenciar scrubbing) | chip Scrub On/Off en timeline | **S** |
| **T-8** | P1 | ✅ Lista editable de marcadores + exportación MP4 chapters | `TimelineMarkerLane` + `ExportChapterBuilder` + chip Marcador | M |
| **T-9** | P1 | ✅ Fit-to-window / fit-to-selection | `positionCanvasAtHome` + `fitSelectionInView` + HUD | **S** |
| **T-10** | P1 | ✅ Color labels por block + copy/paste atributos | `labelColor` + Copiar/Pegar attr | S (color) / M (clipboard) |
| **T-11** | P1 | ✅ Marquee box: pre-selección live + toggle Toca/Enci | `TimelineBoxSelectionMode` + live preview + chip | S-M |
| **T-12** | P1 | ✅ Unificar zoom limits en `TimelineZoomLimits` | `TimelineMetrics.TimelineZoomLimits` + clamp en `Timeline` | S-M |
| **T-13** | P1 | ✅ Frame-thumbnail quality por detailMode (22%/12%/6%) | `FrameThumbnail` scale por mode | S-M |
| **T-14** | P1 | ✅ Playback con wall-clock anchor (no drift) + step+play mode | `PlaybackStateCoordinator` wall-clock | **S** |
| **T-15** | P1 | ✅ Camera keyframe drag: colisión con slot ocupado + warning | `moveCameraKeyframe` nearest-free + feedback | **S** |
| **T-16** | P1 | ✅ Split-at-playhead (bloques dibujo y audio) | `splitBlockAtPlayhead` + chip Split | M |
| **T-17** | P2 | ✅ Marker long-press → menú editar (no solo delete) | `MarkerEditDialog` name/color/delete | **S** |
| **T-18** | P2 | ✅ Onion range 0-20 + toggle "Keyframes only" | onion sliders + `keyframesOnly` | **S** |
| **T-19** | P2 | ✅ Ruler dual-row (timecode cuando slotWidthPx < 9f) | `dualRowTimecode` + `RULER_HEIGHT_DUAL` | **S** |
| **T-20** | P2 | ✅ Waveform: downsample ≤80 + Path único por clip | `downsamplePeaksMax` + Path envelope | S-M |
| **T-21** | P2 | ✅ Playhead find arrows cuando está off-edge + nav-scroll | `scrollPlayheadIntoView` + ◀/▶ | **S** |
| **T-22** | P2 | ✅ FPS medido/objetivo (no solo estático) | `measuredFps` EWMA en footer | **S** |
| **T-23** | P2 | ✅ Camera lane siempre visible (5dp collapsed invite) | `CAMERA_LANE_COLLAPSED_HEIGHT` | **S** |
| **T-24** | P2 | ✅ Auto-scroll proporcional al lane count | step × (1 + lanes×0.12) | **S** |
| **T-25** | P2 | ✅ Range handles ≥44×44dp touch target | `TIMELINE_MIN_TOUCH_TARGET` hit pad | **S** |
| **T-26** | **P0** | ✅ Split arquitectural: Header/Ruler/Marker/Camera/Audio/Surface/Navigation/Footer | `ui/timeline/*` + `TimelineMetrics` + snap | M (5 splits) |

---

# C) EXPORTACIÓN Y PERSISTENCIA

## C.1 Resumen crítico

El pipeline actual materializa **todos** los frames en RAM antes de codificar (`FrameRenderUtils.kt:63-92` con `out.copy(ARGB_8888, false)` por frame), limitando exports 4K a pocos cientos de frames antes de OOM. No hay foreground service ni WorkManager, no hay progress ni cancel confiables. La mix de audio es **mono fijo 44.1 kHz / 96 kbps** sin warnings cuando un clip falla. `Mp4Exporter` en timeout suelta `IllegalStateException` pero deja el .mp4 parcial en disco como si estuviera completo. No hay presets (solo 720/1080/4K), no hay aspect-ratio fit/cover/stretch/matte, no hay Quick Export. `outputFps ≠ sourceFps` no interpola cámara (sólo repite frames).

## C.2 Oportunidades (Dominio export/persistencia)

| # | Pri | Título | file:line | Complejidad |
|---|---|---|---|---|
| **E-1** | **P0** | ✅ WorkManager foreground worker + progreso % + cancel UI | `ExportWorker` + `ExportSessionStore` + overlay | M-L |
| **E-2** | **P0** | ✅ Borrar MP4 parcial tras timeout/exception (no dejar file roto) | `Mp4Exporter` + `AlphaVideoExporter` cleanup | **S** |
| **E-3** | **P0** | ✅ Audio mix: warnings en `ExportResult` + `AudioTrackMuxer.consumeWarnings` | muxer + AnimationExporter | M |
| **E-4** | **P0** | ✅ `audioProjectIdHint` mandatory + warnings si falta archivo | ExportDialog + ExportCoordinator + AnimationExporter | S-M |
| **E-5** | **P0** | ✅ Probe alpha dual-pass + cache SharedPreferences | `AlphaVideoCapabilityProbe` | M |
| **E-6** | **P0** | ✅ Stream frames (`ExportFrameProvider`) en MP4 (GIF/Alpha aún materializan) | `FrameRenderUtils` + `Mp4Exporter` | **L** |
| **E-7** | P1 | ✅ Export quick presets (IG/YT/GIF/Proxy + 720/1080/4K) | `ExportQuickPreset` + dialog chips | M |
| **E-8** | P1 | ✅ FitMode CONTAIN/COVER/STRETCH/ORIGINAL en normalize MP4 | `Mp4Exporter.normalizeFrameBitmap` | M |
| **E-9** | P1 | ✅ Persistir last export request por projectId (prefs) | `ExportCoordinator.restoreLastPendingExportRequest` | S-M |
| **E-10** | P1 | ✅ Export bundle (manifest + thumbs + strip + frames/ por escena) | `ExportBundleExporter` | **L** |
| **E-11** | P1 | ✅ Oversampling: `outputFps ≠ sourceFps` + `cameraFrameSlot` float | `createFrameProvider` + WorkspaceCompositor | M |
| **E-12** | P1 | ✅ MP4 chapters desde markers → sidecar FFMETADATA | `ExportChapterBuilder` + `Mp4ChapterSidecarWriter` | M |
| **E-13** | P1 | ✅ WebP/animated WebP export | `WebpExporter` ANIM RIFF | M |
| **E-14** | P1 | ✅ Sprite-sheet / atlas NxM export | `SpriteSheetExporter` | M |
| **E-15** | P1 | ✅ Audio export stereo AAC (OPUS multi-ch pendiente) | `AudioTrackMuxer` 2-ch 160kbps | M |
| **E-16** | P1 | ✅ Audio fade in/out por clip (+ default 40ms export) | `AudioClip.fade*` + mixer envelope | M-L |
| **E-17** | P1 | ✅ Color space: sRGB / Display-P3 / HDR PQ tags en MediaFormat | `ExportColorSpace` + Mp4Exporter | M |
| **E-18** | P1 | ✅ Bitrate CBR/VBR + 2-pass (mide temp → re-encode) | `ExportBitrateMode` + Mp4Exporter | M |
| **E-19** | P1 | ✅ Background frame lock + fixed-resolution export | `lockFrameSize` en validator | M |
| **E-20** | P2 | ✅ Lottie JSON (timing/texto/markers; sin rasters de pincel) | `LottieExporter` | **L** |
| **E-21** | P2 | ✅ Decode diferido de rasters (solo al pintar/export) + inMutable ARGB | `ensureLayerRaster` / `decodeBitmap` | M |
| **E-22** | P2 | ✅ Historial de autosave rotativo (5 slots + latest) | `autosave_history/slot_N` + restore API | M |
| **E-23** | P2 | ✅ Cloud/Drive vía SAF persist + share sheet post-export | `buildShareLastExportIntent` + tree URI | **L** |
| **E-24** | P2 | ✅ XMP + JSON meta sidecars + ProjectMetadata + FFMETADATA tags | `ExportMetadataWriter` | M |
| **E-25** | P2 | ✅ Surface input MP4 cuando el encoder lo soporta (fallback YUV) | `COLOR_FormatSurface` + lockCanvas | M |

---

# D) UI / UX

## D.1 Resumen crítico

El `Theme.kt` declara `LightColorScheme` pero toda la UI bypassa los tokens de Material3 y usa alias hardcoded `DarkBackground/DarkSurface/TextPrimary`, así que el light theme es inalcanzable. No hay Material You dinámico. El color picker (220×220 hue-sat + brightness) no tiene hex input, RGB sliders, ni HSV numeric. Las harmony chips son flat sin preview ni hue-gradient strip. Layer panel sin multi-select, sin grupos (Fase 3 grupos pendiente), sin tooltip de opacidad %. Blend chips sólo 4 modos (faltan 11). Toolbar no colapsable, no hay Settings sheet global, no hay quick keys/radial menu, no hay reference image overlay, no hay magnifier loupe, no hay drag-and-drop de archivos.

## D.2 Oportunidades (Dominio UI/UX)

| # | Pri | Título | file:line | Complejidad |
|---|---|---|---|---|
| **U-1** | **P0** | ✅ Color picker: hex input + RGB sliders + HSV numeric | `ColorSpectrumControls` numeric block | **S** |
| **U-2** | **P0** | ✅ Light/dark/system vía AppSettings + MaterialTheme | `LibelulArtTheme` + `MainActivity` | M |
| **U-3** | **P0** | ✅ Material You dynamic color en Android 12+ | `LibelulArtTheme(dynamicColor=…)` | **S** |
| **U-4** | **P0** | ✅ Harmony hue-gradient strip (tap-to-pick) | `HarmonyHueStrip` en ColorPicker | M |
| **U-5** | **P0** | ✅ Multi-select capas + opacity % + grupos carpetas (parentGroupId, expand/collapse) | `FloatingLayersPanel` + `Layer` | **L** |
| **U-6** | **P0** | ✅ 17 blend modes con `BlendMode` (API 29+) | enum + compositor + chips scroll | S-M |
| **U-7** | **P0** | ✅ Alto contraste + texto grande en settings | `AppSettings` + theme boost | M |
| **U-8** | P1 | ✅ Preview TTF real (Typeface en picker + sample) | `TextLayerEditorDialog` + `TextLayerRenderer` | M |
| **U-9** | P1 | ✅ Brush browser: search + tags + favorites + sort | `BrushBrowserFilter` + `BrushLibraryPreferences` + dropdown | **S** |
| **U-10** | P1 | ✅ Brush live preview animado (stroke progress + tip cursor) | `BrushPreviewRenderer` + `BrushLivePreviewCard` | M |
| **U-11** | P1 | ✅ Reference image overlay con opacidad (tracing) | `DrawingView` + toolbar panel + project file | M |
| **U-12** | P1 | ✅ Quick Keys / radial menu (toolbar ◎ + 2-finger hold) | `QuickRadialMenu` + DrawingView hold | **L** |
| **U-13** | P1 | ✅ Status bar: FPS + zoom + frame + canvas dims + scene | `TopToolbar` live status line | **S** |
| **U-14** | P1 | ✅ Magnifier loupe + eyedropper (toolbar ⊕ / gotero en color picker) | `DrawingView` loupe + `TopToolbar` | M |
| **U-15** | P1 | ✅ Drag-and-drop: proyecto (Home) + imagen/audio/fuente (Editor) | `FileDropSupport` + Home/Animation screens | M |
| **U-16** | P1 | ✅ Toolbar density compact (AppSettings) | `toolbarCompact` padding | **S** |
| **U-17** | P1 | ✅ Long-press tooltips + shortcut hints + keyboard bindings | `ToolButton` tooltip + `AnimationScreen` keys | **S** |
| **U-18** | P1 | ✅ Settings sheet global (tema/Material You/a11y/toolbar) | `AppSettingsSheet` | M |
| **U-19** | P2 | ✅ i18n editor/layers/export/vector (ES `values` + EN `values-en`) | `strings.xml` + AnimationScreen capas | S (mecánico) |
| **U-20** | P2 | ✅ Mojibake fix (Transform HUD icons + strings; timeline Cámara/Bézier) | `DrawingCanvas` + timeline UI | **S** |
| **U-21** | P2 | ✅ Storyboard: swipe-to-delete + multi-select batch | `StoryboardPanel` ☰ / swipe | M |
| **U-22** | P2 | ✅ Escenas Dialog: thumbnail freshness (`contentVersion`) | `ScenesDialog` + Storyboard thumbs | M |

---

# E) SINERGIAS Y PLAN DE EJECUCIÓN

## E.1 Sinergias de alto impacto (combinaciones que se refuerzan)

1. **D-1 + D-4 + D-6** — Transformación de selección pro-grade: filtrado bilinear + máscara anti-alias + pivot libre. **Tres cambios Small, propaganda masiva.**
2. **T-2 + T-15** — Snapping infra + colisión de camera keys. **Un helper sirve para 5+ features.**
3. **T-3 + T-19** — Timecode SMPTE + ruler dual-row. **Mismo código de formateo.**
4. **T-4 + T-7** — AB loops + scrub audition toggle. **Ambos comparten la UI del chip en audio lane.**
5. **T-5 + U-4** — Onion per-scene + harmony preview on canvas. **Reformulan el feedback visual al crear poses.**
6. **E-6 + E-11** — Stream frames al codec + oversampling. **Una vez roto el cuello RAM, el 60fps real cuesta lo mismo.**
7. **E-3 + E-15 + E-16** — Audio warnings + stereo/OPUS + envelope. **Pipeline de audio profesional en un solo sprint.**
8. **U-1 + U-2 + U-3 + U-4** — Color workflow completo (hex+RGB sliders, light theme real, Material You, harmony preview). **Cuatro Small/Medium empaquetados = upgrade total del flujo de color.**
9. **U-5 + U-6** — Layer panel pro (multi-select + grupos + 15 blend modes). **Cierra la Fase 3 pendiente.**
10. **T-26 (split Timeline.kt) → desbloquea T-2, T-4, T-9, T-11, T-15** — El split arquitectural primero baja la complejidad de todas las demás timeline features.

## E.2 Sprint recomendado (orden óptimo)

**Sprint 0 (foundation, 1 semana, ~24h):** ✅ COMPLETADO — D-1 + D-6 + E-2 + T-3 + T-7 + U-1 + U-3 + U-13

**Sprint 1 (calidad de dibujo, 2 semanas, ~50h):** ✅ COMPLETADO — D-2 + D-3 + D-4 + D-5 + D-7 + D-19 + D-20 + D-21 + D-24
— Lasso geometric, AA mask, soft eraser, sample-merged/8-connect fill, palm rejection, stylus eraser, path simplify, 2-finger history scrub.

**Sprint 2 (timeline pro, 2-3 semanas, ~80h):** ✅ funcional (T-1/T-2/T-4/T-5/T-15) + T-26 parcial (metrics/snap).
— Pendiente del sprint: extraer Ruler/Marker/Camera/Audio/Range a archivos propios; T-6 ease-curve editor.

**Sprint 3 (export pro, 3-4 semanas, ~120h):** ✅ E-1…E-9 + E-11 (E-2 en Sprint0). MP4 stream-one-frame; GIF/Alpha aún materializan lista.

**Sprint 4 (UI/UX pro, 3-4 semanas, ~100h):** ✅ parcial — U-2/U-4/U-5(multi)/U-6/U-7/U-16/U-18. Pendiente: grupos capas, brush browser pro, reference, radial, loupe (U-9…U-15).

**Sprint 5 (dinámicas avanzadas):** ✅ D-8…D-37 dominio D cerrado (D-30 GPU diferido a propósito).

## E.3 Riesgos cruzados a vigilar

- **T-5 (onion per-scene) + persistencia legacy** — Necesita migración JSON con fallback a `OnionSkinSettings()` default. Reutilizar `migrateLegacyAudioBlocks` como patrón.
- **E-6 (stream frames) + cancel** — Si el codec se cancela mid-frame, el input surface debe `setInputSurface(null)` antes de `release()`. Verificar `MediaCodec.createInputSurface` lifecycle.
- **D-22 (vector strokes) + undo/redo** — Requiere nuevo `VectorStrokeHistoryEntry` en `HistoryEntries.kt` paralelo al `RasterHistoryEntry`; no mezclar con el rasterizado existente.
- **U-5 (grupos de capas) vs 18.16** — El refactor `var`+`Bitmap` diferido significa que `LayerGroup` debe evitar aliasing: copiar `parentLayer` reference, no deep-copy bitmaps.
- **D-8 (curvas multi-canal)** rompe el contrato del `BrushPreset` persistido — necesita `schemaVersion` bump a 2 con migración (legacy = curvas con `pressureCurveX/Y` replicate a las nuevas 6 channel curves).
- **E-11 + E-12** comparten la noción de "PTS final" — el fix de bugs 18.9 debe respetarse: PTS final = `(outFrames + 1) * 1_000_000L / outputFps`.

## E.4 Métricas de éxito propuestas

- Cobertura de tests: mantener `data.brush`, `data.project`, `model` ≥85%, `viewmodel` ≥45%, `timeline` ≥60%, `export` ≥35% (las mismas gates `qaDeep` ya establecidas).
- Build verde: 401+ tests JVM (post-Fase 22 baseline), 0 regresiones por sprint.
- Memory: export MP4 4K a 60fps sin OOM en Pixel 8 / Galaxy Tab S8 (tied a E-6).
- UX: tiempo para (a) crear scene, (b) agregar frame, (c) exportar GIF, debe mantenerse <30 segundos (medición on-device).

---

# Apéndice: hoja de referencia rápida

**Tool inventory actual (confirmado en código):**

- `DrawingTool` enum (`AnimationModels.kt:408-415`): `PEN, BRUSH, ERASER, FILL, LASSO, TRANSFORM`.
- Sin enum: `isEyedropperActive @ DrawingView.kt:125` (booleano), `isCameraPerformMode @ :129` (booleano con handler aparte `:2402-2508`).
- **No implementados**: `SMUDGE`, `MAGIC_WAND`, `SHAPE/RECT/CIRCLE tool`, `VECTORIAL pen`, `DUAL_BRUSH`, `CLONE`, `TEXT tool` (texto se agrega por `addTextLayer` desde el toolbar `🅣` no es un tool de dibujo).

**Hot-path actualmente limpio (post-Fase 19.8):**

- Cero `Paint()` nuevos en `DrawingView.onDraw` (Paints preallocados `:184-320`).
- `Xfermode` singletons en `WorkspaceCompositor.kt:49-51`.
- `Paint-pool` en `drawStamp` (D-31) sería el último win perf por-stamp.

**Persistencia `schemaVersion` actual:** 1 (`ProjectFileRepository.kt`, `CURRENT_SCHEMA_VERSION=1`). Cualquier bump en `BrushSettings` o `Layer` o `CameraKeyframe` schema-relevante necesita bump a 2 con migración legacy-safe.
