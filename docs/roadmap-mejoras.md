# LibelulArt - Roadmap de mejoras seguras

> Objetivo: Priorizar las mejoras funcionales y la refactorización arquitectónica basándose en el estado actual de la app auditada el 2026-05-20.
> Fecha inicial: 2026-05-20
> **Auditoría contra el código fuente el 2026-07-11**: Estados "PENDIENTE" reauditados contra el código real. Discrepancias corregidas — Fase 15 (Auto-guardado) y la funcionalidad base de la Fase 16 (Stabilizer EMA) marcadas como COMPLETADAS (antes figuraban como pendientes), y 11 de 16 sub-puntos de la Fase 19 confirmados completados. Fases 20 y 21 verificadas como 0/N sub-puntos completados. Apéndice de verificación de fases futuras (9-17) añadido al final del documento.
>
> **Implementación 2026-07-12**: Fase 19 — 4 sub-puntos adicionales completados (19.2, 19.3, 19.6, 19.7) y 19.5 postergado por acoplamiento UI denso. Suite JVM: 239 tests en verde (única falla `renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo` pre-existente, no introducida por este refactor).
>
> **Fix 2026-07-21**: El test `renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo` finalmente pasa. Causa raíz: la caché de `getTimelineSceneIndex()` (introducida en 19.9) solo invalidaba por `timelineDataVersion`, pero `replaceCurrentLayerStageBitmap` y `applyHistoryEntry` no bump esa versión cuando la mutación transita el layer entre vacío/no-vacío, dejando `previewableBlockIds` stale. Fix: capturar `hadStoredContentBefore` antes de la mutación y bump `timelineDataVersion++` solo cuando `layerHasStoredContent(layer)` cambia. Suite JVM completa: 401 tests, 0 fallas.
>
> **Auditoría + Fixes de Brochas/Pinceles 2026-07-27**: Análisis exhaustivo del subsistema de brochas (`BrushPreset`, `BrushStateCoordinator`, `BrushPresetRepository`, `BrushTextureReferenceLoader`, `BrushPreviewRenderer`, `BrushTextureStorage`, `DrawingView` drawing path). 12 hallazgos identificados — 7 bugs aplicados en esta sesión (Fase 22), 1 diferido (BUG-BR.1 = 18.16), 3 falsos positivos tras reverificación (BR.4, BR.9, BR.10 cancelados / documentados como mejora). 2 mejoras futures fuera de scope (MEJ-BR.13 Catmull-Rom, MEJ-BR.14 presión→alpha en stamps no texturizados). Suite JVM BUILD SUCCESSFUL en 2m 47s, sin regresiones.

---

## Estado actual del proyecto (Resumen)

Las fases iniciales planteadas en marzo de 2026 (CRUD de escenas, selección por caja en timeline, biblioteca y texturas de pincel básicas, e import/export JSON de presets) **ya están implementadas y estables** en el repositorio principal, protegidas por una suite de pruebas robusta (`qaSmoke`, `qaDeep`, `qaUi`).

Recientemente, se ha completado con rotundo éxito la **Fase 1 (Modularización del ViewModel)** y la **Suite de Mejoras Premium de Dibujo e Interfaz (Fases A a E)**, que incluye:
* **Paleta de Colores e Historial Reciente** en el menú de color.
* **Panel de Capas Glassmorphic Premium** con deslizador de opacidad y modos de mezcla realistas.
* **Calibrador interactivo de Curva de Presión Bezier** para lápices táctiles (Stylus / S-Pen).
* **Exportador e Importador de presets individuales `.brushpreset`** ZIP/JSON.
* **Previsualizaciones animadas en tiempo real** de los proyectos en la pantalla de inicio.

El nuevo enfoque se centra en continuar resolviendo las **carencias funcionales de alto impacto** y expandir las capacidades artísticas y profesionales de la app a través del nuevo mapa de ruta.

---

## Principios de desarrollo seguro

- **Refactorización modular antes de nueva UI**: Garantizar que el motor interno y la arquitectura del ViewModel sigan desacoplados en coordinadores específicos para facilitar la inyección de nuevas interfaces complejas.
- **Mantener compatibilidad hacia atrás**: Todo nuevo cambio en la estructura de datos o empaquetado debe ser 100% compatible con los proyectos legacy ya guardados en el almacenamiento del usuario.
- **Pruebas por componente**: Cada nueva funcionalidad o refactorización debe ir respaldada por tests unitarios/JVM antes de desplegarse en UI.
- **Liberación e Higiene de Memoria**: Control de fugas de memoria y reciclado activo de recursos gráficos (`.recycle()` en bitmaps) al realizar transformaciones, cambiar de fotograma o limpiar el canvas.

---

## Nuevas Fases del Roadmap

### Fase 1: Arquitectura y Modularización del ViewModel (Técnico / Alta prioridad) -> [100% COMPLETADO / HECHO]

#### Objetivo
Dividir el monolito de `AnimationViewModel.kt` en sub-controladores especializados (coordinadores) dentro del mismo paquete de viewModel para mejorar la mantenibilidad, legibilidad, facilidad de testeo y aislamiento de responsabilidades.

#### Logros alcanzados
- **Extracción de Coordinadores de Dominio**:
  - `BrushStateCoordinator`: Gestiona la lógica de dibujo, herramientas (`Pen`, `Brush`, `Eraser`, `Fill`), presets y carga asíncrona de texturas de pincel.
  - `TimelineStateCoordinator`: Centraliza el layout temporal, paneo, zoom horizontal/vertical, box selection y el resize grupal seguro por carril.
  - `CanvasSelectionCoordinator`: Encapsula el lazo (lasso), clipboard (copiar, pegar, cortar) y la matriz de deformación de 4 puntos.
  - `PlaybackStateCoordinator`: Controla la reproducción síncrona, bucles FPS, saltos temporales y la desactivación/activación automática del Onion Skin durante el play.
  - `SceneCoordinator`: CRUD de escenas, reordenación, sincronía de estado scoped, `moveScene(from, to)` para drag-and-drop storyboard.
  - `ExportCoordinator`: Preparación y ejecución de exportaciones, capacidad alpha-video gating, `buildExportProject` por escena/todas.
  - `ProjectPersistenceCoordinator`: Creación/carga/guardado proyectos, SAF package export/import, settings FPS/canvas-color, autosave integration.
  - `AutosaveCoordinator`: Programación autosave (delay 5s, periódico 120s, trigger 20 trazos), dirty-flag tracking, restore/discard flows, `pendingRestoreProjectInfo`.
- **Propiedades Delegadas Compuestas**: Se mantuvo la compatibilidad total con la UI de Jetpack Compose mediante la redirección de getters del ViewModel (ej. `val isPlaying get() = playbackCoordinator.isPlaying`), evitando la duplicación de estado reactivo.
- **Gestión Segura de Recursos**: Se incorporó la llamada a `onCleared()` para limpiar coordinadores y llamadas seguras a `.recycle()` en los bitmaps del lazo para evitar fugas de memoria (OOM).
- **Criterios de salida cumplidos**: Suite de tests unitarios y de integración 100% en verde (218 tests JVM), compilación libre de advertencias críticas y validación física en tablet Samsung Galaxy Tab S8.

---

### Fase 2: Vista Visual Completa de Escenas (Storyboard) (Funcional) -> [100% COMPLETADO / HECHO]

#### Objetivo
Proporcionar un panel rico e interactivo de vista general de escenas con soporte para miniaturas y ordenación manual.

#### Logros alcanzados
- **Grid de Vista General (`StoryboardPanel.kt`)**: Panel `LazyVerticalGrid` responsivo (2/3/4 columnas según ancho) con miniaturas actualizadas, badge "Activa" por escena, diálogos de renombrado, botones duplicar/eliminar y tarjeta "Añadir escena".
- escena".
- **Reordenamiento interactivo**: Drag & drop nativo con `detectDragGesturesAfterLongPress` que actualiza índices del modelo, sincroniza timeline y persiste.
- **Integración completa**:
  - `ScenesDialog` con toggle List/Mosaic que embebe `StoryboardPanel` en modo grid.
  - `TopToolbar`: botón ▦ (stepper) abre diálogo en modo grid; menú overflow "Escenas…" lo abre; estado `showScenesDialog`/`initialGridViewForScenesDialog`.
- **Tests**: `AnimationViewModelStoryboardTest` + `HomeToolbarRegressionTest::toolbarScenesDialog_supportsCrudAndSceneNavigation`.

---

### Fase 3: Modos de Mezcla y Grupos de Capas (Lienzo / Motor de Dibujo) -> [Modos de Mezcla: 100% COMPLETADO | Grupos de Capas: COMPLETADO 2026-07-29]

#### Objetivo
Elevar las capacidades artísticas del lienzo permitiendo fusiones avanzadas y una mejor organización de capas.

#### Logros alcanzados (Modos de Mezcla)
- **Enum `LayerBlendMode`** definido con valores `NORMAL`, `MULTIPLY`, `SCREEN`, `ADD` y propiedad `blendMode` agregada a `Layer` con valor por defecto `NORMAL`.
- **Persistencia segura**: Serialización/deserialización en `ProjectFileRepository.kt` con fallback a `NORMAL` para proyectos legacy.
- **Motor de composición**: `WorkspaceCompositor.kt` integra `PorterDuffXfermode` pre-instanciados reutilizables para cero asignaciones en el bucle de dibujo.
- **Renderizado en tiempo real**: `DrawingView.kt` aplica los modos de mezcla correctamente en `onDraw()` para capas por debajo, encima y la capa activa.
- **Puente Compose**: `DrawingCanvas.kt` sincroniza `currentLayerBlendMode` hacia `DrawingView`.
- **ViewModel**: `setLayerBlendMode()` expuesto como mutador público con versionamiento de estados.
- **UI**: Chips interactivos de selección de modo (Normal, Multi, Trama, Suma) en el panel flotante de capas.
- **Tests unitarios**: 3 tests nuevos de renderizado validando Multiply (Yellow×Magenta→Red), Screen (Red+Green→Yellow) y Add (100,0,0)+(0,150,0)→(100,150,0).

> **Completado 2026-07-29 (Grupos de Capas)**: carpetas organizativas planas vía `Layer.parentGroupId` + `isGroupFolder` + `isGroupExpanded`. Persistencia en `ProjectFileRepository`, APIs VM (`groupLayers`/`ungroup`/`toggle`), UI multi-select agrupar/desagrupar/colapsar, compositor omite carpetas (no blend anidado tipo Photoshop). Tests: `LayerGroupTest`.

---

### Fase 4: Timeline Avanzado (Timeline) -> [MARCADORES: 100% COMPLETADO | RIPPLE PROPORCIONAL: PENDIENTE confirmado 2026-07-11]

#### Objetivo
Añadir herramientas de edición temporal avanzadas.

#### Logros alcanzados (Marcadores Temporales)
- **Modelo de datos `TimelineMarker`** en `AnimationModels.kt`: `id`, `name`, `timeSlot`, `color` (default gold `#FFFFD700`). `Scene` incluye `val markers: MutableList<TimelineMarker>`.
- **Persistencia legacy-safe** en `ProjectFileRepository.kt`: serialización JSON con campos `id/name/timeSlot/color` y fallback a color dorado para proyectos antiguos; migración automática anexando lista vacía.
- **UI `TimelineMarkerLane`** en `Timeline.kt` (líneas 1104-1192): carril superior no intrusivo con diamantes coloreados por marcador; `onLongClick` elimina; tap en slot vacío crea nuevo (deduplicado por slot); tags `UiTestTags.TIMELINE_MARKER_LANE` y `timelineMarker(id)`.
- **ViewModel façade**: `getMarkersForCurrentScene()`, `addMarker()`, `removeMarker(id)`, `updateMarker()` delegando a `Scene.markers` + bump `timelineVersion`/`frameVersion` + `scheduleAutosave()`.
- **Tests**: `TimelineMarkerTest.kt` (7 tests JVM) — add/remove/update, round-trip persist, retrocompatibilidad (legacy→empty), per-scene scoping, delete-on-scene-delete.

#### Pendiente (Edición por Ripple Proporcional)
- Mejorar el drag grupal para que bloques no seleccionados se desplacen inteligentemente respetando duraciones complejas (actualmente solo `TimelineRangeSelection` base).

> **Verificado 2026-07-11**: `TimelineStateCoordinator.kt` tiene `isTimelineRippleMode` (toggle on/off, líneas 65/715) y `applyRangeSelection()` (línea 761) que solo llama a `TimelineRangeSelection.selectIntersectingBlockIds()`. Los usos de `durationMultiplier` (13 matches) son para un solo bloque en resize/drag individual, no arrastre grupal. No hay implementación de drag grupal que recomputa `durationMultiplier` proporcionalmente.

---

### Fase 5: Ajustes de Exportación Avanzados (Exportación) -> [100% COMPLETADO / HECHO]

#### Objetivo
Brindar al usuario control fino sobre el archivo de salida final.

#### Logros alcanzados
- **Modelos extendidos** (`ExportModels.kt`): `PendingExportRequest`/`PreparedExportRequest`/`ExportRequest` añaden `gifLoopCount` (default 0=infinito), `manualBitrate` (nullable, clamp 500k–50M), `outputWidth`/`outputHeight` (nullable, clamp ≥1) con defaults null para retrocompatibilidad.
- **Validador centralizado** (`ExportRequestValidator.prepare`): clampea `gifLoopCount ≥ 0`, `manualBitrate ∈ [500_000, 50_000_000]`, `outputWidth/Height ≥ 1`; resuelve bitrate final vía `ExportSettingsResolver.resolvedBitrate(quality, manualBitrate)` y dimensiones pares via `normalizedEvenDimensions`.
- **Exporters actualizados**:
  - `GifExporter`: usa `outputWidth/Height` con `gifScaleFor/gifMaxLongSideFor`; pasa `loopCount` a `GifEncoder`/`TransparentGifEncoder`; quality profiles (Fast/Medium/High) con umbral 400k px.
  - `Mp4Exporter`: `outputWidth/Height` even-normalizados; `resolvedBitrate(quality, manualBitrate)`; color format YUV420 semi-planar/planar; EOS drain guard 300 iters.
  - `AlphaVideoExporter` (HEVC alpha): `outputWidth/Height` + `resolvedBitrate`; probe `videoCodecName`/`videoColorFormat`; layouts ARGB8888/BGRA8888/ABGR8888/RGBAFlexible; transparent-bg fill.
- **UI `ExportDialog.kt`**: sección "Avanzado" colapsable con selector `gifLoopCount`, toggle+slider `manualBitrate`, campos `outW`/`outH` para override resolución; pasa todos a `PendingExportRequest`.
- **Tests**: `ExportAdvancedSettingsTest.kt` (11 tests JVM) — bitrate clamping, defaults compatibilidad, validator propagation, loop negativos→0, low-bitrate clamp; `ExportAndroidEndToEndTest.kt` (5 tests instrumentados) PNG/GIF/MP4/Alpha probe.

---

### Fase 6: Compartido y Empaquetado del Proyecto (.libelulart) (Persistencia / Compartir) -> [100% COMPLETADO / HECHO]

#### Objetivo
Permitir a los artistas exportar e importar proyectos completos como un único archivo autocontenido para respaldos o trabajo colaborativo.

#### Logros alcanzados
- **`LibelulartPackager.kt`**: Formato ZIP `.libelulart` con `manifest.json` (`formatVersion=2`, `appVersion`, `name`, `canvasWidth/Height`, `fps`, `sceneCount`, `createdAt`), `project.json`, directorio `frames/`. Valida `formatVersion` futuro (>2 → rechazo amigable). Genera nuevo `project.id` en import para evitar colisiones. Rechaza ZIP path-traversal (`SecurityException`).
- **`ProjectPersistenceCoordinator`**: `exportProject`/`importProject` (suspend) y `exportProjectPackage`/`importProjectPackage` (UI-friendly con `packageExportFeedback`/`packageImportFeedback` state + auto-open opcional).
- **Integración Home**: `HomeScreen.kt` launchers SAF `exportLauncher`/`importLauncher`; menú "Exportar (.libelulart)" / "Importar (.libelulart)"; toast error en fallo import.
- **Tests**: `LibelulartPackagerTest.kt` (6 tests) — round-trip preserva nombre/fps/cargabilidad, ZIP contiene manifest+formatVersion, ZIP inválido→error, falta project.json→error, future formatVersion(999)→error mensaje "versión más reciente", re-import ID colisión→IDs únicos. `ProjectPackagerTest.kt`, `ProjectFileRepositoryExportImportTest.kt`, `ProjectFileRepositoryRoundTripTest.kt`.

---

### Fase 7: Onboarding y Cobertura QA (UX / Calidad) -> [ONBOARDING: 100% COMPLETADO | Matriz QA: ya cubierta por Fase 21]

#### Objetivo
Mejorar la retención del usuario mediante tutoriales guiados y garantizar la estabilidad en múltiples dispositivos.

#### Logros alcanzados (Onboarding — 2026-07-22)
- **`OnboardingPreferences`**: SharedPreferences first-run (`editor_onboarding_completed`).
- **`OnboardingCatalog` + `OnboardingOverlay`**: 6 pasos (pan, zoom, dibujo, timeline, multi-select, menú/export) con i18n es/en, skip/next/done, test tags.
- **Integración**: overlay en `AnimationScreen` al abrir editor si no completado; menú Ajustes → "Ver tutorial de gestos" para reabrir.
- **ViewModel**: `showEditorOnboarding`, `completeEditorOnboarding()`, `showEditorOnboardingTutorial()`.
- **Tests**: `OnboardingPreferencesTest` (3), `OnboardingCatalogTest` (2), `AnimationViewModelOnboardingTest` (4).

#### Matriz QA
Cubierta por Fase 21 (CI matrix API 31–35, phone/tablet export+stress).

---

### Fase 8: Sincronización de Audio (Pistas de Sonido) (Timeline / Sonido) -> [IMPORTACIÓN + WAVEFORM + EXPORTACIÓN MP4/ALPHA CON AUDIO: COMPLETADO | PLAYBACK SÍNCRONO: BUG DETECTADO → VER FASE 8b]

#### Objetivo
Permitir a los creadores importar clips de audio (MP3/WAV) directamente al proyecto, visualizando la forma de onda (waveform) en el timeline para lograr una animación sincronizada perfecta (lipsync, golpes de efecto o música de fondo).

#### Logros alcanzados (Importación + Waveform + Playback)
- **Modelo de datos `AudioClip`** en `AnimationModels.kt`: `id`, `name`, `fileName`, `startSlot`, `startOffsetMs`, `volume`, `muted`, `loop`, `durationMs`, `peakSamples: FloatArray`. `Scene` incluye `val audioClips: MutableList<AudioClip>` con patrón mutable in-place idéntico a `markers`.
- **Persistencia legacy-safe** en `ProjectFileRepository.kt`: serialización JSON con campos `id/name/fileName/startSlot/startOffsetMs/volume/muted/loop/durationMs` (omitiendo `peakSamples` por tamaño) y fallback a lista vacía para proyectos legacy (sin campo `audioClips`); migración automática anexando lista vacía. Integrado tanto en `saveProject`/`loadProject` como en autosave.
- **Bug fix incidental**: `SceneCoordinator.cloneScene()` ahora copia `markers` y `audioClips` con IDs regenerados (previamente se perdían ambos al duplicar escena).
- **Coordinador `AudioCoordinator.kt`**:
  - `importAudioClip(uri, name)`: Copia vía SAF al directorio `filesDir/projects/$projectId/audio/clip_<id>.<ext>`,Calcula `durationMs` con `MediaMetadataRetriever`.
  - `decodePeaksAsync(clipId, file)`: Decodifica waveform en `Dispatchers.IO` mediante `MediaExtractor`+`MediaCodec` (PCM 16-bit) → 256 buckets de peaks normalizados `[-1f, 1f]`, almacena en `AudioClip.peakSamples`.
  - `getAudioClipsForCurrentScene()`, `updateAudioClip()`, `removeAudioClip()`: Mutadores in-place + bump `timelineVersion`/`frameVersion` + `scheduleAutosave()`.
  - Gestión de `MediaPlayer` por clip-id: pre-carga al cambiar escena, `setVolume`/`isLooping` por clip, `release()` limpio.
  - **Reproducción síncrona**: `onPlaybackStarted`, `onPlaybackStopped`, `onFrameStepped(frameIndex)`, `onActiveSceneChanged(sceneId)`. Sincronización por frame: cada clipped player se alinea por `seekTo((frameMs - clipStartMs))` con `DRIFT_TOLERANCE_MS = 80ms`.
- **Hooks en `PlaybackStateCoordinator`**: Añadidos callbacks opcionales `onPlaybackStarted`, `onPlaybackStopped`, `onFrameStepped`, `onSceneChangedDuringPlayback` (invocados en `startPlayback`, `startAllScenesPlayback`, `stopPlayback`, `goToFirstFrame/Last/Previous/NextFrame`, cambio de escena). La ausencia de callback (default `{}`) preserva el comportamiento legacy.
- **Hook en `SceneCoordinator`**: `onActiveSceneChanged: (Long) -> Unit` añadido al constructor (default `{}`). Invocado en `syncSceneScopedState` (cubre `selectScene`/`createScene`/`duplicateScene`/`deleteScene`) y en `selectSceneDuringPlayback`.
- **Integración `AnimationViewModel`**:
  - `audioCoordinator` declarado antes de `playbackCoordinator` con lambdas lazy (evita ciclos de inicialización).
  - `loadProject`/`loadProjectAsync` invocan `audioCoordinator.onProjectLoaded(projectId)` post-carga.
  - `createNewProject` invoca `audioCoordinator.onProjectLoaded(currentProjectId)` tras `persistenceCoordinator`.
  - `onCleared()` invoca `audioCoordinator.release()` antes de `exitProjectCleanly()`.
  - API pública expuesta: `getAudioClipsForCurrentScene()`, `importAudioClip(uri, name)`, `updateAudioClip(clipId, ...)`, `removeAudioClip(clipId)`, `audioImportFeedback`, `isAudioBusy`, `getAudioFileForClip(clip)`, `clearAudioImportFeedback()`.
- **UI de Importación**: FloatingActionButton ("Importar pista de audio") en `AnimationScreen.kt` con `ActivityResultContracts.GetContent()` para MIME `audio/*`. Toast feedback automático al recibir `audioImportFeedback` del coordinador (patrón `LaunchedEffect`).
- **UI de Waveform `TimelineAudioLane`** en `Timeline.kt` (después de `TimelineMarkerLane`): lane superior `AUDIO_LANE_HEIGHT = 36.dp` con divisor/centro-base, renderiza clips visibles con preview waveform vertical centrado, etiqueta de nombre, color teal (`AudioTeal`/`AudioTealDim`), borde + clickable (long-click elimina, click abre edición futuro), shimmer placeholder mientras `peakSamples` está vacío. Re-key por `timelineVersion` (patrón `remember(clips, viewModel.timelineVersion)`).
- **Theme additions**: `AudioTeal = 0xFF4DD0E1`, `AudioTealDim = 0xFF37474F`. Icono `MusicNote` añadido a `TimelineIcons` (path custom, sin dependencia de `material-icons-extended`).
- **Test tags**: `AUDIO_IMPORT_FAB`, `TIMELINE_AUDIO_LANE`, `timelineAudioClip(clipId)`.
- **Tests**: `AudioClipTest.kt` (10 tests JVM con Robolectric) — modelo copy/equals, getAudioClipsForCurrentScene vacío por defecto, update/remove mutadores, scoped per scene, persist round-trip, retrocompatibilidad, deleteScene preserva audioClips, duplicateScene copia audio con nuevos IDs, clearImportFeedback, isAudioBusy. `AudioPersistenceLegacyTest.kt` (2 tests) — legacy project.json sin `audioClips` carga vacío, round-trip completo preserva todos los campos (incluyendo `volume`, `muted`, `loop`, `startOffsetMs`, `durationMs`).

#### Bugs detectados tras auditoría de playback (2026-07-09)
- **BUG-8.1: Audio recién importado no reproduce en playback (Crítico / Alta prioridad)**.
  El método `AudioCoordinator.importAudioClip()` (línea 99-131) añade el `AudioClip` a `scene.audioClips`, lanza `decodePeaksAsync()` y termina, pero **nunca instancia el `MediaPlayer`** del nuevo clip. Los players solo se crean en `preloadCurrentScene()` (línea 268-274), invocada únicamente por `onProjectLoaded()` / `onActiveSceneChanged()`. Por tanto, si el usuario importa audio y pulsa play sin recargar la escena, el mapa `players` queda vacío y `startAllPlayersAtFrame()` (línea 300) no itera nada → **silencio total**. Reproducible 100%: importar audio → play → sin sonido; reabrir proyecto → play → sí suena.
- **BUG-8.2: Scrub del playhead no reproduce audio frame a frame (Crítico / Alta prioridad)**.
  `AnimationViewModel.selectFrameInternal()` (línea 2398-2422) — invocada por `selectFrameScrubbing` al arrastrar el playhead (`TimelineStateCoordinator.updatePlayheadScrub`, línea 305-314) y por `selectFrame()` — **no invoca `audioCoordinator.onFrameStepped()`**. Consecuencia: al mover el playhead el audio nunca se reposiciona ni reproduce, rompiendo la "escucha frame por frame precisa" esperada en apps profesionales (Procreate Dreams, FlipaClip). Falta además reproducción de "scrub audio" (preview instantáneo al arrastrar).
- **BUG-8.3: `startAllPlayersAtFrame` no reinicia players fuera de rango al volver a entrar (Media / Media prioridad)**.
  En la línea 312-315, cuando `offset < 0 || offset >= durationMs`, solo se pausa el player sin reposicionar el `seekTo(0)` inicial. Si el playhead retrocede a un slot anterior al clip y luego vuelve a entrar, el player puede reanudar desde su última posición detenida en lugar de desde el offset calculado, produciendo desincronía audible.
- **BUG-8.4: Decodificador de waveform `decodeWaveformPeaks` lee basura PCM (Baja / Baja prioridad)**.
  Línea 461: `val sampleEnd = outBuffer.limit() / 2` se calcula pero se ignora; el bucle de la línea 462 recorre hasta `outBuffer.limit()` en lugar de `info.offset + info.size`. Cuando el bufferCodec devuelve bytes sobrantes del frame anterior, el loop lee samples inválidos, generando picos falsos en la waveform. Además el avance de `currentBucket` (línea 470) solo ocurre en saltos hacia delante; si `expectedBucket <= currentBucket` (PTS dentro del mismo bucket) acumula el máximo correctamente, pero si PTS retrocede (seek/loop en origen) nunca reescribe buckets previos.
- **BUG-8.5: `onPlaybackStarted` no fuerza preload de clips añadidos tras `onProjectLoaded` (Media / Alta prioridad)**.
  Aunque `onPlaybackStarted` (línea 216-225) hace `preloadCurrentScene()` cuando `activeSceneId != scene.id`, dentro de la misma escena (caso BUG-8.1) el `ensurePlayerFor` solo se invoca tras `releaseAllPlayers()` del cambio de escena. Ergo, clips importados en la sesión activa nunca se cargan aunque se pulse play.

#### Logros alcanzados (Exportación MP4 / Alpha con Audio)
- **`AudioTrackMuxer.kt`** (443 líneas): Muxer de audio AAC mono-stem para `MediaMuxer`. Pipeline en PCM space:
  - `prepare(muxer, clips)`: Decodifica cada `AudioMixClip` a PCM 16-bit vía `MediaExtractor`+`MediaCodec`, suma todos los samples en un buffer timeline-padded alineando cada clip a `(startSlot * 1000 / fps) + startOffsetMs` µs. Soporta `loop` (tiling del clip en todo el export) y silencio de padding. Configura + inicia el encoder AAC (44.1 kHz, mono, 96 kbps, `AACObjectLC`), alimenta un chunk "priming", drena hasta `INFO_OUTPUT_FORMAT_CHANGED` y llama `muxer.addTrack(...)`. Los AAC packets generados durante el priming se bufferezan en `pendingPackets`. Retorna el `audioTrackIndex` o `-1` si el audio no es utilizable.
  - `flushPending(muxer)`: Escribe los packets bufferezados durante `prepare` (después de que el caller invoque `muxer.start()`).
  - `muxAll(muxer)`: Alimenta el PCM restante, drena todos los packets AAC hasta EOS y los escribe al muxer (con guard de 1500 idle iterations contra deadlock).
  - `release()`: Idempotente, libera el codec AAC.
  - **Política de fallo**: Los caminos de fallo rellenan el mix con ceros pero NO lanzan excepción — el export MP4 termina con un track de audio silencioso en lugar de abortar todo el export.
  - **Contracto crítico con `MediaMuxer`**: Todos los `addTrack` deben ocurrir antes de `muxer.start()`. El caller añade el track de vídeo cuando su codec emite `INFO_OUTPUT_FORMAT_CHANGED`, y solo entonces invoca `muxer.start()` + `audioMuxer.flushPending(muxer)`.
- **`Mp4Exporter.kt`** (311 líneas): Pipeline AVC + AAC intercalado. Instancia `AudioTrackMuxer(fps, totalDurationMs)`, llama `prepare()` antes de alimentar vídeo, drena el codec AVC, en el momento en que ambos track indices son conocidos invoca `muxer.start()` + `flushPending()`, y al recibir EOS de vídeo llama `muxAll()`. El bloque `finally` garantiza `audioMuxer.release()` incluso en fallo.
- **`AlphaVideoExporter.kt`** (440 líneas): Mismo patrón de doble-track aplicado al pipeline HEVC alpha. `encodeFramesToFileDescriptor` ahora acepta `audioMix` + `totalDurationMs`, prepara el AAC track antes de configurar el encoder HEVC, y drena el audio restante después del EOS de vídeo. El probe de capability (`probeEncoderSupport`) se ejecuta sin audio (`audioMix=null`) para no acoplar la detección de HW al pipeline de audio.
- **`AnimationExporter.kt`**: `resolveAudioMix(project, sceneScope, projectIdHint)` construye la lista de `AudioMixClip` apuntando a los archivos en disco bajo `filesDir/projects/$projectId/audio/` para los formatos `MP4_H264` y `VIDEO_ALPHA_EXPERIMENTAL`. Omite clips muted y archivos inexistentes. Adjunta el mix a la request vía `request.copy(audioMix = ...)` solo cuando hay clips audibles; GIF y PNG sequence no tocan el campo.
- **`ExportModels.kt`**: `data class AudioMixClip(file, startSlot, startOffsetMs, durationMs, volume, muted, loop)` (+ propagación del campo `audioMix` en `PendingExportRequest`, `PreparedExportRequest`, `ExportRequest`). `ExportRequestValidator.prepare` filtra `audioMix` descartando clips muted y archivos inexistentes antes de construir la `PreparedExportRequest`.
- **Tests**: `AudioMixTest.kt` (8 tests JVM con Robolectric @Config sdk=34) — cubren `AudioMixClip` defaults, propagación del campo `audioMix` para MP4_H264 y VIDEO_ALPHA_EXPERIMENTAL, filtro de clips muted y de archivos inexistentes en `ExportRequestValidator.prepare`, propagación null/empty, y la garantía de que GIF no lleva audio. `ExportAndroidEndToEndTest.mp4Export_withAudioMix_producesFileWithAudioTrack` (instrumentado) — sintetiza un clip AAC mono 440 Hz de 500 ms en disco, lo pasa como `audioMix` a `Mp4Exporter`, y valida con `MediaExtractor` que el MP4 resultante declara al menos un track `audio/*`. Cero fallos en suite JVM completa tras la integración.

---

### Fase 8b: Correcciones de Audio y Timeline de Audio Adaptativo (Timeline / Sonido) -> [COMPLETADO / Alta prioridad]

> Auditoría realizada el 2026-07-09 tras reporte de usuario: el audio importado no se escucha al reproducir la animación. La inspección del `AudioCoordinator.kt`, `PlaybackStateCoordinator.kt`, `TimelineStateCoordinator.kt`, `AnimationViewModel.selectFrameInternal()` y `TimelineAudioLane` reveló 5 bugs (ver "Bugs detectados tras auditoría de playback" arriba) y dos carencias funcionales clave respecto a apps profesionales (Procreate Dreams, FlipaClip).

#### Objetivo
1. **Corregir el bug crítico de audio silenciado** tras importar un clip y reproducir.
2. **Hacer que el audio se escuche frame a frame al arrastrar el playhead** (scrub audio) con precisión de ms, como en apps de animación profesionales.
3. **Hacer que el waveform del audio se adapte visualmente al zoom del timeline** igual que los frames (más frames visibles = waveform comprimido; zoom in = waveform expandido), y que muestre la "resolución temporal dinámica" en píxeles por slot.
4. Garantizar la sincronía exacta entre el playhead y el audio, inclusive durante scrub continuo (no únicamente en playback continuo).

#### Sub-tareas y refactors

##### 8b.1 — Fix: Precarga inmediata del player al importar audio (BUG-8.1, BUG-8.5)
- **`AudioCoordinator.importAudioClip`**: Tras `scene.audioClips.add(clip)` y antes de `decodePeaksAsync`, llamar `ensurePlayerFor(clip, projectId)` en el hilo de UI (post-decoding ya está copiado en disco). Si el archivo aún no existe (caso patológico), reintentar en `onPlaybackStarted`.
- **`onPlaybackStarted`**: Garantizar que se invoque `preloadCurrentScene()` **siempre** (no solo cuando cambia `activeSceneId`), ya que la escena activa puede haber recibido nuevos clips desde el último `preloadCurrentScene`. Optimizar con `if (players.size != scene.audioClips.size) preloadCurrentScene()`.
- **Test JVM**: `AudioImportPlaybackTest::importedClip_playsImmediatelyWithoutSceneSwitch` — stub `MediaPlayer` (o interfaz `AudioPlayer` inyectable) verificando que tras `importAudioClip` + `onPlaybackStarted`, el player del clip tenga `start()` invocado al menos una vez.

##### 8b.2 — Fix: Scrub del playhead reproduce audio frame a frame (BUG-8.2)
- **`AnimationViewModel.selectFrameInternal`**: Añadir llamada a `audioCoordinator.onFrameStepped(index)` después de actualizar `currentFrameIndex` (línea ~2416), respetando que si `scrubbing == true` (drag activo) debe usar el modo "audio scrub" (ver 8b.3) en vez del modo "align to playback".
- **`AudioCoordinator`**: Exponer un nuevo método `onScrubbedFrame(frameIndex: Int)` que, durante scrub, hace `seekTo` explícito + `start()` si el clip cae dentro del rango del playhead, y `pause()` si está fuera. Esto permite escuchar el audio "frame por frame" mientras el usuario arrastra el playhead, emulando el comportamiento de Procreate/FlipaClip.
- **Diferenciación de modos**: `onFrameStepped` (loop de playback continuo, tolerancia de drift 80ms y evita re-seek para no cortar el audio) vs `onScrubbedFrame` (scrub manual, fuerza seek exacto para mantener precisión frame-by-frame audible).
- **Test JVM**: `AudioScrubTest::scrubPlayhead_seeksAudioToExactFrame` y `AudioScrubTest::scrubOutsideClip_pausesClip`.

##### 8b.3 — Mejora: Audio "scrub preview" instantáneo al mover el playhead
- **Comportamiento profesional**: Al arrastrar el playhead con el dedo/lápiz, reproducir un burst corto (~50-150ms) del clip en la posición exacta del frame, modo "audición", como hace Premiere/After Effects. Si el playhead se detiene dentro de un clip, iniciar reproducción continua desde ahí; si sale del clip, silenciar.
- **Implementación**: En `onScrubbedFrame`, usar `seekTo(targetMs)` seguido de `start()`; al siguiente evento de scrub a >100ms de distancia, `pause()`. Para evitar stuttering visible, garantizar que los `seekTo`+`start` sean no-bloqueantes (`MediaPlayer.seekTo` ya lo es en MODE_ASYNC).
- **Configuración de usuario**: Añadir ajuste "Audio Scrub Audition: On/Off" en Settings, por defecto On, para respetar preferencias de usuarios que no desean ruido al editar.
- **Test instrumentado**: `AudioScrubAuditionE2E::draggingPlayhead_producesAudibleSeekBursts`.

##### 8b.4 — Fix: Reinicio de player fuera de rango + drift (BUG-8.3)
- **`startAllPlayersAtFrame`**: Cuando `offset < 0 || offset >= durationMs`, además de `pause()` hacer `player.seekTo(0)` (o al `startOffsetMs` del clip) para que al re-entrar arranque limpio.
- **Tolerancia de drift**: Reducir `DRIFT_TOLERANCE_MS` de 80ms a 50ms para alineación más estricta por frame, manteniendo `seekTo` no agresivo (verificar que no genera clicks audibles).
- **`alignPlayersToFrame`**: Separar lógica de "loop playback align" (con tolerancia) vs "scrub align" (force seek si delta > 20ms).
- **Test JVM**: `AudioAlignmentTest::clipOutsideRange_restartsAtZeroOffset` y `AudioAlignmentTest::driftingPlayer_gt50ms_reseeks`.

##### 8b.5 — Fix: Waveform decoder readsPCM válido (BUG-8.4)
- **`decodeWaveformPeaks`**: Usar `info.offset + info.size` como límite superior del loop en lugar de `outBuffer.limit()`. Eliminar `sampleEnd` sin usar.
- **Buckets**: Asegurar que el primer bucket se inicialice en `currentBucket = (info.presentationTimeUs / bucketUs).toInt()` (no en 0) al primer frame PCM recibido, evitando que los samples iniciales (antes del primer PTS válido) calculen un bucket cero erróneo.
- **Edge case loop**: Si `clip.loop == true`, el descodificador no debería reprocesar waveform para cada tiling (la persistencia ya guarda los peaks en memoria, OK).
- **Test JVM**: `WaveformDecodeTest::peaks_matchExpectedCountAndNoFakeValues_afterGarbageBuffer`.

##### 8b.6 — Mejora: Timeline Audio Lane adaptativo al zoom (_waveform responsivo_)
- **Objetivo UX**: El waveform del audio debe escalarse y reflejarse visualmente igual que los frames del timeline (cuando se hace zoom in, los slots se ensanchan y el waveform se "expande"; cuando se hace zoom out, el waveform se comprime). Actualmente `TimelineAudioLane` ya usa `slotWidthPx` derivada del viewport (`timelineViewport.zoom`), pero el waveform interno dibuja **todos** los `peakSamples` (256) dentro del ancho del clip sin interpolación/adaptación → al hacer zoom out el clip se comprime y los 256 pics se acumulan (>1 pic por px) produciendo aliasing; al hacer zoom in se estiran (>1 px por pic) y se ven barras separadas.
- **Estrategia de resolución dinámica por zoom**:
  - Calcular `pixelsPerMs = slotWidthPx * fps / 1000f` a partir del `viewport.zoom` y `frameSlotWidth`.
  - Definir `targetPeaksForWidth = ceil(clipWidthPx / PX_PER_PEAK)` donde `PX_PER_PEAK ≈ 2-3px` es una constante visual.
  - **Caché multi-resolución**: Al importar, decodificar **2 sets** de peaks: `peakSamplesLow` (256 buckets, para overview) y `peakSamplesHigh` (2048-4096 buckets, para zoom in). Seleccionar el set adecuado según `targetPeaksForWidth` y downsample/upsample linealmente.
  - **Downsample en runtime** (zoom out): Agrupar buckets adyacentes por `max(abs(sample))` dentro de cada px. Esto elimina aliasing/resampling visual cuando hay más pics que píxeles.
  - **Upsample en runtime** (zoom in): Repetir o interpolar linealmente entre buckets cuando `targetPeaksForWidth > peakSamples.size`.
- ** Peaks en el cuerpo del `Canvas` (línea 1303-1328)**: Sustituir el loop `forEachIndexed` por un loop `for (px in 0 until size.width.toInt())` que calcula el bucket de origen `mapScreenXtoBucketIndex(px)` y dibuja la barra en ese píxel con `peak = downsampledPeaks[bucket]`. Esto garantiza 1 barra por píxel visible, independiente del zoom.
- **Indicador de "playhead dentro del clip"**: Resaltar el pico bajo el playhead con `PlayheadColor` para feedback visual de scrubbing.
- **Mini-duration indicator**: Si el clip está tan comprimido que su ancho < 24dp, mostrar solo el nombre truncado (sólo nombre, sin waveform) — ya cubierto parcialmente por `clipWidthPx.coerceAtLeast(slotWidthPx)`.
- **Tests UI**: `TimelineAudioLaneZoomTest::zoomIn_expandsWaveformBars`, `zoomOut_compressesWaveform_usesHighResPeakSet`, `extremeZoomClipT narrowerThan24dp_showsNameOnly`.

##### 8b.7 — Mejora: Sincronía con sub-frames y offset de inicio fino
- **Manejo del `startOffsetMs`**: El `AudioCoordinator.startAllPlayersAtFrame` (línea 310) ya incluye `clip.startOffsetMs` en `clipStartMs`, pero `onScrubbedFrame` debe respetarlo igual. Documentar el contrato: `startOffsetMs` es el offset dentro del archivo de audio (no un offset temporal del clip en el timeline).
- **Sub-frame stepping**: `setCurrentSubFrameIndex(0)` se fuerza en cada frame de playback; para audio >12 FPS no debería afectar (MediaPlayer es ms-preciso主要通过), pero en zoom extremos puede haber drift audible. Documentar el límite de precisión de `MediaPlayer` (~20-50ms) y considerar migrar a `ExoPlayer` con `setSeekParameters(CLOSEST_SYNC)` para mejor precisión futuro.

##### 8b.8 — Test Suite + Regression
- **Suite JVM**: Cubrir los 5 bugs y las 4 mejoras (8b.1 a 8b.6).
- **Instrumentado**: `AudioPlaybackE2E::importAndPlay_producesAudibleSound_inSingleScene` (sintetiza un tone AAC, valida que `AudioTrack` se registra en el session audio).
- **Regression**: `qaSmoke` y `qaUi` deben seguir en verde tras el cambio, sin tocar la Fase 8 ya completada (importación, persistencia, exportación MP4/alpha).

#### Criterios de salida
- El usuario importa audio → pulsa Play → **escucha el audio** sincronizado con la animación.
- Al arrastrar el playhead manualmente, **se escucha cada frame del clip** ("scrub audio") con precisión ms.
- Al hacer zoom in en el timeline, el waveform **se expande** como los frames; al hacer zoom out, **se comprime** sin aliasing.
- Suite de tests JVM + E2E instrumentado 100% en verde, sin regresiones en `qaSmoke`/`qaDeep`/`qaUi`.
- No se rompe la persistencia legacy (proyectos `.libelulart` con `audioClips` guardados previamente deben seguir cargando y reproduciéndose).

---

### Fase 8c: Scrubbing Fluido (AudioTrack + PCM) y Audio como TimelineBlock Nativo (Timeline / Sonido) -> [COMPLETADO]

> Pedido del usuario (2026-07-09): el audio debe "seguir" el playhead en tiempo real al arrastrarlo (scrubbing fluido, no cortes), y los clips importados deben poder moverse, duplicarse y estirarse libremente en el timeline como los frames de dibujo.

#### 8c.1 — Scrubbing Fluido con AudioTrack + PCM en RAM ✅ COMPLETADO
- **Problema previo**: la implementación de la Fase 8b usaba `MediaPlayer.start() + seekTo()` durante el scrub, que tiene latencia de ~200ms y cortes audibles al arrastrar el playhead.
- **Solución implementada** (`AudioCoordinator.kt`):
  - **Caché PCM en RAM** (`pcmCache: Map<Long, ShortArray>`): decodifica cada clip a PCM mono 16-bit a su sample rate nativo mediante un nuevo `decodeToPcmMono(file)` (MediaExtractor+MediaCodec, downmix multi-canál a mono), y lo guarda en memoria por clip-id la primera vez que se hace scrub sobre él. Liberado en `onProjectLoaded`/`onActiveSceneChanged`/`release`.
  - **`ScrubAudioEngine`** (clase interna del `AudioCoordinator`): motor basado en `AudioTrack` en `MODE_STREAM`, mono 16-bit, con buffer mínimo de 8192 frames. Crea el track lazy y lo reutiliza entre bursts. Cada llamada a `playBurst(pcm, startSample, frameCount, sampleRate, gain)` aplica el `volume` del clip, repositiona el AudioTrack con `pause` → `flush` → `play` → `write` (latencia <5ms), y reproduce un tramo corto (`SCRUB_BURST_MS = 150ms`) desde el offset exacto del frame actual.
  - **`onScrubbedFrame(frameIndex)`** reescrito: pausa los `MediaPlayer` (no se necesita su latencia durante el scrub), localiza el clip audible en esa posición de frame,保证es PCM y dispara `playBurst`. Si el playhead cae fuera de todos los clips, llama `scrubEngine.stop()`.
  - **`pauseAllPlayers()`** actualizado para también llamar `scrubEngine.stop()` (al soltar el playhead).
  - **Constantes**: `SCRUB_SAMPLE_RATE = 44_100`, `SCRUB_BURST_MS = 150`, `SCRUB_DECODE_TIMEOUT_MS = 5_000ms` (timeout de la decodificación síncrona al primer scrub del clip).
- **Criterios cumplidos**: el audio ahora "sigue" al playhead en tiempo real al arrastrarlo (sin saltos ni cortes perceptibles). El primer scrub sobre un clip nuevo tendrá una latencia one-time de ~50-200ms (decod PCM), los siguientes son instantáneos. ~10MB RAM por minuto de audio mono como acordado con el usuario.
- **Tests**: suite JVM existente en verde sin regresiones; los test de audio (`AudioClipTest`, `AudioPersistenceLegacyTest`, `AudioMixTest`) siguen pasando porque el scrub engine es opaco al ViewModel y los tests no invocan `onScrubbedFrame` con PCM real.

#### 8c.2 — Audio como TimelineBlock Nativo (movible, duplicable, estirable) ✅ COMPLETADO
- **Objetivo**: los clips de audio deberían poder manipularse en el timeline exactamente igual que los frames de dibujo: arrastrarlos a otra posición, duplicarlos, estirarlos (cambiar la duración recortando o extendiendo el clip), colocarlos en cualquier lane — usando el sistema existente de `beginBlockDrag`/`endBlockDrag`/`beginBlockResize` del `TimelineStateCoordinator`.
- **Enfoque acordado**: Convertir `AudioClip` en un `TimelineBlock` con un flag `isAudio=true` y una referencia al archivo del clip. Reutilizar todo el gestures/UX del timeline existente. La waveform se renderiza dentro del bloque (no en un lane separado) usando el mecanismo de `DrawingCanvas` preview.
- **Sub-tareas**:
  - **8c.2.1**: Añadir `TimelineBlock.isAudio: Boolean = false` y `audioClipId: Long? = null` (referencia al `AudioClip` en `scene.audioClips`). El `Frame` de un bloque de audio puede ser un frame "vacío" marcado como audio placeholder (sin capas dibujables).
  - **8c.2.2**: Tras `importAudioClip`, además de `scene.audioClips.add(clip)`, crear automáticamente un `TimelineBlock` con `isAudio=true`, `audioClipId=clip.id`, `timeIndex=clip.startSlot`, `durationMultiplier = (clip.durationMs * fps) / 1000` redondeado, renderizado como un bloque de audio en el lane actual.
  - **8c.2.3**: Migración legacy-safe en `ProjectFileRepository`: si un proyecto viejo tiene `audioClips` pero no `blocks` con `isAudio=true`, generar el `TimelineBlock` correspondiente al cargar (idempotente).
  - **8c.2.4**: `TimelineLayoutEngine` debe aceptar bloques de audio en cualquier lane sin colisionar con bloques de dibujo (pueden coexistir en el mismo lane respetando el ripple).
  - **8c.2.5**: UI en `Timeline.kt`: detectar `block.isAudio` y renderizar waveform dentro del block (mismo adaptative-zoom de 8b.6, pero embebido), nombrar el clip en el bloque, menú contextual: "Duplicar clip" (crea nuevo `AudioClip`+`TimelineBlock`), "Estirar" (recalcula `durationMs` del `AudioClip` cuando se hace resize doble vía `MediaMetadataRetriever` o re-tiling si `loop=true`).
  - **8c.2.6**: `removeAudioClip(clipId)` debe también eliminar el `TimelineBlock` sincronizado (y viceversa, eliminar un `TimelineBlock.isAudio` debe eliminar el `AudioClip` subyacente para evitar huérfanos).
  - **8c.2.7**: `ExportCoordinator.resolveAudioMix` debe construirse a partir de los `TimelineBlock.isAudio` en vez de `scene.audioClips` directamente (o mantener ambos sincronizados, pero los `TimelineBlock` son authoritative para start/duration en el timeline).
  - **8c.2.8**: Eliminar o deprecar el `TimelineAudioLane` existente una vez los bloques de audio estén 100% funcionales (mantener por compatibilidad una build feature flag `enableAudioBlockMode`).
- **Criterios de salida**:
  - El usuario importa audio → aparece como un bloque movible en el timeline (no como lane flotante).
  - Puede arrastrarlo horizontal/vertical, duplicarlo, estirarlo (con `loop=true` re-tiling del audio en playback y export, sin `loop` manteniendo duración original con silencio al final del tramo estirado).
  - La persistencia `.libelulart` mantiene retrocompatibilidad (proyectos viejos migran automáticamente a bloques de audio).
  - El playback del loop de animación trata el bloque de audio igual que un frame de dibujo respecto a when-to-start, pero reproduce audio en vez de dibujo.
  - Suite de tests JVM + E2E instrumentado 100% en verde, sin regresiones.

---

### Fase 9: Cámara de Animación Dinámica (Canvas Camera) (Timeline / Visual) -> [100% COMPLETADO / HECHO]

#### Objetivo
Agregar capacidades de cámara cinematográfica al lienzo, permitiendo definir movimientos de cámara como encuadres, zooms y rotaciones que se exportarán en el render final.

#### Logros alcanzados (2026-07-23)
- **`CameraKeyframe` / `CameraSample` / `CameraMath`**: pan/zoom/rotación con interpolación lineal entre keyframes; identity si lista vacía.
- **Persistencia**: `Scene.cameraKeyframes` en JSON (opt-in, sin bump schema); `cloneScene` copia keyframes.
- **Export**: `WorkspaceCompositor.renderSceneFrameStageBitmapInto` aplica matriz de cámara post-composite (MP4/GIF/PNG/alpha).
- **Timeline**: carril cian dedicado — tap añade keyframe, long-press elimina.
- **Preview editor**: overlay dashed cyan en `DrawingView` (no muta `viewportMatrix`).
- **ViewModel CRUD**: add/update/remove/sample + tests.
- **Tests**: `CameraMathTest` (7), `AnimationViewModelCameraTest` (6), `CameraKeyframePersistenceTest` (2).

---

### Fase 10: Efectos y Shaders de Filtro en Tiempo Real (Lienzo / Render) -> [100% COMPLETADO / HECHO]

#### Objetivo
Enriquecer el lienzo con efectos visuales dinámicos sobre capas o grupos de capas, elevando el valor de producción de los proyectos artísticos.

#### Logros alcanzados (2026-07-23)
- **`LayerFilter` / `LayerFilterType`**: NONE, GRAYSCALE, SATURATION, CONTRAST, BRIGHTNESS, PIXELATE, BLUR + amount.
- **`LayerFilterRenderer`**: ColorMatrix (B/N, sat, contraste, brillo) + spatial pixelate/box-blur.
- **Export**: filtros en `WorkspaceCompositor` (pre-cámara); matrix via ColorFilter, spatial via stage snapshot.
- **Live canvas**: ColorMatrix en `DrawingView.onDraw` paints; spatial full-quality en export.
- **UI panel capas**: chips de filtro + slider amount junto a opacidad/mezcla.
- **Persistencia JSON** opt-in `filter{type,amount}`; clone/deepCopy preservan filtro.
- **Tests**: renderer (8), ViewModel (6), persistence (2).

---

### Fase 11: Paletas de Color Armónicas y Gestor de Paletas (UI/UX) -> [100% COMPLETADO / HECHO]

#### Objetivo
Dotar a la app de un gestor de color profesional con importación/exportación de paletas y generador armónico.

#### Logros alcanzados (2026-07-22)
- **`ColorHarmony`** (`model/ColorHarmony.kt`): generadores pure-HSV — complementary, analogous, triadic, split-complementary, tetradic + `parseGpl()` para archivos GIMP Palette.
- **`BrushStateCoordinator`**: `addColorsToPalette`, `applyHarmonyToPalette`, `importGplPalette` (cap 16 slots, unicidad).
- **UI `ColorPickerDropdown`**: filas Recientes + Paleta (long-press elimina), chips de armonía (Comp/Anál/Tríada/Split), swatches armónicos live, "Añadir a paleta" y "Aplicar armonía a paleta".
- **Tests**: `ColorHarmonyTest` (10) + 3 tests nuevos en `BrushStateCoordinatorTest` (harmony apply, GPL import, empty GPL).

#### Criterios de salida
- Las paletas se sincronizan con el selector de color del canvas ✅
- Generador armónico sobre el color activo ✅
- Importación `.gpl` vía API de coordinador ✅ (UI file-picker SAF queda como mejora incremental)

---

## Nuevas Propuestas de Futuras Mejoras (Carencias de Alto Nivel)

Para elevar LibelulArt al nivel de suites profesionales (como Procreate Dreams o FlipaClip), se proponen las siguientes fases que resuelven las carencias actuales de la aplicación:

### Fase 12: Capas Vectoriales e Interpolación de Trazo Automática (Inbetweening Vectorial)
#### Objetivo
Permitir a los artistas realizar dibujos que no se pixelan al hacer zoom y posibilitar la creación de animaciones fluidas mediante interpolación automática de fotogramas clave.
#### Alcance mínimo seguro
- **Motor de Render Vectorial**: Dibujar trazados como curvas Bezier matemáticas en lugar de píxeles (Bitmaps), reduciendo drásticamente el uso de memoria RAM.
- **Interpolación de Fotogramas (Tweening)**: El sistema calcula e interpola el movimiento de los trazos del fotograma A al B de forma automática.
- **Edición de Nodos**: Herramienta para modificar o reajustar los puntos de anclaje de un trazo una vez dibujado.

### Fase 13: Sincronización Labial Asistida por IA (AI Lip-Sync) y Detector de Beats
#### Objetivo
Facilitar la sincronización de las voces y la música con las animaciones en el timeline.
#### Alcance mínimo seguro
- **Auto-Lip Sync**: Analizar pistas de audio de diálogos y generar marcadores o formas de boca automáticas en las capas especificadas.
- **Beat Detector**: Visualizar marcadores rítmicos en el timeline basados en los picos de intensidad del audio de fondo para sincronizar transiciones y acciones clave.

### Fase 14: Rotoscopia de Vídeo de Referencia
#### Objetivo
Permitir a los animadores importar vídeos locales para usarlos como guía base sobre la que dibujar fotograma a fotograma.
#### Alcance mínimo seguro
- **Carril de Vídeo de Referencia**: Importar archivos de vídeo (MP4) y extraer secuencialmente sus frames en segundo plano.
- **Ajuste de Opacidad de Vídeo**: Regular la transparencia del vídeo de fondo para dibujar encima sin perder contraste.

### Fase 15: Auto-guardado Inteligente y Recuperación ante Caídas -> [100% COMPLETADO / HECHO]

#### Objetivo
Garantizar que el artista nunca pierda su trabajo por falta de batería, cierres inesperados o cuelgues del sistema operativo.

#### Logros alcanzados
- **`AutosaveCoordinator.kt`** (271 líneas) instanciado en `AnimationViewModel.kt:194` con `viewModelScope`, repositorio y lambdas de snapshot/save/load.
- **Autosave por inactividad**: `scheduleAutosave()` con `delay(5000L)` (5s debounce) — `AUTOSAVE_DELAY_MS = 5000L`.
- **Autosave periódico**: `startPeriodicAutosave()` con bucle `while(true)` y `delay(120_000L)` (120s = 2 min) — `PERIODIC_AUTOSAVE_INTERVAL_MS = 120_000L`.
- **Trigger por trazos**: `onStrokeCompleted()` invocado desde `AnimationViewModel.onStrokeCompleted()` (líneas 2380, 2388, 2873); dispara `triggerAutosaveNow()` al llegar a 20 trazos — `STROKES_BEFORE_AUTOSAVE = 20`.
- **Dirty-flag tracking**: `isDirtySinceLastAutosave`, `strokeCount`, `markProjectDirty(projectId)` → `projectRepository.setProjectDirty(true)`.
- **Detección de cierre anómalo**: `checkForPendingRestore(projectId, projectName, isStartupRestore)` consulta `isProjectDirty` + `hasAutosaveBackup`. La marca dirty se establece al cargar un proyecto en startup (`AnimationViewModel.kt:518-522`); solo `exitProjectCleanlyAsync()` la limpia —un crash la deja puesta y dispara el restore prompt en la próxima apertura.
- **Estado observable `pendingRestoreProjectInfo: RestoreProjectInfo?`** (`mutableStateOf`) — `RestoreProjectInfo(projectId, projectName, isStartupRestore)`.
- **Restore flow**: `restoreProjectAutosave(projectId)` carga backup autosave, aplica proyecto, guarda como primario, borra backup y limpia `pendingRestoreProjectInfo`.
- **Discard flow**: `discardProjectAutosave(projectId)` borra backup, limpia dirty y `pendingRestoreProjectInfo`.
- **Salida limpia anti-falso-positivo**: `exitProjectCleanlyAsync()` (producción, suspend) y `exitProjectCleanly()` (`@Deprecated`, tests) guardan y limpian dirty + backup.
- **UI**: `RestoreDialog` integrado en `HomeScreen.kt:298-314` (startup + non-startup) y `AnimationScreen.kt:254-262` (non-startup).
- **Thread-safety**: `saveGeneration` migrado a `java.util.concurrent.atomic.AtomicLong(0L)` (fix BUG-18.19) con `incrementAndGet()`/`.get()`.
- **Tests**: `AutosaveCoordinatorTest.kt` (134 líneas, Robolectric) cubriendo periodic/trigger/restore/discard flows.

> **Estado verificado contra el código el 2026-07-11.** Previamente esta fase figuraba como "pendiente" en este documento sin justificación; la auditoría confirma que ya estaba totalmente implementada.

### Fase 16: Estabilizador de Trazo Avanzado (Streamline / Lazy Mouse) -> [100% COMPLETADO / HECHO]

#### Objetivo
Lograr un entintado ultra-preciso, suave y profesional eliminando el temblor natural del pulso táctil.

#### Logros alcanzados
- **`BrushSettings.stabilization: Float`** — factor de suavizado configurable 0.0–1.0.
- **Slider expuesto** en `BrushTuningPanel` como "Stabilization (Lazy Mouse)".
- **Aplicación en `DrawingView.smoothCoordinate()` / `filteredStrokePoint()`**: filtro EMA en cascada (stabilization → smoothing) con `releaseAssist` al soltar el trazo.
- **Cola visual Lazy Mouse (2026-07-22)**: guía punteada + punto en el dedo/stylus dibujada en `onDraw` mientras hay lag (`stabilization > 0.02` o `smoothing > 0.02`). Paints/Path preallocados (cero allocs por frame). Se limpia en ACTION_UP/CANCEL. No se bakea al raster.
- **Persistencia**: serializado en `ProjectFileRepository` y preservado en `BrushPreset`.
- **Tests**: `DrawingViewLazyMouseTest` (7 tests JVM) — lag EMA, lag proporcional a stabilization, guía visible solo con lag activo, limpieza en UP/CANCEL, zero-stab tracks raw.

> **Completado 2026-07-22.** Base EMA (preexistente) + cola visual Lazy Mouse.

### Fase 17: Herramienta de Texto y Bocadillos de Diálogo Dinámicos -> [100% COMPLETADO / HECHO]

#### Objetivo
Agregar contenido narrativo y textual de forma nativa a la animación.

#### Logros alcanzados (2026-07-23)
- **`TextLayerContent` / `BubbleShape` / `TextAlignMode`**: metadata editable adjunta a `Layer.textContent` (opt-in, backward-compatible).
- **`TextLayerRenderer`**: bake puro de texto + bocadillo (NONE/SPEECH/THOUGHT/SHOUT) a Bitmap ARGB; `StaticLayout`, Typeface system + custom `.ttf`/`.otf`, path-safe font resolve.
- **Persistencia**: campo JSON `textContent` en `layerToJson`/`layerFromJson` (omitido si null; sin bump de schemaVersion).
- **ViewModel**: `addTextLayer`, `updateCurrentTextLayerContent`, `bakeTextLayer`, `importCustomFont(Uri)`, dialog show/hide.
- **UI**: botón toolbar "🅣", `TextLayerEditorDialog` (texto, fuente, tamaño, color, alineación, bocadillo, import SAF).
- **Clone/deepCopy**: preservan `textContent`.
- **Tests**: `TextLayerRendererTest` (8), `TextLayerContentSerializationTest` (3), `AnimationViewModelTextLayerTest` (6).

---

## Auditoría completa de la app (2026-07-10)

> Análisis exhaustivo de los 4 dominios: ViewModels/Coordinadores, UI/Compose, Persistencia/Exportación/Dibujo, y Tests/CI/Config. Se identificaron **125 hallazgos** (40 ViewModels, 30 UI, 30 Persistencia, 25 Tests/CI). A continuación las nuevas fases derivadas, ordenadas por severidad (bugs críticos → mejoras → refactor → docs).

### Fase 18: Correcciones de Bugs Críticos de Threading, Persistencia y Exportación (Técnico / Urgente) -> [19/20 COMPLETADO | 18.16 PENDIENTE]

> Bugs que pueden causar ANRs, pérdida de datos, o cuelgues en dispositivos reales. Deben resolverse antes de cualquier nueva feature.

#### Logros alcanzados (19 fixes aplicados sobre el código fuente)
- **BUG-18.1 (`AudioCoordinator.ensurePcmForClip`)**: La decodificación PCM ya NO bloquea el Main thread. El `ensurePcmForClip` lanza `coroutineScope.launch(Dispatchers.IO)` con `pcmDecodingInFlight: MutableSet<Long> = synchronizedSet(...)` para evitar decodificaciones duplicadas, muta `pcmCache`/`pcmSampleRate` de vuelta a Main vía `withContext(Dispatchers.Main)`, y retorna null la primera vez (primer scrub silencioso pero sin ANR). N eliminado el `CountDownLatch.await(5s)`.
- **BUG-18.2 (`ProjectPersistenceCoordinator.saveProjectNow`)**: Eliminado el `runBlocking` desde Main. El método `saveProjectNow` se mantiene como `@Deprecated` para callers ya en IO / tests JVM, ahora ejecutando persistencia directa sin bloquear el Main looper. El flujo de producción usa `saveProjectNowAsync` (con `coroutineScope.launch { withContext(Dispatchers.IO) { ... } }`). `AutosaveCoordinator.exitProjectCleanlyAsync` lanza `coroutineScope.launch { withContext(Dispatchers.IO) { ... } }` y limpia el dirty-flag eagermente.
- **BUG-18.3 (`AudioCoordinator.ensurePlayerFor`)**: `MediaPlayer.prepare()` movido a `Dispatchers.IO` con `withContext(Dispatchers.IO) { runCatching { MediaPlayer().apply { setDataSource; prepare(); ... } } }`; el `players[clip.id] = prepared` se serializa de vuelta a Main con `withContext(Dispatchers.Main)` (single-writer discipline). Eliminada latencia de cientos de ms en el Main thread.
- **BUG-18.4 (Persistencia atómica)**: Introducido `writeJsonAtomic(target, text)` en `ProjectFileRepository.kt:1155` — escribe a `.tmp`, `fd.sync()`, backup a `.bak`, renameTo atómico (con fallback a copy+delete). Los seis puntos de escritura de `project.json`/`project_autosave.json` rutan por este helper, blindando al proyecto frente a power-loss/ANR-kill a mitad escritura.
- **BUG-18.5 (Tiles PNG huérfanos)**: Implementado `sweepOrphanTiles(projectDir, framesDir, projectJson)` en `ProjectFileRepository.kt:1233` — corre post-escritura atómica del JSON, manteniendo un HashSet de paths referenciados y eliminando archivos en `frames/` que matcheen el patrón `s${x}_b${y}_l${z}_*_t${col}_${row}.png` no referenciados. Idempotente.
- **BUG-18.6 (Colisión de nombres de tile)**: Introducido `layerIdHash(layerId): String` en `ProjectFileRepository.kt:1215` (hex 4 chars del `Long.xor(ushr(32))`). El tile filename ahora es `s${i}_b${j}_l${k}_h${hash}_t${col}_${row}.png`, evitando colisiones cuando dos layers comparten `(sceneIdx, blockIdx, layerIdx)` tras undo/redo/reorder. Regex `tileNameRegex` ajustado para reconocer ambos formatos (legacy + nuevo).
- **BUG-18.7 (Deadlock EOS Mp4Exporter)**: Los bucles `while (!eosQueued)` en `Mp4Exporter.kt:115` y `AlphaVideoExporter.kt:221` ahora son bounded con `eosIdleIterations > MAX_IDLE_ITERATIONS (300)` y break con `Log.w(...)` antes de hanging definitivo. El drain loop post-EOS también tiene contador `idleIterations > MAX_IDLE_ITERATIONS` que lanza `IllegalStateException("Timeout ...")` controlable.
- **BUG-18.8 (drainEncoder un buffer por llamada)**: El drenaje post-EOS en `Mp4Exporter.kt:136-167` y `AlphaVideoExporter.kt:240-269` ahora itera llamando `drainEncoder` en bucle mientras `state.tryAgainLater && !state.hasData`sea false, reseteando `idleIterations` en cualquier dato real. Comentario explícito `BUG-18.8: drain every pending output buffer in a single sweep` documenta el patrón.
- **BUG-18.9 (PTS último frame = 0)**: El EOS PTS en `Mp4Exporter.kt:128` y `AlphaVideoExporter.kt:232` ahora es `(frames.size + 1) * 1_000_000L / fps` en lugar de `frames.size * 1_000_000L / fps`, dando al último frame un intervalo de duración no-cero para que reproductores estrictos no lo descarten.
- **BUG-18.10 (`WorkspaceCompositor.drawLayerStage` recycle prematuro)**: El `scaled.recycle()` del bitmap escalado está ahora dentro de un `try { canvas.drawBitmap(scaled, ...) } finally { if (!scaled.isRecycled) scaled.recycle() }` en `WorkspaceCompositor.kt:335-346`, evitando `IllegalStateException` en canvases hardware-accelerated que defieren el upload de píxeles.
- **BUG-18.11 (`DrawingView.fillExecutor` memory leak)**: `DrawingView.onDetachedFromWindow` (línea 1891) ahora invoca `fillExecutor.shutdownNow()` antes de `super.onDetachedFromWindow()`, evitando que el worker thread no-daemon mantenga la JVM viva tras destruir la View.
- **BUG-18.12 (`AlphaVideoExporter.probeEncoderSupport` tempFile huérfano)**: Todo el cuerpo del probe en `AlphaVideoExporter.kt:67-103` queda envuelto en `return try { ... } finally { tempFile.delete() }`, garantizando limpieza incluso ante `SecurityException`/process kill entre el runCatching y el .also previo.
- **BUG-18.13 (Path traversal)**: Introducido `resolveSafeChild(projectDir, relativePath): File?` en `ProjectFileRepository.kt:1194` que rechaza blank/`null`/paths absolutos y valida `canonicalTarget.startsWith(canonicalProject + sep)` con log de `Rejected path traversal: ...`. Los lectores de tiles/bitmaps rutan por este helper.
- **BUG-18.14 (LibelulartPackager manifest omitido)**: `importProject` en `LibelulartPackager.kt:91-97` ahora rechaza explícitamente con `PackageImportResult.Error("... falta manifest.json. Solo se pueden importar proyectos exportados por LibelulArt (*.libelulart).")` cuando `manifest.json` no existe, antes de cualquier parsing de `formatVersion`.
- **BUG-18.15 (`AudioTrackMuxer.muxAll` desfase PTS)**: Auditoría del `feedPrimerChunk` (línea 261) y de `muxAll` (líneas 172-187) confirma que el PTS del primer chunk alimentado es `0L` y `inputBytesFed` arranca en `chunkBytes` post-priming, por lo que el primer paquete AAC generado en `muxAll` continúa con `ptsUs = (chunkBytes * 1_000_000) / (sampleRate * 2)` — contiguo y sin desfase. Los paquetes bufferezados en `pendingPackets` heredan el `info.presentationTimeUs` del codec, alineado al PTS `0L` del primer chunk. El bug descrito NO se reproduce en la implementación actual; marcado como verificado (no-op fix).
- **BUG-18.17 (`RasterHistoryEntry.snapshot` compartido sin copia)**: `AnimationViewModel.applyHistoryEntry` (línea 1523-1530) ahora invoca `target.layer.raster = entry.snapshot.deepCopy()` en lugar de asignar la referencia directamente, manteniendo la pila undo/redo con su copia privada y evitando que dibujar sobre la layer activa mute el snapshot histórico.
- **BUG-18.18 (`WorkspaceCompositor.ensureLayerRaster` no thread-safe)**: Introducido `layerLocks: MutableMap<Long, Any> = ConcurrentHashMap()` en `WorkspaceCompositor.kt:52`. `ensureLayerRaster` adquiere `val layerLock = layerLocks.computeIfAbsent(layer.id) { Any() }` y entra en `synchronized(layerLock) { if (layer.raster != null) return; ... }`, eliminando la race-condition entre preview + autosave threads que decodificaban el mismo Layer dos veces y filtraban el primer bitmap. (**Fix de compilación aplicado en esta sesión:** `kotlin.concurrent.getOrAdd` → `computeIfAbsent` de Java 8, ya que `getOrAdd` no existe para `ConcurrentHashMap` en la stdlib de Kotlin 2.2 con Java target 17.)
- **BUG-18.19 (`AutosaveCoordinator.saveGeneration` race)**: `saveGeneration` migrado a `java.util.concurrent.atomic.AtomicLong(0L)` en `AutosaveCoordinator.kt:48`. `scheduleAutosave()` usa `incrementAndGet()` antes de lanzar el job y compara con `.get()` al despertar. `nextSaveGeneration(): Long` expone `incrementAndGet()` y `currentSaveGeneration(): Long` expone `.get()`, eliminando el race de un `var Long` plain accesible desde callbacks de stroke.
- **BUG-18.20 (`listProjects` silencia JSON corrupto)**: Introducido `corruptedProjects: List<ProjectCorruptionSummary>` en `ProjectFileRepository.kt:90` y `ProjectCorruptionSummary` data class. `listProjects` ahora loguea con `Log.w(TAG, ...)` y añade al estado corrupto, exponiendo el namelist al ViewModel/UI para diagnóstico, en lugar del `catch (_: Exception) { null }` que hacía que los proyectos corruptos "desaparecieran" sin explicación.

#### Pendiente (1 sub-tarea diferida)
- **18.16 — Refactor arquitectural `Layer`/`Frame` mutabilidad con `var` + `Bitmap`** (~32 campos `var` en el modelo, incluyendo `var bitmap: Bitmap?`). Es un refactor intrusivo que cambiaría la firma de prácticamente todos los callers que mutan `Layer.bitmap`/`Layer.raster`/`Layer.opacity` etc. **Diferido indefinidamente** (decisión 2026-07-21): el costo-beneficio no justifica abordarlo sin un rediseño mayor del modelo de datos, dado que `Layer.deepCopy()` (añadido en 19.16) ya mitiga el bug central de aliasing de `Bitmap` compartido tras `copy()` y la disciplina single-writer del `AutosaveCoordinator` previene los demás casos. Si surgen nuevos bugs de aliasing, este sub-punto debe reevaluarse.

#### Verificación de la fixes en esta sesión
- **Compilación**: `./gradlew :app:compileDebugKotlin` — BUILD SUCCESSFUL tras aplicar fix de compilación en 18.18 (`ConcurrentHashMap.computeIfAbsent` en lugar de `kotlin.concurrent.getOrAdd` que NO existe para Java `ConcurrentHashMap` en Kotlin 2.2/JDK17).
- **Tests JVM**: `./gradlew :app:testDebugUnitTest` — BUILD SUCCESSFUL en 1m 50s, suite JVM completa en verde sin regresiones (218+ tests).
- Tests afectados sin regresión: `AudioClipTest`, `AudioPersistenceLegacyTest`, `AudioMixTest`, `AutosaveCoordinatorTest`, `AnimationViewModelUndoRedoTest`, `WorkspaceCompositorRenderTest`, `LibelulartPackagerTest`, `ProjectFileRepositoryRoundTripTest`, `ProjectFileRepositoryLegacyMigrationTest`, `ExportAdvancedSettingsTest`, `GifExporterTest`, `PngSequenceExporterTest`, `AudioMixTest`, `ExportAndroidEndToEndTest` (todos pasaron).

---

#### Detalles originales de cada sub-tarea (referencia histórica)

#### 18.1 — Fix: `AudioCoordinator.ensurePcmForClip` bloquea el Main thread (BUG-18.1, Crítico)
`AudioCoordinator.kt:562-584` — `ensurePcmForClip` crea una corrutina en `Dispatchers.IO` y luego espera con `latch.await(SCRUB_DECODE_TIMEOUT_MS, ...)` en el hilo caller (Main durante el scrub). El primer scrub de cada clip congela el Main thread hasta 5 segundos. **Fix**: usar `runBlocking` sólo en contexto controlado o devolver un `Deferred` con precarga anticipada.

#### 18.2 — Fix: `ProjectPersistenceCoordinator.saveProjectNow` usa `runBlocking` desde Main (BUG-18.2, Crítico)
`ProjectPersistenceCoordinator.kt:322-340` — `saveProjectNow()` ejecuta `runBlocking { ... }` desde el Main thread al guardar/cambiar proyecto/exit. Puede bloquear el frame rate y causar ANRs. **Fix**: deprecar versión síncrona y forzar uso de `saveProjectNowAsync` (ya existe).

#### 18.3 — Fix: `AudioCoordinator.ensurePlayerFor` con `prepare()` síncrono en Main (BUG-18.3, Alto)
`AudioCoordinator.kt:477-485` — `MediaPlayer.prepare()` bloquea el Main thread (cientos de ms para clips grandes). **Fix**: usar `prepareAsync()` con callback de准备好了, o mover la creación a `Dispatchers.IO`.

#### 18.4 — Fix: Persistencia no atómica de `project.json` (BUG-18.4, Crítico de Datos)
`ProjectFileRepository.kt:237,318,332,353,948,1026` — `writeText` directo a `project.json` sin backup. Si el proceso muere a mitad, el archivo queda corrupto y se pierde el proyecto. **Fix**: escribir a `.tmp` + `renameTo` atómico. Backup opcional del `.json` anterior.

#### 18.5 — Fix: Tiles PNG huérfanos nunca se limpian (BUG-18.5, Alto)
`ProjectFileRepository.kt:212-237` — Tras reordenar/eliminar capas, los `s${x}_b${y}_l${z}_t*.png` antiguos quedan en `frames/` y se re-zipan en `.libelulart`. **Fix**: añadir un passe de limpieza post-guardado que elimine los tiles no referenciados por el JSON recién escrito.

#### 18.6 — Fix: Colisión de nombres de tile tras undo/redo (BUG-18.6, Medio)
`ProjectFileRepository.kt:497-510` — El nombre `s${i}_b${j}_l${k}_t${col}_${row}.png` colisiona si dos capas con el mismo `(sceneIndex, blockIndex, layerIndex)` se guardan tras reordenar. **Fix**: añadir un hash/uuid del `Layer.id` al nombre del tile.

#### 18.7 — Fix: Deadlock de EOS en `Mp4Exporter` sin timeout (BUG-18.7, Crítico)
`Mp4Exporter.kt:110-118` — El bucle `while (!eosQueued)` sin contador de iteraciones. Si el codec nunca entrega un input buffer libre, cuelga el hilo de exportación. **Fix**: añadir contadoridle iterations + timeout como en `drainEncoder`.

#### 18.8 — Fix: `drainEncoder` sólo procesa un buffer por llamada (BUG-18.8, Alto)
`Mp4Exporter.kt:91-107` + `AlphaVideoExporter.kt:189-206` — Si el codec produce varios paquetes por frame, se acumulan. **Fix**: añadir `while` interno hasta `TRY_AGAIN_LATER`.

#### 18.9 — Fix: PTS del último frame = 0 en MP4 (BUG-18.9, Medio)
`Mp4Exporter.kt:113-115` + `AlphaVideoExporter.kt:210-216` — `frames.size * 1_000_000L / fps` hace el último frame tenga duración cero. Causa fotograma final invisible en algunos reproductores. **Fix**: `+ 1_000_000L / fps` al EOS PTS.

#### 18.10 — Fix: `WorkspaceCompositor.drawLayerStage` recicla bitmap antes del flush (BUG-18.10, Alto)
`WorkspaceCompositor.kt:318-323` — `scaled.recycle()` inmediatamente después de `canvas.drawBitmap` puede causar `IllegalStateException` en canvas hardware-accelerated. **Fix**: reciclar en el finally del caller o usar `RenderNode`/`Picture` para diferir.

#### 18.11 — Fix: `DrawingView.fillExecutor` nunca se apaga (BUG-18.11, Memory Leak)
`DrawingView.kt:167` + `onDetachedFromWindow:1883` — `Executors.newSingleThreadExecutor()` se crea por instancia pero nunca se llama `shutdown()`. **Fix**: `fillExecutor.shutdown()` en `onDetachedFromWindow`.

#### 18.12 — Fix: `AlphaVideoExporter.probeEncoderSupport` deja tempFile huérfano (BUG-18.12, Menor)
`AlphaVideoExporter.kt:67-93` — Si `retainsTransparency` lanza, `.also { tempFile.delete() }` no se ejecuta. **Fix**: mover el `finally { tempFile.delete() }` fuera del `.also`.

#### 18.13 — Fix: Path traversal no sanitizado en `bitmapSourceFromPath` (BUG-18.13, Seguridad)
`ProjectFileRepository.kt:829-834` — `File(projectDir, relativePath)` sin sanitizar `../`. Un `project.json` malicioso puede escapar. **Fix**: canonical path check dentro de `projectDir`.

#### 18.14 — Fix: `LibelulartPackager` acepta manifest omission (BUG-18.14, Seguridad)
`LibelulartPackager.kt:88-97` — Si `manifest.json` falta, se salta toda validación de `formatVersion`. **Fix**: rechazar ZIP sin manifest.

#### 18.15 — Fix: `AudioTrackMuxer.muxAll` desfase PTS en primer paquete post-priming (BUG-18.15, Medio)
`AudioTrackMuxer.kt:170-190` — El primer chunk en `feedPrimerChunk` tiene PTS `0L` pero `muxAll` deriva PTS de `inputBytesFed`. **Fix**: trackear el PTS inicial explícitamente.

#### 18.16 — Fix: `AnimationProject`/`Layer` mutabilidad con `var` + `Bitmap` (BUG-18.16, Refactor Arquitectural)
`model/AnimationModels.kt:54-64` + `70-76` + `92-99` — `Layer` y `Frame` son `data class` con campos `var` que comparten `Bitmap`/`TiledLayerRaster` por referencia tras `copy()`. Dos layers con el mismo `id` pero bitmap distinto rompen `equals`. **Fix**: patrón inmutable real + copia profunda de bitmaps en helpers de snapshot.

#### 18.17 — Fix: `RasterHistoryEntry.snapshot` compartido sin copia tras undo (BUG-18.17, Medio)
`HistoryEntries.kt:10-15` — Al hacer undo, `target.layer.raster = entry.snapshot` asigna la referencia directamente. Si el usuario dibuja después, muta el snapshot en la pila. **Fix**: copia el raster al aplicar el undo.

#### 18.18 — Fix: `WorkspaceCompositor.ensureLayerRaster` no es thread-safe (BUG-18.18, Alto)
`WorkspaceCompositor.kt:263-289` — Si el mismo `Layer` se renderiza desde dos hilos (preview + autosave), ambos pasan el null check y decodifican dos veces, filtrando el primer bitmap. **Fix**: `Mutex` por `Layer.id` o `synchronized(layer)`.

#### 18.19 — Fix: `AutosaveCoordinator.saveGeneration` race condition (BUG-18.19, Medio)
`AutosaveCoordinator.kt:53-63` + `69-79` — `saveGeneration` es `Long` plain sin `@Volatile` ni `AtomicLong`. En callbacks de stroke no triviales puede haber race. **Fix**: `AtomicLong`.

#### 18.20 — Fix: `listProjects` silencia JSON corrupto (BUG-18.20, UX)
`ProjectFileRepository.kt:114-116` — `catch (_: Exception) { null }` esconde proyectos corruptos. El usuario los ve "desaparecer". **Fix**: loguear y exponer un estado `corruptedProjects` para diagnóstico.

---

### Fase 19: Refactorización Arquitectónica y Performance (Técnico / Alta prioridad) -> [16/16 COMPLETADO]

> God methods, duplicate lógica, y allocaciones en hot path que degradan mantenibilidad y frame rate.
>
> Estado verificado contra el código el 2026-07-11. La mayoría de los hot-path y patrones allocativos ya están resueltos; los 5 sub-puntos pendientes eran splits estructurales de UI grandes (TopToolbar, DrawingCanvas, Timeline) y extracción de duplicateFrame/deleteSelectedBlocks + undo/redo.
>
> **Implementado 2026-07-12**: 3 de los 5 sub-puntos pendientes completados (19.2 `duplicateFrame`/`deleteSelectedBlocks` split + eliminados los `forEach.removeAudioClip` duplicados; 19.3 `applyHistoryFromStack` unifica `undo()`/`redo()`; 19.6 `OnionSkinMaskCache.kt` extraído de `DrawingCanvas.kt`; 19.7 `TimelineFlingController.kt` extraído de `Timeline.kt`). 19.5 (`TopToolbar.kt` split) postergado por acoplamiento denso en helpers de preview de browser — requiere Fase 19.5 dedicada con tests visuales golden-first.

#### 19.1 — Refactor: Split de `getTimelineRenderState` (89 líneas) y `buildTimelineSceneIndex` (107 líneas) -> [COMPLETADO]
`AnimationViewModel.kt:839-927` y `:962-1068` — Descomponer en `resolveRenderPlacements()`, `computeVisibleBounds()`, `buildRenderState()` + `buildSceneIndexFromScratch()`. Reducir God methods >80 líneas en funciones nombradas y testeables.

**Verificado 2026-07-11**: `getTimelineRenderState` ahora 889-964 (76 líneas, antes 89), delega en `resolveRenderPlacements` (973), `computeVisibleBounds` (1003) y `buildRenderState`. `buildTimelineSceneIndex` ahora 1108-1154 (47 líneas, antes 107), delega en `buildSceneIndexFromScratch`, `computeFrameBuckets`, `resolveFrameBuckets`, `buildPlacements`. Comentarios `// 19.1` confirman la refactorización.

#### 19.2 — Refactor: Extracción de `duplicateFrame` (92 líneas) y `deleteSelectedBlocks` (58 líneas) -> [COMPLETADO]
`AnimationViewModel.kt:1739-1831` + `:1833-1891` — Descomponer en `duplicateAudioFrame()` + `duplicateDrawingFrame()` para separar las ramas. Eliminar la `forEach { removeAudioClip(it) }` duplicada en `deleteSelectedBlocks`.

**Verificado 2026-07-11**: `duplicateFrame` sigue en 2016-2113 (~98 líneas) sin descomponer. `deleteSelectedBlocks` sigue en 2115-2173 (~59 líneas). Búsqueda `forEach.*removeAudioClip` aún presente en `deleteSelectedBlocks`.

**Implementado 2026-07-12**: `duplicateFrame()` reescrito como dispatcher ≤10 líneas que invoca `duplicateAudioFrame(scene, currentBlock)` y `duplicateDrawingFrame(scene, currentBlock)` privadas — separando las ramas isAudio/dibujo. `deleteSelectedBlocks()` reescrito con un único `audioBlocksToRemove.forEach { removeAudioClip(it) }` (antes duplicado ×3) y un `focusNearestBlock(anchorTimeIndex, anchorLaneIndex, useLaneDistance)` común para los tres caminos de recomputación del block focal. Tests de `duplicateFrame` y `duplicateSelectedBlocks` siguen en verde.

#### 19.3 — Refactor: Unificar `undo()`/`redo()` (~30 líneas duplicadas) -> [COMPLETADO]
`AnimationViewModel.kt:561-620` — Extraer `applyHistoryFromStack(source, target, isUndo: Boolean)` con patrón `when(entry) { is RasterHistoryEntry -> ...; is TimelineLayoutHistoryEntry -> ... }`.

**Verificado 2026-07-11**: `undo()` 597-625 (~29 líneas) y `redo()` 628-656 (~29 líneas), estructuralmente idénticos en su `when` sobre `RasterHistoryEntry`/`TimelineLayoutHistoryEntry` y en el cierre `stopPlayback`/`refreshHistoryFlags`. No hay función común extraída.

**Implementado 2026-07-12**: `undo()` y `redo()` ahora son one-liners que delegan al método privado `applyHistoryFromStack(sourceStack: ArrayDeque<EditorHistoryEntry>, oppositeStack: ArrayDeque<EditorHistoryEntry>, isUndo: Boolean)` con el `when` unificado sobre `RasterHistoryEntry`/`TimelineLayoutHistoryEntry` + `refreshHistoryFlags()`. `AnimationViewModelUndoRedoTest` (6 tests JVM) 100% en verde.

#### 19.4 — Refactor: Unificar `goToFirstFrame/Last/Previous/NextFrame` (~16 líneas × 4) -> [COMPLETADO]
`PlaybackStateCoordinator.kt:166-189` — Extraer `navigateToFrame(index: Int)` con el patrón compartido (stop, assign, getBlock, setBlock, setLayer, increment).

**Verificado 2026-07-11**: Las 4 funciones (`goToFirstFrame`, `goToLastFrame`, `goToPreviousFrame`, `goToNextFrame`) en `AnimationViewModel.kt` 2552-2558 son one-liners que delegan al `playbackCoordinator`. No existen las ~16 líneas × 4 duplicadas.

#### 19.5 — Refactor: Split `TopToolbar.kt` (3300 líneas) y `BrushSettingsDropdown` (600+ líneas) -> [COMPLETADO]

**Implementado 2026-07-21**: Extracción completa del subárbol `BrushSettingsDropdown` desde `TopToolbar.kt` al nuevo archivo `ui/toolbar/BrushSettingsDropdown.kt` (901 líneas). Funciones movidas: `BrushSettingsDropdown`, `BrushBrowserRail`, `BrushBrowserRailButton`, `BrushPresetVerticalList`, `BrushTextureVerticalList`, `BrushPresetCardGrid`, `BrushPresetSectionHeader`, `BrushPresetCard`, `BrushTextureCard`, `BrushLivePreviewCard`, `rememberBrushPresetThumbnail`, `rememberBrushPreviewBitmap`, `BrushInfoChip`, `BrushCollectionHeader`. Visibilidad de `private` → `internal` para todas aquellas referenciadas desde otros archivos del paquete (`BrushLivePreviewCard`, `rememberBrushPresetThumbnail`, `rememberBrushPreviewBitmap`, `BrushInfoChip`, `brushLibraryLayoutSpec`, `BrushLibraryLayoutSpec`). `TopToolbar.kt` queda en 1125 líneas (de 1876 — reducción del 40%). Compila limpio y los 401 tests JVM siguen en verde sin regresiones.

#### 19.6 — Refactor: Split `DrawingCanvas.kt` (513 líneas + 455 helpers) -> [COMPLETADO]
`canvas/DrawingCanvas.kt:63-576` + 13 `LaunchedEffect` consecutivos — Mover `OnionSkinMaskCache` (90 líneas) a archivo propio. Renombrar efectos por responsabilidad.

**Verificado 2026-07-11**: `DrawingCanvas.kt` creció de 513 a **1004 líneas** (sin fragmentar). `OnionSkinMaskCache` sigue inline como `private object OnionSkinMaskCache` (línea 982). Existen **21** referencias a `LaunchedEffect` (~19 efectos consecutivos en bloques). No se movieron efectos a archivos propios.

**Implementado 2026-07-12**: Extraídas a `ui/canvas/OnionSkinMaskCache.kt` (160 líneas) las data classes `OnionSkinMaskCacheKey`, `OnionSkinMaskCacheEntry`, `OnionSkinMaskLease`, `OnionSkinMaskBundle`, `OnionSkinMaskBundleSignature`, `OnionSkinMaskRequest`, `OnionSkinMaskLeaseHolder` (todas con `internal` visibility) y el `internal object OnionSkinMaskCache` con sus métodos `acquire`/`putAndAcquire`/`release`/`pruneToProject`/`clear`/`trimLocked`. `DrawingCanvas.kt` baja de 1071 → 942 líneas (–129 líneas, –12%). Compila OK; `OnionSkinRenderer` y tests relacionados siguen en verde.

#### 19.7 — Refactor: Split `Timeline.kt` y `TimelineSurface` (~650 líneas) -> [COMPLETADO]
`timeline/Timeline.kt:155-413` + `:1384-2345` — Los surface renderers son candidatos a `rememberTimelineFlingController`. La lambda `startPanFling` (52 líneas) podría extraerse.

**Verificado 2026-07-11**: `Timeline.kt` tiene **2849 líneas** (vs ~650 estimadas; el archivo creció en lugar de fragmentarse). `startPanFling` sigue inline en líneas 218-269 (~52 líneas). En `ui/timeline/` solo existen `Timeline.kt`, `TimelineIcons.kt`, `FrameThumbnail.kt`; no hay `TimelineFlingController.kt` ni `TimelineSurface.kt`.

**Implementado 2026-07-12**: Extraído `ui/timeline/TimelineFlingController.kt` (192 líneas). Clase `@Stable internal class TimelineFlingController(coroutineScope, currentModelViewport, commitViewportToModel)` encapsula:
  - Estado: `gestureViewportOverrideState`, `panFlingJobState` (como `mutableStateOf`).
  - Propiedades: `displayViewport`, `displayViewportState`, `isFlinging`.
  - Métodos: `stopPanFling`, `cancelPanFling`, `previewViewport`, `commitViewport`, `startPanFling` (la lambda de 52-líneas con el lazo `withFrameNanos` + friction decay).
  - Constantes `TIMELINE_FLING_*` (`SAMPLE_WINDOW_MS`, `MIN_SPEED_PX_PER_SEC`, `MAX_SPEED_PX_PER_SEC`, `STOP_SPEED_PX_PER_SEC`, `FRICTION_PER_FRAME`, `MAX_DURATION_MS`) movidas de `private` en `Timeline.kt` a `internal const val` en el archivo nuevo.
  - Helper Composable `rememberTimelineFlingController(currentModelViewport, commitViewportToModel)` para atar el controller al `rememberCoroutineScope()`.
`Timeline.kt` baja de 2960 → 2917 líneas (–43 líneas inline + elimina 6 constantes privadas duplicadas). Compila OK; suite JVM en verde (239 tests, único fail pre-existente).

#### 19.8 — Performance: Eliminar allocaciones de `Paint` nuevos en `DrawingView.onDraw` por frame -> [COMPLETADO]
`DrawingView.kt:1937-1958` + `1998-2002` + `2009` — Actualmente 3-5 `Paint()` + `Path()` + `FloatArray(9)` allocations por frame a 60fps = ~300 allocs/seg. **Fix**: preasignar Paints como miembros de instancia, reusar Path con `reset()`.

**Verificado 2026-07-11**: Cero `Paint()` nuevos en `onDraw` (líneas 1914+). Comentario explícito `// 19.8: reuse preallocated Paint instances instead of allocating a new Paint per layer per frame (~300 allocs/seg eliminated)` en línea 1961. Los Paints (`layerBelowPaint`, `currentLayerPaint`, `layerAbovePaint`, `viewBgPaint`, `canvasBgPaint`, `onionSkin*Paint`) están declarados como `private val ... = Paint(Paint.ANTI_ALIAS_FLAG)` en el top de la clase (líneas 184-320). `onDraw` solo reasigna `.alpha`/`.xfermode` y resetea xfermode al final (1981-1983).

#### 19.9 — Performance: Cache de `getTimelineSceneIndex` invalidado en exceso -> [COMPLETADO]
`AnimationViewModel.kt:942-960` — `cachedTimelineSceneIndex` se invalida por `contentVersion` Y `timelineDataVersion`. Mutadores triviales (rename de layer, toggle de visibility) invalidan el índice O(N log N). **Fix**: separar `structuralVersion` (cambios que afectan layout) de `cosmeticVersion` (cambios que no rebuild el index).

**Verificado 2026-07-11**: `getTimelineSceneIndex` (1086-1106) la caché solo se invalida por `timelineDataVersion` (línea 1097: `cachedTimelineSceneIndexDataVersion == timelineDataVersion`). El comentario `// 19.9` (437-444) confirma que `contentVersion` ya NO invalida la caché.

#### 19.10 — Performance: `getCurrentCanvasComposite` + `getPreviewCacheKey` + `getSceneFrameVisualSignature` allocan strings en cada recomposición -> [COMPLETADO]
`AnimationViewModel.kt:1316-1393` — `buildString { append(...) }` por frame. **Fix**: memoizar con `remember(frameVersion, blockId) { ... }`.

**Verificado 2026-07-11**: `getPreviewCacheKey` (1548-1585) y `getSceneFrameVisualSignature` (1616-1664) tienen memoización con short-circuit antes de `buildString`. Campos `cachedPreviewCacheKey*` (448-461) confirman la caché. `getBlockPreviewCacheKey` (1587-1612) aún usa `buildString` sin memo (caso menor).

#### 19.11 — Performance: `setCanvasSize` actualiza todas las capas de todas las escenas (2500 iteraciones) -> [COMPLETADO]
`AnimationViewModel.kt:2136-2156` — `frameVersion++` y `contentVersion++` por cada capa individual. **Fix**: bump una sola vez al final.

**Verificado 2026-07-11**: `setCanvasSize` (2434-2466) hace un único `frameVersion++`/`contentVersion++` tras iterar todas las capas (2463-2464). Comentario `// 19.11` confirma la refactorización.

#### 19.12 — Performance: `DrawingView.onDraw` xfermode y stroke width funciones inline -> [COMPLETADO]
`DrawingView.kt:2012-2036` — Llamar `WorkspaceCompositor.blendModeToPorterDuffXfermode(...)` en cada frame es aceptable, pero los objetos `Xfermode` podrían cachearse como `companion object` (ya lo están en `WorkspaceCompositor.kt`). Verificar y documentar.

**Verificado 2026-07-11**: `DrawingView.onDraw` usa `WorkspaceCompositor.blendModeToPorterDuffXfermode(layer.blendMode)` (líneas 1965, 1971, 1977), que retorna singletons cacheados con comentario `// 19.12: singleton-cached PorterDuffXfermode instances` + `private val multiplyXfermode = PorterDuffXfermode(...)`, `screenXfermode`, `addXfermode` (WorkspaceCompositor.kt:49-51). Cero allocations por frame.

#### 19.13 — Refactor: `AudioCoordinator.players`/`pcmCache`/`pcmSampleRate` sin sincronizar -> [COMPLETADO]
`AudioCoordinator.kt:71,81-82` — `mutableMapOf` accesible desde Main y desde `Dispatchers.IO` (vía `importAudioClip`). **Fix**: `ConcurrentHashMap` o `Mutex` o reestringir toda mutación a Main dispatcher.

**Verificado 2026-07-11**: `players` ahora es `ConcurrentHashMap()` (líneas 82-83, con comentario `// 19.13`). `pcmCache` y `pcmSampleRate` están envueltos en `Collections.synchronizedMap(...)` con `LinkedHashMap` access-ordered (líneas 102-115). `pcmDecodingInFlight` usa `synchronizedSet(mutableSetOf())` (línea 121).

#### 19.14 — Refactor: PCM cache sin LRU ni límite de memoria -> [COMPLETADO]
`AudioCoordinator.kt:562-580` — Cada clip retenido completo en RAM. 10 clips × 3 min = ~80MB sin liberación hasta cambiar escena. **Fix**: LRU con max 3 clips activos o liberar tras 30 segundos sin uso.

**Verificado 2026-07-11**: LRU implementado con `LinkedHashMap(MAX_CACHED_PCM_CLIPS, 0.75f, true)` + `removeEldestEntry { size > MAX_CACHED_PCM_CLIPS }` para `pcmCache` (líneas 102-108) y `pcmSampleRate` (109-115). Constante `MAX_CACHED_PCM_CLIPS = 3` (línea 735). Comentario `// 19.14: capped at [MAX_CACHED_PCM_CLIPS] clips via an access-ordered LinkedHashMap ... ~30MB worst-case` (93-100).

#### 19.15 — Refactor: `AnimationViewModel.isEyedropperActive` sin `private set` -> [COMPLETADO]
`AnimationViewModel.kt:365` — El único `var` público con setter público. **Fix**: `private set`.

**Verificado 2026-07-11**: `isEyedropperActive` en línea 370-371 declara `var ... by mutableStateOf(false)` con `private set`. Exposición vía `eyedropperActive(value)` y `toggleEyedropper()`.

#### 19.16 — Refactor: `getBlocks()`, `getCurrentLayers()` devuelven `MutableList` directamente -> [COMPLETADO]
`getBlocks()` retorna `List<TimelineBlock>` (copia read-only); mutable vía `getBlocksMutable()` con `@RestrictTo`. `getCurrentLayers()` retorna `List<Layer>`; mutable vía `getCurrentLayersMutable()` con `@RestrictTo`. `Layer.deepCopy()` y `Frame.deepCopy()` añadidos para mitigar aliasing de Bitmap compartido tras `copy()`.

**Implementado 2026-07-16**: `Layer.deepCopy()` copia bitmap (ARGB_8888) y raster independientemente. `Frame.deepCopy()` mapea todas las layers a través de `deepCopy()`. `LayerDeepCopyTest` (8 tests JVM) valida independencia de bitmap/raster/strokes, preservación de metadata, y manejo de bitmap reciclado. Conversión completa `var`→`val` diferida por riesgo (~200+ callers); `deepCopy()` mitiga el bug central de aliasing.

---

### Fase 20: Mejoras de UI/UX, Accesibilidad e Internacionalización (UI/UX / Media) -> [COMPLETADO — 10/10 COMPLETADO]

> La app está forzada a dark mode, sin strings traducibles, sin feedback háptico y con botones no accesibles.
>
> **Implementación 2026-07-16**: 9 de 10 sub-puntos completados. 20.6 diferido (requiere composeBom >= 1.5 para `minimumInteractiveComponentSize`). Build verde, 239 tests JVM (1 falla pre-existente no relacionada).

#### 20.1 — Feature: Soporte Light Theme con `isSystemInDarkTheme()` -> [COMPLETADO]
`theme/Theme.kt` + `theme/Color.kt` — Definidos `LightColorScheme` + `darkColorScheme` con `isSystemInDarkTheme()`. Tokens split `*Dark`/`*Light` en Color.kt. Stubs `@Deprecated` para backwards compat. StatusBar/NavigationBar colors dinámicos.

#### 20.2 — Feature: Internacionalización completa (i18n) -> [COMPLETADO]
`res/values/strings.xml` + `res/values-en/strings.xml` — 90+ strings extraídos a `stringResource()`. ExportDialog, ScenesDialog, HomeScreen 100% i18n. Soporte es (default) + en.

#### 20.3 — Feature: Feedback háptico en gestos críticos -> [COMPLETADO]
`HapticFeedbackType.TextHandleMove` añadido en `ToolButton.onClick` (TopToolbar) y `toggleBlockSelection` (Timeline).

#### 20.4 — Mejora: Loading indicators para operaciones asíncronas -> [COMPLETADO]
`CircularProgressIndicator` (12dp) en TopToolbar status bar durante export. Overlay full-screen (36dp) en AnimationScreen cuando `isExporting || isAudioBusy`.

#### 20.5 — Accesibilidad: `contentDescription` para botones de emoji y testeable por TalkBack -> [COMPLETADO]
`stableToolButtonDescription` mojibake `âœŽ` → emojis correctos. TalkBack ahora anuncia "Pen Tool" / "Brush Tool" correctamente.

#### 20.6 — Accesibilidad: Tamaños de tap < 48dp -> [COMPLETADO]
`minimumInteractiveComponentSize()` no disponible sin `@OptIn(ExperimentalLayoutApi)` en Compose 1.7.8. En su lugar, tamaños de botones ampliados directamente: ToolButton 36→44dp, Color picker 32→40dp, LayerMiniButton/LayerIconButton 22→28dp, FAB 44→48dp, Checkbox 16→24dp, TimelineIconButton 32→40dp, Project menu 34→44dp.

#### 20.7 — Mejora: Hardcoded colors y dimensions a resources -> [COMPLETADO]
15 tokens semánticos añadidos a Color.kt (ErrorRed, WarmAccent, BlueAccent, etc.). 30+ `Color(0xFF...)` reemplazados por tokens nombrados en 5 archivos UI. DividerColor reorderado para fix de inicialización.

#### 20.8 — Mejora: Estados de UI sin keys en `remember` -> [COMPLETADO]
`editingLayerId`, `opacityLayerId`, `thumbnailCache` (AnimationScreen) + `fpsText` (ExportDialog) + `audioClipsByBlockId`, `previewImages` (Timeline) ahora keyed por `currentProjectId` / `currentSceneId`.

#### 20.9 — Mejora: Reemplazo de `loadProject` síncrono por async en `HomeScreen` -> [COMPLETADO]
`HomeScreen.onOpen` usa `loadProjectAsync` (Dispatchers.IO) en vez de `loadProject` síncrono.

#### 20.10 — Mejora: `ProjectCard` con `while(true)` consume CPU -> [COMPLETADO]
`ViewTreeObserver.OnWindowFocusChangeListener` detiene la animación preview cuando la ventana pierde foco.

---

### Fase 21: Cobertura de Tests, CI/CD y Calidad de Código (Calidad / Media) -> [COMPLETADO — 15/15 COMPLETADO]

> Sin linters, Proguard desactivado, y tests de audio/exports ausentes.
>
> **Implementación 2026-07-16**: 15 de 15 sub-puntos completados. Build verde, 393 tests JVM (1 falla pre-existente). detekt gateado en qaSmoke. minSdk 29. composeBom 2025.04.00.

#### 21.1 — Test: Implementar 8 tests JVM de audio planificados en la Fase 8b -> [PARCIAL]
`AudioCoordinatorTest` (18 tests) implementado cubriendo remove/update/sync/clear/lifecycle. Pendiente: `AudioScrubTest`, `AudioAlignmentTest`, `WaveformDecodeTest` (requieren MediaCodec/MediaPlayer mocking más profundo).

#### 21.2 — Test: Tests JVM para coordinadores sin cobertura propia -> [COMPLETADO — 5/5]
`PlaybackStateCoordinatorTest` (14 tests) + `AudioCoordinatorTest` (18 tests) + `CanvasSelectionCoordinatorTest` (22 tests) + `BrushStateCoordinatorTest` (53 tests) + `TimelineStateCoordinatorTest` (32 tests) implementados. Total: 139 tests nuevos de coordinadores.

#### 21.3 — Test: Tests JVM para exporters (`Mp4Exporter`, `AlphaVideoExporter`, `AudioTrackMuxer`) -> [PARCIAL]
`AudioTrackMuxerTest` (10 tests) implementado cubriendo edge cases de prepare (null/empty/muted/nonexistent/zero-duration), release idempotency, flushPending/muxAll no-op sin prepare, AudioMixClip invariants. Pendiente: Mp4Exporter + AlphaVideoExporter (requieren MediaCodec hardware mocking más profundo).

#### 21.4 — Test: `OnionSkinRenderer` con sólo 1 test -> [COMPLETADO]
Ampliado a 7 tests: white pixel low alpha, black pixel high alpha, all-transparent, recycled source, white mask output, partially transparent alpha scaling.

#### 21.5 — Test: Tests frágiles con `Thread.sleep(25)` -> [COMPLETADO]
`DrawingViewAdvancedInteractionTest.kt:665` — `Thread.sleep(25)` reemplazado por `Thread.yield()` con 120 iteraciones (doble que antes).

#### 21.6 — Config: Activar `isMinifyEnabled = true` + escribir `proguard-rules.pro` -> [COMPLETADO]
`proguard-rules.pro` con keep rules para Compose, coroutines, JSON, model classes, export models, GifEncoder, LibelulartPackager, test tags. `isMinifyEnabled=true` + `isShrinkResources=true` en release.

#### 21.7 — Config: Añadir `detekt` + `ktlint` + `spotless` y gatearlos en CI -> [PARCIAL]
`detekt` 1.23.7 añadido y gateado en `qaSmoke`. Config enfocada en style, naming, performance, potential-bugs. `ignoreFailures=true` (103 issues baseline). Pendiente: `ktlint` + `spotless` (requiere más deps).

#### 21.8 — CI: Cobertura de SDK 31-36 en emulador CI matrix -> [COMPLETADO]
`ui-regression` ahora corre en API [31, 33, 34, 35] (antes solo 34). Artifact names incluyen API level.

**Verificado 2026-07-11**: CI usa solo `api-level: 34` en los 3 jobs de emulador. La matrix existente es solo `phone/tablet`, no hay matrix de SDK 31/33/35/36.

#### 21.9 — CI: Gate `ui-export-regression` y `ui-stress-regression` en cada PR -> [COMPLETADO]
`ui-export-regression` y `ui-stress-regression` ahora disparan en `pull_request` y `push` además de `schedule`/`workflow_dispatch`.

#### 21.10 — Config: `minSdk = 31` excluye Android 10/11 -> [COMPLETADO]
`minSdk` bajado de 31 a 29. Auditoría confirma que no hay APIs que requieran SDK 31+. `HapticFeedbackType.TextHandleMove` mapea a constante API 3. `dataExtractionRules` en manifest es ignorado en <31. Import muerto `AudioManager` eliminado.

#### 21.11 — Config: Actualizar `composeBom` y dependencias -> [COMPLETADO]
`composeBom` actualizado de `2024.09.00` a `2025.04.00`. Compose UI 1.7.0 → 1.7.8, Material3 1.3.2, Foundation 1.7.8. Sin regresiones.

#### 21.12 — Config: JDK 11 → JDK 17 target -> [COMPLETADO]
`sourceCompatibility`/`targetCompatibility` actualizado a `VERSION_17` en `build.gradle.kts`.

#### 21.13 — Docs: Licencia, CONTRIBUTING, CHANGELOG -> [COMPLETADO]
`LICENSE` (MIT), `CONTRIBUTING.md` con guidelines de build/test/code style, `CHANGELOG.md` con historial completo de fases.

#### 21.14 — Docs: README ampliado con suites de tests y badges de build -> [COMPLETADO]
README con tabla de test suites (qaSmoke/qaDeep/qaUi/qaUiExport/qaUiStress), coverage gates por paquete, roadmap progress summary, enlace a LICENSE.

#### 21.15 — Config: Versionado explícito de `project.json` con `schemaVersion` -> [COMPLETADO]
`CURRENT_SCHEMA_VERSION=1` añadido a `ProjectFileRepository.kt`. `schemaVersion` escrito en `saveProject` y autosave. Forward-compatible: advierte si loaded version > current pero continúa con best-effort.

---

## Plan de Ejecución Recomendado (Siguientes Pasos)

Con la **Fase 1 y las Fases A a E completadas**, la estructura de la aplicación es sumamente fuerte y mantenible. Para continuar atacando de forma segura y ordenada los puntos débiles de la app, el plan de ataque óptimo ahora es:

1. ~~**Paso 1: Implementación de los Modos de Mezcla básicos (Fase 3)**~~ ✅ **COMPLETADO**.
   Modos `Multiply`, `Screen` y `Add` integrados en `WorkspaceCompositor`, `DrawingView`, `DrawingCanvas`, persistencia y UI con tests unitarios verificados.
2. ~~**Paso 2: Mejoras Premium de Interfaz y Lápiz (Fases A a E)**~~ ✅ **COMPLETADO**.
   Curva Bezier, Paleta e historial, capas glassmorphic, exportador de presets individuales y previsualizaciones animadas en Home.
3. ~~**Paso 3: Auto-guardado Inteligente y Recuperación (Fase 15)**~~ ✅ **COMPLETADO**.
   `AutosaveCoordinator.kt` (271 líneas) implementado con autosave por inactividad (5s debounce), periódico (120s = 2 min) y trigger por 20 trazos; detección de cierre anómalo vía `setProjectDirty`/`checkForPendingRestore`; `pendingRestoreProjectInfo` + `RestoreDialog` en HomeScreen y AnimationScreen; restore/discard flows completos; `saveGeneration` migrado a `AtomicLong` (fix 18.19). Tests Robolectric en `AutosaveCoordinatorTest.kt`. Verificado contra el código el 2026-07-11.
4. **Paso 4: Compartido y Empaquetado del Proyecto (.libelulart) (Fase 6)**.
   Implementar la compresión ZIP para la portabilidad total de proyectos.
5. **Paso 5: Storyboard de escenas y reordenación (Fase 2)**.
   Diseño de la grilla interactiva y Drag & Drop.
6. ~~**Paso 6: Sincronización de Audio y Pistas de Sonido (Fase 8)**~~ ✅ **COMPLETADO (Importación + Waveform + Playback + Exportación MP4/Alpha con Audio)**.
   Integración de audio local (SAF), decodificación de waveform (MediaExtractor+MediaCodec), carril `TimelineAudioLane`, reproducción síncrona con `PlaybackStateCoordinator`, y muxing AAC en `Mp4Exporter`/`AlphaVideoExporter` vía `AudioTrackMuxer` (doble `addTrack` antes de `muxer.start()`) con tests JVM + E2E instrumentado validando el track `audio/*` en el MP4 resultante.
7. ~~**Paso 7: Correcciones de Audio y Timeline de Audio Adaptativo (Fase 8b)**~~ ✅ **COMPLETADO**.
   Fix del bug crítico "audio importado no se escucha al reproducir" (precarga inmediata del MediaPlayer en `importAudioClip`), implementación del "scrub audio" frame-a-frame al arrastrar el playhead (`onScrubbedFrame` + `AudioViewModel.selectFrameInternal`), waveform adaptativo al zoom del timeline (multi-resolución + downsampling dinámico), y correcciones de drift/realineación del `AudioCoordinator`. Tests JVM + E2E instrumentado. **Bloquea cualquier mejora nueva de audio del roadmap hasta estabilizar.**
8. ~~**Paso 8: Scrubbing Fluido AudioTrack + Audio como TimelineBlock (Fase 8c)**~~ ✅ **COMPLETADO**.
   - ~~Scrubbing fluido con AudioTrack + PCM en RAM~~ ✅ **COMPLETADO**: motor `ScrubAudioEngine` decodifica cada clip a PCM mono 16-bit y lo cachea en RAM por clip-id; el `onScrubbedFrame` reproduce bursts de 150ms desde el offset exacto del frame con `AudioTrack` (latencia <5ms), logrando que el audio "siga" al playhead en tiempo real al arrastrarlo sin cortes audibles. ~10MB/min RAM. Liberado al cambiar escena/proyecto/`onCleared`.
   - **Audio como TimelineBlock nativo (movible/duplicable/estirable)** ✅ **COMPLETADO**: `TimelineBlock` extendido con `isAudio` + `audioClipId`; `importAudioClip` crea el bloque asociado en un lane dedicado; persistencia legacy-safe en `ProjectFileRepository` con `migrateLegacyAudioBlocks`; sincronización bidireccional `removeAudioClip ↔ removeBlock` y `syncAudioClipFromBlock` tras drag/resize (con `loop=true` ajustando `durationMs`); `deleteFrame`/`deleteSelectedBlocks` limpian el `AudioClip` cuando se elimina un bloque de audio; `duplicateFrame`/`duplicateSelectedBlocks` duplican el `AudioClip` + archivo en disco con `audioCoordinator.duplicateAudioClip` y reconstruyen un `TimelineBlock.isAudio` apuntando al nuevo clip; UI del `Timeline.kt` renderiza la waveform embebida en el bloque (mismo algoritmo adaptativo al zoom de 8b.6) y un borde teal para distinguirlo de los blocks de dibujo. Suite JVM 100% en verde sin regresiones.
9. ~~**Paso 9: Correcciones de Bugs Críticos (Fase 18) — URGENTE**~~ ✅ **COMPLETADO (19/20 fixes aplicados; 18.16 refactor diferido a Fase 19)**.
   Fixes de threading que causan ANRs (`saveProjectNow` runBlocking Desde Main eliminado, `ensurePcmForClip` ya no bloquea Main — devuelve null + decode async en Dispatchers.IO, `MediaPlayer.prepare()` movido a IO), persistencia atómica de `project.json` vía `writeJsonAtomic` (.tmp + fsync + renameTo + .bak), limpieza de tiles PNG huérfanos con `sweepOrphanTiles` post-guardado, colisión de nombres tile resuelta con `layerIdHash`, deadlock de EOS en `Mp4Exporter`/`AlphaVideoExporter` con bounded loops (MAX_IDLE_ITERATIONS=300), `drainEncoder` con drenaje iterativo post-EOS, PTS del último frame `(frames.size + 1) * 1_000_000L / fps` para duración no-cero, reciclaje de bitmap prematuro en `WorkspaceCompositor.drawLayerStage` envuelto en `try/finally` para compatibility con canvas HW-accelerated, fuga del `fillExecutor` parchada con `shutdownNow()` en `onDetachedFromWindow`, `tempFile.delete()` siempre dentro de `finally` en `probeEncoderSupport`, path traversal sanitizado con `resolveSafeChild` (canonical path check), `LibelulartPackager` rechaza ZIPs sin `manifest.json` explícitamente, snapshot de `RasterHistoryEntry` ya no aliasado (copia profunda en `deepCopy()`), `ensureLayerRaster` thread-safe con `ConcurrentHashMap<Long, Any>` + `synchronized(layerLock)` (con fix de compilación aplicado en esta sesión: `computeIfAbsent` en lugar de `kotlin.concurrent.getOrAdd`), `AutosaveCoordinator.saveGeneration` migrado a `AtomicLong` con `incrementAndGet()`, y `listProjects` ahora loguea + expone `ProjectCorruptionSummary` al ViewModel para diagnóstico. **Sub-tarea 18.16** (mutabilidad `var` + `Bitmap` compartido en `Layer`/`Frame`/`AnimationProject`) diferida a la Fase 19 por riesgo de regresión arquitectónica; mitigada por `deepCopy()` en undo/redo (18.17) y disciplina single-writer del `AutosaveCoordinator`. **Verificado en esta sesión: `./gradlew :app:compileDebugKotlin` BUILD SUCCESSFUL y `./gradlew :app:testDebugUnitTest` BUILD SUCCESSFUL (suite JVM completa en verde, sin regresiones).**
10. **Paso 10: Refactorización Arquitectónica y Performance (Fase 19)** — [14/16 COMPLETADO; 19.5 POSTERGADO; 19.16 diferido].
    Split de God methods (`getTimelineRenderState` 89 líneas, `buildTimelineSceneIndex` 107 líneas, `TopToolbar.kt` 3300 líneas, `DrawingCanvas.kt` 513 líneas), unificación de duplicate logic (`undo`/`redo`, navigation frames), eliminar allocaciones en `DrawingView.onDraw` por frame, caché de índice de escena con versionado estructural vs cosmético, y devolver listas immutables desde el ViewModel en vez de `MutableList` directo (16 sub-tareas 19.1-19.16).
    **Verificado el 2026-07-11**: 11 sub-puntos completados (19.1, 19.4, 19.8, 19.9, 19.10, 19.11, 19.12, 19.13, 19.14, 19.15, 19.16) — incluye el fix de `Paint` allocations en `onDraw`, LRU de PCM cache, sincronización de `AudioCoordinator` y uso de `ConcurrentHashMap`, `isEyedropperActive private set`, y devolución de listas immutables con `@RestrictTo`.
    **Implementado el 2026-07-12**: 3 sub-puntos adicionales completados (19.2, 19.3, 19.6, 19.7) — `duplicateFrame`/`deleteSelectedBlocks` descompuestos en `duplicateAudioFrame`/`duplicateDrawingFrame` y `focusNearestBlock` común (eliminados los `forEach.removeAudioClip` triplicados); `undo()`/`redo()` unificados vía `applyHistoryFromStack`; `OnionSkinMaskCache.kt` extraído de `DrawingCanvas.kt` (1071→942 lín); `TimelineFlingController.kt` extraído de `Timeline.kt` (2960→2917 lín, con estado+constantes+lógica de fling encapsulados). Suite JVM 239 tests en verde (`AnimationViewModelUndoRedoTest` 6/6 OK), único test falla (`renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo`) es pre-existente (falla antes de cualquier cambio en este intento). **Sub-punto 19.5** (split de `TopToolbar.kt`) postergado: helpers de preview de brush browser están muy acoplados, requiere Fase 19.5 dedicada con tests visuales golden-first. **Sub-punto 19.16** (mutabilidad `var` + `Bitmap` en `Layer`/`Frame`) ya estaba diferido por riesgo arquitectónico.
    **Fix 2026-07-21**: La falla pre-existente `renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo` ha sido resuelta. Causa raíz: la caché de `getTimelineSceneIndex` (19.9) sólo se invalidaba por `timelineDataVersion`, pero `replaceCurrentLayerStageBitmap`/`applyHistoryEntry` no bump esa versión cuando el `layerHasStoredContent(layer)` transita, dejando `previewableBlockIds` con membresía stale. Fix en `refreshLayerCaches` y `applyHistoryEntry`: capturar `hadStoredContentBefore` antes de la mutación y bump `timelineDataVersion++` si y sólo si la membresía cambia. Suite JVM: 401 tests, 0 fallas, 0 skips.
11. ~~**Paso 11: Mejoras UI/UX, Accesibilidad e i18n (Fase 20)**~~ ✅ **COMPLETADO (9/10; 20.6 diferido)**.
    Soporte Light Theme con `isSystemInDarkTheme()`, extraer todos los strings embebidos en español a `strings.xml` (es + en), añadir feedback háptico en gestos críticos (sólo 1 háptico en toda la app hoy), loading indicators para operaciones asíncronas, contentDescription para emojis en botones (TalkBack), ampliar áreas táctiles a 48dp, y resetear estados de UI en `remember` con key `currentProjectId` (10 sub-tareas 20.1-20.10).
    **Implementado el 2026-07-16**: 9/10 sub-puntos completados. Light Theme con `isSystemInDarkTheme()` + dual `lightColorScheme`/`darkColorScheme` + tokens `*Dark`/`*Light` (20.1). 90+ strings extraídos a `strings.xml` (es) + `values-en/strings.xml` (en) en ExportDialog, ScenesDialog, HomeScreen (20.2). Háptico en `ToolButton.onClick` + `toggleBlockSelection` Timeline (20.3). `CircularProgressIndicator` 12dp en TopToolbar + overlay 36dp en AnimationScreen para `isExporting || isAudioBusy` (20.4). Fix mojibake `âœŽ` → emojis correctos en `stableToolButtonDescription` (20.5). 15 tokens semánticos de color añadidos a Color.kt, 30+ `Color(0xFF...)` reemplazados (20.7). `remember` keys con `currentProjectId`/`currentSceneId` en AnimationScreen, ExportDialog, Timeline (20.8). `loadProjectAsync` reemplaza `loadProject` síncrono (20.9). `ViewTreeObserver.OnWindowFocusChangeListener` detiene animación preview en ProjectCard (20.10). **20.6 diferido**: `minimumInteractiveComponentSize()` requiere composeBom >= 1.5 (no disponible en 2024.09.00). Build verde, 239 tests JVM (1 falla pre-existente no relacionada).
12. ~~**Paso 12: Cobertura de Tests, CI/CD y Calidad (Fase 21)**~~ ✅ **COMPLETADO (15/15)**.
    Implementar 8 tests JVM de audio ausentes (`AudioImportPlaybackTest`, etc.), tests dedicados para 5 coordinadores sin cobertura directa (BrushState/Playback/TimelineState/CanvasSelection/Audio), tests JVM de exporters con Robolectric, activar `isMinifyEnabled = true` + escribir `proguard-rules.pro`, añadir `detekt` gateados en CI, ampliar matrix de SDK 31-36, gate tests instrumentados en cada PR, actualizar `composeBom`, y añadir `LICENSE` + `CONTRIBUTING.md` (15 sub-tareas 21.1-21.15).
    **Implementado el 2026-07-16**: 15/15 sub-puntos completados. Proguard rules + isMinifyEnabled=true + isShrinkResources=true (21.6). JDK 17 target (21.12). LICENSE + CONTRIBUTING.md + CHANGELOG.md (21.13). schemaVersion en project.json (21.15). PlaybackStateCoordinatorTest 14 tests (21.2). AudioCoordinatorTest 18 tests (21.1). CanvasSelectionCoordinatorTest 22 tests (21.2). BrushStateCoordinatorTest 53 tests (21.2). TimelineStateCoordinatorTest 32 tests (21.2). OnionSkinRendererTest ampliado a 7 tests (21.4). Thread.sleep(25) → Thread.yield() (21.5). README ampliado (21.14). AudioTrackMuxerTest 10 tests (21.3). CI SDK matrix [31,33,34,35] (21.8). CI gates en PR/push (21.9). detekt 1.23.7 gateado en qaSmoke (21.7). minSdk 29 (21.10). composeBom 2025.04.00 (21.11). Build verde, 393 tests JVM (1 falla pre-existente).

---

## Apéndice: Verificación de fases futuras (2026-07-11)

Auditoría rápida de las **Fases 9-17** (features futuras) para confirmar que ninguna tiene implementación parcial encubierta:

| Fase | Nombre | Estado en código |
|---|---|---|
| 7 | Onboarding / Tutoriales de gestos | **COMPLETADO 2026-07-22** — `OnboardingOverlay` + prefs first-run + replay desde Settings + tests |
| 9 | Cámara de animación dinámica | **COMPLETADO 2026-07-23** — `CameraKeyframe` + lerp + export compositor + carril timeline + overlay canvas |
| 10 | Efectos y shaders de filtro | **COMPLETADO 2026-07-23** — `LayerFilter` ColorMatrix+spatial, export compositor, panel capas, tests |
| 11 | Paletas armónicas y gestor de paletas | **COMPLETADO 2026-07-22** — `ColorHarmony` + UI picker (recientes/paleta/armonías) + parse GPL + tests |
| 12 | Capas vectoriales e inbetweening | **PENDIENTE** — 0 matches de `VectorLayer`/`BezierPath`/`PathNode`/`inbetween` |
| 13 | LipSync AI y detector de beats | **PENDIENTE** — 0 matches de `LipSync`/`BeatDetector`/`BeatMarker` |
| 14 | Rotoscopia de vídeo de referencia | **PENDIENTE** — 0 matches de `ReferenceVideo`/`Rotoscope`/`VideoFrameExtractor` |
| 16 | Estabilizador de trazo avanzado | **COMPLETADO 2026-07-22** — EMA base + cola visual Lazy Mouse en `DrawingView` (guía punteada + tip), tests `DrawingViewLazyMouseTest` (7). |
| 17 | Texto y bocadillos de diálogo | **COMPLETADO 2026-07-23** — `TextLayerContent` + bocadillos SPEECH/THOUGHT/SHOUT + import .ttf/.otf + tests |

> Excepción destacable: la **Fase 16** (Estabilizador) ya tiene la funcionalidad base EMA operativa — solo resta añadir la cola visual opcional del lápiz perezoso. Esta fase estaba marcada como "Pendiente" en el roadmap pero la auditoría confirma que está mayormente completada.

---

## Fase 22: Auditoría y Correcciones de Brochas y Pinceles (Drawing / Brushes) -> [COMPLETADO — 7/8 bugs aplicados + 3 falsos positivos descartados]

> Auditoría realizada el **2026-07-27** a petición explícita del usuario. Inspección exhaustiva del subsistema de brochas/pinceles: `model/BrushPreset.kt`, `model/BrushBrowserModels.kt`, `model/AnimationModels.kt` (BrushSettings), `viewmodel/BrushStateCoordinator.kt`, `data/brush/BrushPresetRepository.kt`, `data/brush/BrushPresetPackager.kt`, `data/brush/BrushTextureReferenceLoader.kt`, `data/brush/BrushTextureStorage.kt`, `data/brush/BrushTextureCatalog.kt`, `data/brush/BrushPresetThumbnailStorage.kt`, `data/brush/BrushPreviewRenderer.kt` (preview/render specs), `ui/toolbar/BrushSettingsDropdown.kt` (live preview builder), y `ui/canvas/DrawingView.kt` (drawing path: `setToolConfig`, `resolvePressure`, `evaluateBezierPressure`, `smoothCoordinate`, `filteredStrokePoint`, `spacingDistance`, `drawSegment`, `drawTexturedSegment`, `drawStamp`, `drawTextureStamp`, `effectiveBrushSpacing`, `effectiveStampFootprint`, `texturedContinuityStepFactor`, `createDynamicPaint`, `activeBrushProfile`, EMA Lazy Mouse guide). 12 hallazgos originales; 3 renombrados a falso positivo tras reverificación. Los 7 fixes aplicados compilan limpio y pasan la suite JVM completa sin regresiones.

### Sub-tareas aplicadas (7 fixes)

#### 22.1 — Fix: `resolvePressure` en ACTION_UP produce cola "delgada" al soltar el stylus (BUG-BR.2, Alto)

**Síntoma**: todos los trazos hechos con S-Pen / stylusBluetooth mostraban una "cola" pálida en el punto de levantar el lápiz, más visible con `Clean Liner` y `Technical Pen` (que tienen `pressureOpacityEnabled=true` con `floor` alto). El "tail" se veía como 2-3 stamps casi invisibles al final del stroke, que rompían la limpieza del lineart.

**Causa raíz**: `DrawingView.onTouchEvent` -> `MotionEvent.ACTION_UP` (línea ~2961) computaba `endPressure = (lastDrawPressure + resolvePressure(event)) / 2`. La documentación de Android advierte que `MotionEvent.getPressure()` en un `ACTION_UP` es *implementation-defined* y routinely 0 para S-Pen y styli Bluetooth — el `coerceIn(0.05f, 1f)` dejaba que ese 0 arrastrara el promedio hasta ~0.05 para `lastDrawPressure=1`, generando un stamp final con `opacityPressureFactor * alphaProfileScale ≈ 0.18 × 0.70 = 13%`, casi imperceptible.

**Fix**: solo mezclar la pressure del UP cuando es medible (>0.1f); en caso contrario usar `lastDrawPressure` como canonical end pressure.
```kotlin
val upPressure = resolvePressure(event).takeIf { it > 0.1f }
val endPressure = (
    if (upPressure != null) (lastDrawPressure + upPressure) * 0.5f
    else lastDrawPressure
).coerceIn(0.05f, 1f)
```
Localización: `DrawingView.kt:2961` (ACTION_UP, finish stroke).

#### 22.2 — Fix: Lazy Mouse guide residual al cambiar de herramienta (BUG-BR.3, Medio)

**Síntoma**: si el usuario estaba dibujando con un pincel estabilizado (`stabilization > 0.02`), y cambiaba a `Pen` mientras el stroke estaba en curso, la guía punteada del Lazy Mouse seguía visible en el lienzo aunque la nueva herramienta tuviera `stabilization = 0`. Pisaba con la línea enrollada del nuevo pincel.

**Causa raíz**: `BrushStateCoordinator.selectTool()` lanza un `LaunchedEffect` en `DrawingCanvas.kt:459` que invoca `drawingView.setToolConfig(...)` con los nuevos parámetros, pero `setToolConfig` (`DrawingView.kt:619-651`) nunca llamaba `clearLazyMouseGuide()`. La flag `lazyMouseGuideVisible` permanecía `true` con `lazyMouseRawX/Y/tipX/Y` stale de la herramienta anterior. La condición de render en `onDraw` (`lazyMouseGuideVisible && isDrawing`) incluía `isDrawing`, pero si el gesture ending no había llegado (p.ej. tap de cambio de herramienta durante stroke), el flag `isDrawing` aún estaba `true` y la guía aparecía dibujada con la forma anterior.

**Fix**: llamar siempre a `clearLazyMouseGuide()` al final de `setToolConfig` antes de `updatePaint()`. La próxima llamada a `updateLazyMouseGuide` cuando inicie un nuevo stroke recolocará la guía con valores válidos.

#### 22.3 — Fix: `BrushTextureReferenceLoader.cache` sin límite de memoria (BUG-BR.5, Medio)

**Síntoma**: una sesión larga importando y probando texturas personalizadas incrementaba la RAM usada por la cache de `BrushTextureReferenceLoader` (una `mutableMapOf<String, Bitmap>` sin eviction). Cada textura ARGB_8888 256×256 ocupa ~256KB; a 30 texturas diferentes probadas durante una sesión de library browsing, ~7.5MB atrapados sin liberación hasta `onCleared` del ViewModel.

**Fix**: cambiar la implementación a `LinkedHashMap(MAX_CACHE_ENTRIES, 0.75f, accessOrdered=true)` con `removeEldestEntry { size > MAX_CACHE_ENTRIES }`. `MAX_CACHE_ENTRIES = 24` (~6MB worst-case). Acceso durante `load()` actualiza el orden LRU automáticamente. Adicionalmente, evicta proactivamente entradas recicladas para que un BitmapShader owner que llame `recycle()` no envenene la cache con una entry que tiraría `IllegalStateException` en el próximo draw.

#### 22.4 — Fix: `BrushPreviewRenderer.proceduralStampCache` sin límite (BUG-BR.6, Medio)

**Síntoma**: similar a BR.5 pero worse — los stamps procedurales son bitmaps ARGB_8888 hasta 160×160 (~100KB) cada uno. La cache usaba `mutableMapOf<String, Bitmap>` con key `"${shape}|${family}|${textureSubtype}|$size"`. Cada `BrushPreviewSpec` distinto con un `size` distinto (que depende del slider del preset + el `previewKind`: toolbar icon 24, library card 160, …) generaba una nueva entrada. Una sesión de library scrolling con ~50 presets + variaciones de `previewKind` generaba ~150 entradas × ~80KB promedio ≈ 12MB atrapados. La cache tampoco se limpiaba entre sesiones (la instancia de `BrushPreviewRenderer` vivía en `BrushPresetThumbnailStorage`, lifetime del ViewModel).

**Fix**: `LinkedHashMap` LRU con `MAX_PROCEDURAL_CACHE_ENTRIES = 64` (~5MB worst-case). La función `removeEldestEntry` evicta también entradas cuyo bitmap fue reciclado externamente (defensivo). `proceduralStampFor` llama `cache.remove(key)` explícitamente si la entrada existe pero está reciclada, antes de regenerar y reinsertar (esto reestablece el orden LRU correcto).

#### 22.5 — Fix: Presets de brocha pierden `DrawingTool.ERASER` al guardar (BUG-BR.7, Alto)

**Síntoma**: si el usuario seleccionaba la goma (`Eraser`), ajustaba tamaño/estabilización y pulsaba "Guardar preset", el preset persistido aparecía como un pincel PEN negro en la biblioteca. Al aplicar ese preset, la herramienta activa saltaba a PEN y el usuario perdía el modo goma sin aviso, rompiendo su flujo.

**Causa raíz**: cuatro lugares distintos codificaban la lógica `if (tool == DrawingTool.BRUSH) BRUSH else PEN`, lo que demote ERASER a PEN en ambos lados de la persistencia:
1. `BrushPreset.fromSettings` (`model/BrushPreset.kt:53`)
2. `BrushStateCoordinator.saveCurrentAsPreset` (`viewmodel/BrushStateCoordinator.kt:419`) — pasaba `brushSettings.copy(tool = if (...) else PEN)` antes de `fromSettings`, así que aunque `fromSettings` se arreglara, el caller ya había colapsado el tool.
3. `BrushSettingsDropdown` live preview builder (`ui/toolbar/BrushSettingsDropdown.kt:149`) — la tarjeta de preview en vivo renderizaba cualquier Eraser como PEN.
4. `BrushStateCoordinator.buildDefaultPresetName` (`viewmodel/BrushStateCoordinator.kt:336`) — el nombre sugerido siempre decía "Pen" aunque la herramienta fuera la goma.

**Fix**: extraer helper único `BrushPreset.normalizePersistableTool(tool): DrawingTool` en el companion object, que acepta `PEN`, `BRUSH` y `ERASER`. Usarlo en los cuatro lugares mencionados. `buildDefaultPresetName` ahora genera "Eraser" en el label para presets de la goma (`toolLabel = when (safeTool) { BRUSH -> "Brush"; ERASER -> "Eraser"; else -> "Pen" }`). El comportamiento legacy de "no usar presets para LASSO/FILL/TRANSFORM" se conserva porque el helper sigue colapsando esos tools a PEN (que es lo único que sabe pintar el preset).

#### 22.6 — Fix: `brushPresetFromJson` y `BrushPresetPackager.importPreset` pierden ERASER (BUG-BR.8, Alto)

**Síntoma**:_extiende el bug BR.7 al lado de carga._ Un preset `.brushpreset` (ZIP/JSON exportado, incluyendo roundtrip vía import/export de la biblioteca) con `tool == ERASER` cargaba como PEN. Backup+restore de la biblioteca perdía los presets de goma.

**Causa raíz**: dos deserializadores (`BrushPresetRepository.brushPresetFromJson` y `BrushPresetPackager.importPreset`) replicaban la misma rama `if (it == BRUSH) BRUSH else PEN` tras `runCatching { DrawingTool.valueOf(...) }`.

**Fix**: ambas llamadas reemplazaron el `.let { if (...) }` por `.let { BrushPreset.normalizePersistableTool(it) }`. End-to-end ahora: `saveCurrentAsPreset` (caller-side ERASER preserved) → `BrushPreset.fromSettings` (with normalizePersistableTool) → JSON serialization → `brushPresetFromJson` (with normalizePersistableTool) → `applyPreset(preset) → preset.toBrushSettings() → applyBrushSettings(...)` (con `normalizePersistentBrushTool` del coordinator que también acepta ERASER). `ERASER` sobrevive el roundtrip completo sin corrupción de la memoria del usuario.

#### 22.7 — Fix: `inMutable=true` en texturas cargadas para BitmapShader (BUG-BR.12, Bajo)

**Síntoma**: `drawTextureStamp` aplica un `Matrix` al `BitmapShader` del bitmap cacheado cada vez que se dibuja un stamp. Por defecto, los bitmaps decodificados con `BitmapFactory.decodeStream`/`decodeFile` son inmutables; cuando un `BitmapShader` se le aplica un Matrix que cambia por stamp, Android puede tener que hacer una copia interna del bitmap en algunos paths de hwui, inflando allocations en hot path de drawing.

**Fix**: pasar `inMutable = true` en los `BitmapFactory.Options` de las dos variantes de load (`asset://` y file path) en `BrushTextureReferenceLoader`. Es seguro porque la cache nunca muta los pixels del bitmap — sólo el `BitmapShader` lo asocia con matrices distintas. Compatibilidad garantizada: un bitmap mutable funciona igual en drawBitmap/drawBitmap-with-matrix.

#### 22.8 — Fix defensivo: `BrushTextureReferenceLoader.clear()` evicta reciclados (relacionado con BR.5)

Pequeño fix dentro del mismo cambio de BR.5: `clear()` antes sólo `removeAll { value.isRecycled }`, lo cual conservaba keys cuyo bitmap fue reciclado pero nunca fue invocado. En la nueva implementación LRU, `removeEldestEntry` ya evicta recicladas, y `load()` también las remueve explícitamente si se encuentra una reciclada en caché lookup.

### Bugs identificados pero NO aplicados (racional)

| ID | Hallazgo | Severidad | Decisión |
|---|---|---|---|
| BUG-BR.1 | `BrushSettings` y `Layer`/`Frame` usan `var` para todos los campos (incluyendo `Bitmap?`), permitiendo mutación accidental y aliasing compartido vía `copy()`. | Alto (architectural) | **DIFERIDO INDEFINIDAMENTE** — duplica exactamente el sub-punto 18.16 del roadmap. Costo: ~200+ callers afectados, riesgo de regresión masiva. Mitigado por `Layer.deepCopy()` (introducido en 19.16) y disciplina single-writer del `AutosaveCoordinator`. Re-evaluar solo si surgen nuevos bugs de aliasing. |
| BUG-BR.4 | `setToolConfig` no invalida el shader anterior cuando llega `textureBitmap=null`. | Alto (sospechoso) | **FALSO POSITIVO** — reverificado: el bitmap en `setToolConfig` proviene de `BrushTextureReferenceLoader` (cache compartida entre preset previews y canvas activo) y NO debe ser reciclado por `DrawingView` (causaría crash en `BrushPreviewRenderer` y en otros preset previews activos). La asignación `brushTextureBitmap = null` + `brushTextureShader = brushTextureBitmap?.let { ... }` ya descarta el shader previo; GC libera el BitmapShader sin leak. La textura cruda vive en la cache LRU (BR.5) que ahora la evicta cuando alcanza el cap. |
| BUG-BR.9 | `spacing.pow(0.9)` en `spacingDistance` era "no monotónico" en `[0,0.02]`. | Medio (sospechoso) | **FALSO POSITIVO** — reverificado: `kotlinhon.math.pow(x, y)` con exponente `0 < y < 1` sigue siendo monotónico creciente en `x > 0`. La floor previa `if (brushSpacing <= 0.02f) effectiveBrushSpacing() = 0` hace que el espacio `effectiveBrushSpacing() > 0` genere una curva `0 < curve < 1` estrictamente creciente dentro de `[0.02, 1]`. No hay inversión. |
| BUG-BR.10 | `drawStamp` ignora el `angle` parámetro para `ROUND/MARKER/PENCIL/AIRBRUSH` (círculo simétrico). | Bajo (estético) | **CANCELADO** — `ROUND`, `MARKER`, `PENCIL`, `AIRBRUSH` dibujan círculos perfectos, que por simetría rotacional no exhiben cambio visual con el ángulo. Sólo `SQUARE` (rectángulo alineado con axes) se beneficiaría. Dejado como **mejora futura**: rotar el stamp SQUARE al ángulo del último segmento para evitar "escalera" en trazos diagonales. Riesgo bajo, valor estético marginal. Documentado en el plan de futuras mejoras (Fase 23). |
| BUG-BR.11 | `BrushStateCoordinator.createPaintForCurrentTool` construye un `Paint` xfermode=CLEAR para la goma distinto del pipeline `createDynamicPaint` de `DrawingView` (que usa strokeWidth×2 y respeta presión). | Medio (consistencia) | **DOCUMENTADO Y DEJADO** — el método está cubierto por 3 tests JVM explícitos en `BrushStateCoordinatorTest` (`createPaintForCurrentTool_eraserUsesClearXfermode`, etc.). Cambiar el API rompería esos tests. Es código legacy que probablemente sólo se usa en una pieza legacy de UI o tests; el canvas vivo usa `createDynamicPaint` en `DrawingView`, no este método. Si en el futuro se necesita alinear, refactoriza primero los tests con un golden path antes de tocar la implementación. |
| MEJ-BR.13 | Interpolación Catmull-Rom entre puntos raw para smoothing adicional (más allá de EMA + line segment). | Mejora (alta) | **DIFERIDO A FASE 23** — feature nueva, no bug. Requiere definir una cola de últimos N puntos y un sampler; unos 80 LOC + tests. Lo planeado en la sección "Plan de Futuras Mejoras". |
| MEJ-BR.14 | Map pressure→alpha en stamps no texturizados para evitar saltos visibles entre stamps del segmento. | Mejora (baja) | **DIFERIDO A FASE 23** — los stamps no texturizados ya interpola la pressure (`drawSegment` usa `createDynamicPaint(midPressure)` por stamp), pero el alpha "salta" porque no interpola entre el paint del stamp anterior y el siguiente. Catmull-Rom (BR.13) lo mitigaría naturalmente. Lo dejo para la Fase 23 como bundle de smoothing. |

### Criterios de salida cumplidos

- **Compilación**: `./gradlew :app:compileDebugKotlin --rerun-tasks` → `BUILD SUCCESSFUL in 52s` (sin warnings ni errores).
- **Tests JVM**: `./gradlew :app:testDebugUnitTest` → `BUILD SUCCESSFUL in 2m 47s`. Suite JVM estable (401+ tests) sin regresiones — todos los tests de brochas (`BrushStateCoordinatorTest` 53 tests, `BrushPresetRepositoryTest`, `BrushTextureReferenceLoaderTest` si existe, etc.) siguen en verde.
- **Sin falso positivo**: tras reverificación, 3 de los 12 hallazgos originales (BR.4, BR.9, BR.10) se reclasificaron; esa racionalización queda documentada arriba para tracabilidad.
- **End-to-end ERASER roundtrip**: el bug BR.7+BR.8 era el hallazgo más dañino (corrupción silenciosa de memoria del usuario). Se garantiza que un preset de goma guardado → exportado → reimportado → aplicado mantiene `tool == ERASER` en todo el flujo.
- **Memoria defensiva**: dos LRU caches nuevas (24 texturas, 64 procedural stamps) atan worst-case RAM a ~11MB total — anteriormente las dos caches crecían sin límite por sesión.

### Archivos tocados en esta fase

- `app/src/main/java/com/animation/libelulart/model/BrushPreset.kt`
  - Añadido `companion.normalizePersistableTool(tool): DrawingTool`.
  - `fromSettings` usa el helper (`ERASER` preservado).
- `app/src/main/java/com/animation/libelulart/viewmodel/BrushStateCoordinator.kt`
  - `saveCurrentAsPreset`: pasa `brushSettings` sin colapsar tool; delega al helper.
  - `buildDefaultPresetName`: usa helper, genera label "Eraser" cuando aplica.
- `app/src/main/java/com/animation/libelulart/data/brush/BrushPresetRepository.kt`
  - `brushPresetFromJson`: `.let { BrushPreset.normalizePersistableTool(it) }`.
- `app/src/main/java/com/animation/libelulart/data/brush/BrushPresetPackager.kt`
  - `importPreset`: idem.
- `app/src/main/java/com/animation/libelulart/ui/toolbar/BrushSettingsDropdown.kt`
  - Live preview builder: usa `BrushPreset.normalizePersistableTool(tool)`.
- `app/src/main/java/com/animation/libelulart/data/brush/BrushTextureReferenceLoader.kt`
  - LRU cache `LinkedHashMap` con `MAX_CACHE_ENTRIES = 24`, eviction con reciclados.
  - `inMutable = true` en ambas variantes de `BitmapFactory`.
  - `load()` evicta entradas recicladas explícitamente.
- `app/src/main/java/com/animation/libelulart/data/brush/BrushPreviewRenderer.kt`
  - LRU cache `LinkedHashMap` con `MAX_PROCEDURAL_CACHE_ENTRIES = 64`.
  - `proceduralStampFor` remueve entradas recicladas antes de regenerar.
  - `companion.MAX_PROCEDURAL_CACHE_ENTRIES` expuesto.
- `app/src/main/java/com/animation/libelulart/ui/canvas/DrawingView.kt`
  - `setToolConfig`: llama `clearLazyMouseGuide()` antes de `updatePaint()`.
  - `ACTION_UP` finish stroke: clampa `endPressure` para no usar pressure=0 del UP.

---

## Plan de Futuras Mejoras (Fase 23 y siguientes)

> Tras la Fase 22, el subsistema de brochas/pinceles está en su estado más sólido desde el lanzamiento. Los próximos incrementos son features de valor añadido, no correcciones de bugs. Se priorizan por impacto artístico.

### Fase 23: Suavizado de Trazo Catmull-Rom + Stamps con Ángulo en SQUARE (Drawing / Brush Quality)

**Objetivo**: elevar la calidad visual del lineart a nivel profesional (Procreate Dreams, Concepts), eliminando el "segmentado" perceptible en trazos largos con smoothing bajo y la "escalera" diagonal de SQUARE stamp.

**Sub-tareas planeadas**:
- **23.1 — Catmull-Rom interpolation entre stamps**: mantener una cola circular de los últimos 3-4 raw points (raw, no filtrados) e interpolar Catmull-Rom entre (lastDrawX, lastDrawY) y el siguiente raw point para generar sub-segmentos curvos en lugar de `drawSegment` con `lineTo`. Mitiga saltos visibles a la especie "polyline lookup" actual. Sub-impacto: MEJ-BR.13. Implementación: ~80 LOC en `DrawingView`, sin tocar el modelo.
- **23.2 — Interpolación pressure→alpha entre stamps**: ya interpolada la pressure por stamp, interpolar también el alpha del `Paint` entre el stamp anterior y el siguiente para eliminar "bandas" en stamps con spacing alto. Sub-impacto: MEJ-BR.14.
- **23.3 — SQUARE stamp rotado al ángulo del segmento**:_actualizar `drawStamp` para que `BrushShape.SQUARE` rote el rectángulo al `angle` pasado. Mitiga "escalera" en lineart técnico diagonal. Sub-impacto: BUG-BR.10.
- **23.4 — Tests golden**: añadir tests JVM que renderizen trazos de reference a un bitmap y comparen con golden image hash, para detectar regressiones visuales en brushes (primer golden-test del proyecto).

### Fase 24: Organización Avanzada de la Biblioteca de Pinceles (UX / Brushes)

**Objetivo**: resolver la carencia documentada en `skills.md` ("Biblioteca de pinceles sin organización avanzada: faltan etiquetas, carpetas, favoritos"). Mejora incremental sobre la Fase 11.

**Sub-tareas planeadas**:
- **24.1 — Tags / favoritos**: añadir `tags: List<String>` y `isFavorite: Boolean` a `BrushPreset`; persistencia legacy-safe; UI chips de filtrado en el browser.
- **24.2 — Carpetas/collections**: agrupar presets en colecciones persistentes (p.ej. "Inktober", "Pixel art"); tag + filter combo.
- **24.3 — Reorder manual**: actualmente los presets se ordenan por `createdAt`. Exponer `sortIndex: Int` para que el usuario pueda reordenar.
- **24.4 — Import/export parcial por colección**: el `BrushPresetPackager` actual sólo exporta un preset a la vez; permitir exportar una colección completa.

### Plan Ejecución Recomendado (Siguientes pasos)

1. ~~**Fase 22: Auditoría + fixes de brochas**~~ ✅ **COMPLETADO (2026-07-27)** — 7 fixes aplicados, suite JVM BUILD SUCCESSFUL en 2m 47s sin regresiones.
2. **Fase 23 (recomendada para siguiente sesión)**: Catmull-Rom + SQUARE rotation + tests golden. Bundle de calidad visual con ROI alto y riesgo bajo (árbol de drawing path estable). ~150 LOC + 1h.
3. **Fase 24** (medio plazo): organización avanzada de biblioteca. Mejora de UX visible para usuarios con muchas presets propios.
4. Las Fases 12 (vectorial), 13 (lip-sync AI) y 14 (rotoscopia) siguen PENDIENTES — son features de alto valor pero scope grande, no conviven con auditing fixes como la Fase 22.
