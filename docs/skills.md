# LibelulArt — Skills (Mapa de capacidades)

> **Objetivo:** Esta “Skill” describe qué es la app, qué características tiene y cuáles faltan o requieren mejoras. También define el **protocolo de cambios**: cada vez que la IA modifique/complete una función, **primero te preguntará si está bien**; cuando respondas “sí”, **se actualiza este documento** con el nuevo % y el checklist correspondiente.

## 1) Resumen de la aplicación
**LibelulArt** es una app Android de animación 2D con enfoque en dibujo por frames, capas por frame, timeline con duraciones variables, onion‑skin, herramientas de dibujo (pen/brush/eraser/fill/lasso), reproducción de animación y exportación (PNG sequence y MP4). Gestiona proyectos localmente con autosave, historial de proyectos y previsualizaciones en baja resolución.

## 2) Mapa de módulos (tabla con %)

> **Escala:** 0–100% según completitud funcional + estabilidad.

| Módulo | Descripción | Estado | % | Evidencia/Archivos |
|---|---|---|---:|---|
| **UI principal** | Pantalla de edición, paneles, layout general | ✅ estable | **80%** | `AnimationScreen.kt`, `TopToolbar.kt`, `BrushSliders.kt` |
| **Home/Proyectos** | Lista, crear, renombrar, FPS, borrar, abrir | ✅ estable | **85%** | `HomeScreen.kt` |
| **Dibujo/Canvas** | Input, herramientas, pinceles, presión, lasso | ✅ funcional | **78%** | `DrawingView.kt`, `DrawingCanvas.kt` |
| **Capas** | Añadir, duplicar, renombrar, lock/visible, mover, merge | ✅ funcional | **75%** | `AnimationViewModel.kt`, `AnimationScreen.kt` |
| **Timeline/Frames** | Añadir, duplicar, borrar, reorder, duración, zoom | ✅ funcional | **78%** | `Timeline.kt`, `FrameThumbnail.kt` |
| **Onion Skin** | Toggle, prev/next, opacidad, color | ✅ funcional | **75%** | `Timeline.kt`, `DrawingView.kt` |
| **Playback** | Reproducir con FPS y duración por frame | ✅ básico | **70%** | `AnimationViewModel.kt` |
| **Exportación** | PNG seq, MP4 H264, GIF (pendiente) | ⚠️ parcial | **55%** | `AnimationExporter.kt`, `PngSequenceExporter.kt`, `Mp4Exporter.kt`, `GifExporter.kt` |
| **Persistencia** | Guardar/cargar/autosave, historial, fps | ✅ funcional | **80%** | `ProjectFileRepository.kt`, `AnimationViewModel.kt` |
| **Previews/Cache** | Miniaturas y LRU cache | ✅ funcional | **75%** | `PreviewBitmapCache.kt`, `FrameThumbnail.kt` |
| **QA/Tests** | Unit/Instrumentation | ❌ mínimo | **10%** | `ExampleUnitTest.kt`, `ExampleInstrumentedTest.kt` |

## 3) Checklist detallado por módulo

### UI principal
- [x] Layout editor con toolbar, canvas y timeline superpuesto.
- [x] Controles de herramientas con dropdowns.
- [x] Selectores de color básicos.
- [ ] Ajustes avanzados (gestos/atajos configurables, preferencias).
- [ ] Sistema de tutoriales/onboarding.

### Home / Proyectos
- [x] Crear proyecto con nombre y FPS.
- [x] Listado de proyectos y abrir actual.
- [x] Renombrar/borrar proyecto.
- [x] Cambiar FPS desde Home.
- [ ] Importar/exportar proyectos.

### Dibujo / Canvas / Herramientas
- [x] Pen, Brush, Eraser, Fill, Lasso.
- [x] Presión para tamaño/opacidad.
- [x] Estabilización, suavizado y spacing.
- [x] Variantes de forma de pincel.
- [ ] Librería de pinceles con presets/guardado.
- [ ] Texturas personalizadas.
- [ ] Selección multi‑frame o multi‑capa.

### Capas
- [x] Añadir, duplicar, borrar capas.
- [x] Reordenar capas (drag).
- [x] Lock/Visible.
- [x] Merge down.
- [ ] Opacidad por capa.
- [ ] Modos de mezcla.
- [ ] Grupos de capas.

### Timeline / Frames
- [x] Añadir/borrar/duplicar frames.
- [x] Reordenar frames con long‑press.
- [x] Duración por frame (handle).
- [x] Zoom timeline y playhead.
- [ ] Edición por rangos/selección múltiple.
- [ ] Marcas/etiquetas en timeline.

### Onion Skin
- [x] Toggle on/off.
- [x] Ajuste de prev/next frames.
- [x] Ajuste de opacidad.
- [x] Colores configurables (incluye negro/blanco).
- [ ] Cache/optimización para escenas grandes.

### Playback
- [x] Play/Pause.
- [x] FPS configurable.
- [x] Respeta duración por frame.
- [ ] Loop y rango de reproducción.
- [ ] Scrubbing avanzado.

### Exportación
- [x] PNG sequence.
- [x] MP4 H264.
- [ ] GIF (falta encoder real).
- [ ] Selección de rango de frames.
- [ ] Ajustes avanzados (bitrate, tamaño, transparencia).

### Persistencia
- [x] Guardar/cargar proyecto.
- [x] Autosave.
- [x] Historial en Home.
- [ ] Multi‑escena (UI para gestionar escenas).
- [ ] Copias de seguridad / export de proyecto.

### Previews / Cache
- [x] Miniaturas en timeline.
- [x] LRU cache.
- [ ] Invalidación avanzada por cambios masivos.

### QA / Tests
- [x] Estructura base (tests de ejemplo).
- [ ] Tests unitarios y de UI reales.

## 4) Carencias principales (alto impacto)
1. **Export GIF real** (encoder faltante).
2. **Gestión de escenas** (UI y lógica para múltiples escenas).
3. **Opacidad/modos de mezcla por capa**.
4. **Selección múltiple y edición por rangos en timeline**.
5. **Presets de pincel + biblioteca personalizada**.
6. **QA/Test coverage** (bajo).

## 5) Protocolo de cambios (obligatorio)
1. **La IA propone un cambio** → **SIEMPRE** pregunta: *“¿Va bien esta modificación?”*.
2. **Si respondes “sí”**: se actualiza este archivo con:
   - ✅ Checklist correspondiente.
   - % del módulo afectado.
   - Nota breve en “Historial de cambios”.
3. **Si respondes “no”**: se ajusta y se vuelve a pedir confirmación.

## 6) Historial de cambios (a partir de hoy)
> (Se irá completando cada vez que apruebes un cambio.)

- ✅ **Aprobado**: Creación inicial de `docs/skills.md` (Mapa de capacidades) — 2026-03-10.

***
**Última actualización:** 2026-03-10

***