# Changelog

All notable changes to LibelulArt are documented here.
Dates are in ISO 8601 (YYYY-MM-DD).

## [Unreleased]

### Fase 21 — Tests, CI/CD & Quality (in progress)
- **21.6**: ProGuard rules written + `isMinifyEnabled = true` + `isShrinkResources = true` for release builds.
- **21.12**: JDK target upgraded from 11 to 17.
- **21.13**: Added `LICENSE` (MIT), `CONTRIBUTING.md`, `CHANGELOG.md`.
- **21.15**: `schemaVersion` field added to `project.json` for future migration safety.

## [1.0] — 2026-07-16

### Fase 20 — UI/UX, Accessibility & i18n (9/10 completed)
- **20.1**: Light Theme support with `isSystemInDarkTheme()` + dual `lightColorScheme`/`darkColorScheme`.
- **20.2**: 90+ strings extracted to `strings.xml` (es) + `values-en/strings.xml` (en). ExportDialog, ScenesDialog, HomeScreen fully internationalized.
- **20.3**: Haptic feedback (`TextHandleMove`) on ToolButton clicks and Timeline block selection.
- **20.4**: `CircularProgressIndicator` loading indicators for export (12dp toolbar) and audio import (36dp overlay).
- **20.5**: Fixed mojibake in `stableToolButtonDescription` — TalkBack now reads correct tool names.
- **20.6**: Deferred — `minimumInteractiveComponentSize` requires composeBom >= 1.5.
- **20.7**: 15 semantic color tokens added to `Color.kt`; 30+ hardcoded `Color(0xFF...)` replaced.
- **20.8**: `remember` blocks now keyed by `currentProjectId`/`currentSceneId` (6 locations).
- **20.9**: `loadProjectAsync` replaces synchronous `loadProject` in HomeScreen.
- **20.10**: `ViewTreeObserver.OnWindowFocusChangeListener` pauses ProjectCard preview when window loses focus.

### Fase 19 — Architectural Refactoring & Performance (14/16 completed)
- **19.1**: Split `getTimelineRenderState` and `buildTimelineSceneIndex` into named helpers.
- **19.2**: `duplicateFrame` split into `duplicateAudioFrame`/`duplicateDrawingFrame`; deduplicated `removeAudioClip` calls.
- **19.3**: `undo()`/`redo()` unified via `applyHistoryFromStack`.
- **19.4**: Frame navigation delegates to `PlaybackStateCoordinator`.
- **19.5**: Postponed — TopToolbar.kt split requires golden-first visual tests.
- **19.6**: `OnionSkinMaskCache.kt` extracted from `DrawingCanvas.kt` (1071→942 lines).
- **19.7**: `TimelineFlingController.kt` extracted from `Timeline.kt` (2960→2917 lines).
- **19.8**: Paint instances preallocated in `DrawingView` (~300 allocs/sec eliminated).
- **19.9**: Scene index cache invalidation optimized (structural vs cosmetic versioning).
- **19.10**: Preview cache key memoization.
- **19.11**: `setCanvasSize` bumps versions once after all layers.
- **19.12**: PorterDuffXfermode singletons cached in `WorkspaceCompositor`.
- **19.13**: `AudioCoordinator.players` migrated to `ConcurrentHashMap`.
- **19.14**: PCM cache LRU-capped at 3 clips (~30MB worst-case).
- **19.15**: `isEyedropperActive` setter made private.
- **19.16**: Deferred — `var`+`Bitmap` mutability refactor deferred for architectural risk.

### Fase 18 — Critical Bug Fixes (19/20 completed)
- 19 bug fixes applied: threading ANRs, atomic JSON persistence, orphan tile cleanup, tile name collision, EOS deadlock guards, bitmap recycling safety, executor cleanup, path traversal sanitization, manifest validation, deep copy for undo/redo, thread-safe layer raster, AtomicLong autosave generation, corrupted project surfacing.

### Fase 15 — Auto-save (completed)
- `AutosaveCoordinator` with 5s debounce, 120s periodic, 20-stroke trigger; dirty-flag tracking; restore/discard flows.

### Fase 8/8b/8c — Audio (completed)
- Audio import, waveform rendering, playback sync, scrub audio engine (AudioTrack + PCM), audio as TimelineBlock, MP4/Alpha audio muxing.

### Fase 1-6 — Foundation
- ViewModel modularization (9 coordinators), storyboard panel, blend modes, timeline markers, advanced export settings, `.libelulart` packaging.
