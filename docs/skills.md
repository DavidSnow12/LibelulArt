# LibelulArt - Skills (Mapa de capacidades)

> Objetivo: este documento describe que hace hoy la app, que partes estan confirmadas en codigo y que sigue pendiente.
> Esta revision fue actualizada contra el estado real del proyecto el 2026-03-16.

## 1) Resumen de la aplicacion

**LibelulArt** es una app Android de animacion 2D orientada a dibujo por frames con editor propio, timeline libre por bloques/carriles, capas por bloque, onion skin, reproduccion, exportacion y gestion local de proyectos.

Estado confirmado en codigo:

- Editor principal con toolbar, canvas fijo y timeline superpuesto.
- Herramientas de dibujo `Pen`, `Brush`, `Eraser`, `Fill` y `Lasso`.
- Ajustes de pincel con presion, estabilizacion, suavizado, spacing y 6 formas de punta.
- Timeline por bloques con duracion variable, scrubbing, drag, resize, zoom y paneo.
- Capas por bloque con renombrado, visibilidad, bloqueo, opacidad, duplicado, merge y reordenamiento.
- Home con historial de proyectos, miniaturas, renombrado, borrado, cambio de FPS y creacion con resoluciones predefinidas o personalizadas.
- Exportacion a secuencia PNG, MP4 H264 y GIF real, con rango manual y presets de calidad.
- Persistencia local con autosave, restauracion del ultimo proyecto, miniaturas y migracion de formatos legacy.

## 2) Cambios confirmados en esta revision

Estos puntos no estaban bien reflejados en la version anterior del documento y ya existen en la app:

1. **GIF real implementado**: ya no esta pendiente. Existe encoder dedicado en `GifExporter.kt`.
2. **Export dialog completo**: formato, FPS, calidad, exportar todo o rango manual y eleccion de destino segun formato.
3. **Creacion de proyecto con resolucion personalizada**: desde Home se puede crear con presets o valores manuales.
4. **Opacidad por capa funcional**: disponible desde el panel flotante de capas y aplicada tambien en composicion/export.
5. **Timeline por bloques y carriles**: no es solo una lista lineal de frames; hay bloques libres con `laneIndex`, drag entre carriles y resize por duracion.
6. **Zoom y paneo avanzados en timeline**: scrubbing, gesto de 2 dedos, rueda vertical/horizontal de overview y fling horizontal.
7. **Persistencia mas rica**: guarda geometria del proyecto, brush settings, tiles por capa, bloques de timeline y metadatos de exportacion/preview.
8. **Miniaturas reales de proyectos**: Home carga previews compuestas y las cachea.
9. **Compatibilidad con proyectos legacy**: el repositorio migra estructuras antiguas basadas en `frames`, `tracks` o `layers`.
10. **Tests reales en exportacion**: ya hay unit tests para validacion de requests de export.

## 3) Mapa de modulos

> Escala: 0-100% segun completitud funcional visible + consistencia con el codigo actual.

| Modulo | Descripcion | Estado | % | Evidencia / Archivos |
|---|---|---|---:|---|
| **UI principal** | Editor, toolbar, panel flotante de capas, feedback de export | estable | **87%** | `AnimationScreen.kt`, `TopToolbar.kt`, `ExportDialog.kt`, `BrushSliders.kt` |
| **Home / Proyectos** | Lista, miniaturas, crear con resolucion/FPS, renombrar, borrar, abrir | estable | **90%** | `HomeScreen.kt`, `ProjectFileRepository.kt` |
| **Dibujo / Canvas** | Input nativo, herramientas, presion, smoothing, spacing, lasso | funcional | **84%** | `DrawingView.kt`, `DrawingCanvas.kt`, `AnimationViewModel.kt` |
| **Capas** | Crear, duplicar, borrar, renombrar, lock, visible, opacidad, merge, reorder | funcional | **88%** | `AnimationScreen.kt`, `AnimationViewModel.kt`, `WorkspaceCompositor.kt` |
| **Timeline / Bloques** | Bloques por carril, drag, resize, scrub, zoom, playhead, overview | funcional | **90%** | `Timeline.kt`, `TimelineModels.kt`, `AnimationViewModel.kt` |
| **Onion Skin** | Toggle, prev/next, opacidad, color y cache de mascaras | funcional | **86%** | `DrawingCanvas.kt`, `OnionSkinRenderer.kt`, `AnimationViewModel.kt` |
| **Playback** | Play/pause, loop completo, FPS, respeta slots y duracion variable | estable | **78%** | `AnimationViewModel.kt` |
| **Exportacion** | PNG sequence, MP4 H264, GIF, calidad, rango manual, selectors SAF | funcional | **88%** | `AnimationExporter.kt`, `ExportModels.kt`, `PngSequenceExporter.kt`, `Mp4Exporter.kt`, `GifExporter.kt`, `ExportDialog.kt` |
| **Persistencia** | Save/load, autosave, thumbnails, ultimo proyecto, migracion legacy | funcional | **90%** | `ProjectFileRepository.kt`, `AnimationViewModel.kt` |
| **Previews / Cache** | Miniaturas de timeline/proyectos y cache de onion skin | funcional | **86%** | `FrameThumbnail.kt`, `PreviewBitmapCache.kt`, `DrawingCanvas.kt` |
| **QA / Tests** | Tests unitarios reales aun limitados | basico | **22%** | `ExportRequestValidatorTest.kt`, `ExampleUnitTest.kt`, `ExampleInstrumentedTest.kt` |

## 4) Checklist detallado por modulo

### UI principal

- [x] Layout del editor con toolbar, canvas y timeline superpuesto.
- [x] Panel flotante de capas.
- [x] Feedback visual de exportacion en toolbar.
- [x] Menu de proyecto con guardar, renombrar, nuevo proyecto y carga rapida.
- [ ] Preferencias globales / ajustes persistentes del editor.
- [ ] Onboarding o tutorial integrado.

### Home / Proyectos

- [x] Crear proyecto con nombre y FPS.
- [x] Crear proyecto con resolucion preset o personalizada.
- [x] Listado de proyectos con miniatura.
- [x] Abrir proyecto actual o cualquier proyecto reciente.
- [x] Renombrar / borrar proyecto.
- [x] Cambiar FPS desde Home.
- [ ] Importar / exportar proyecto completo.
- [ ] Filtros, busqueda o carpetas para proyectos.

### Dibujo / Canvas / Herramientas

- [x] `Pen`, `Brush`, `Eraser`, `Fill`, `Lasso`.
- [x] Presion para tamano y opacidad.
- [x] Estabilizacion, suavizado y spacing.
- [x] Formas de pincel: `Round`, `Square`, `Calligraphy`, `Marker`, `Pencil`, `Airbrush`.
- [x] Opacidad y tamano ajustables en sliders dedicados.
- [x] Lasso con estampado de seleccion al cambiar de herramienta.
- [ ] Biblioteca de pinceles con presets guardados.
- [ ] Texturas personalizadas.
- [ ] Seleccion multiple entre bloques/capas.

### Capas

- [x] Anadir, duplicar y borrar capas.
- [x] Reordenar capas por drag.
- [x] Renombrar capa.
- [x] Lock / visible.
- [x] Opacidad por capa.
- [x] Merge down.
- [ ] Modos de mezcla.
- [ ] Grupos de capas.
- [ ] Operaciones por varias capas a la vez.

### Timeline / Bloques

- [x] Anadir, borrar y duplicar bloques.
- [x] Reordenar bloques por drag.
- [x] Mover bloques entre carriles.
- [x] Duracion variable por bloque con resize.
- [x] Playhead y scrubbing.
- [x] Zoom horizontal y vertical.
- [x] Paneo con gesto y fling.
- [x] Panel de capas desacoplado del timeline.
- [ ] Seleccion multiple o edicion por rangos.
- [ ] Etiquetas / markers.
- [ ] Operaciones de ripple o desplazamiento inteligente mas completas.

### Onion Skin

- [x] Toggle on/off.
- [x] Ajuste de frames previos y siguientes.
- [x] Ajuste de opacidad previa y siguiente.
- [x] Color previo y siguiente configurable.
- [x] Cache de mascaras para reducir trabajo repetido.
- [ ] Estrategias extra de degradacion para escenas muy pesadas.

### Playback

- [x] Play / Pause.
- [x] Respeta FPS del proyecto.
- [x] Recorre el timeline completo en loop.
- [x] Respeta duracion variable porque reproduce por slots.
- [x] Desactiva onion skin durante playback y lo restaura al terminar.
- [ ] Loop por rango seleccionado.
- [ ] Controles de shuttle / scrubbing avanzado de reproduccion.

### Exportacion

- [x] Secuencia PNG en carpeta elegida por el usuario.
- [x] MP4 H264.
- [x] GIF real.
- [x] Selector de rango manual o exportacion completa.
- [x] Presets de calidad para MP4 y GIF.
- [x] Normalizacion de nombre de archivo y validacion de request.
- [x] Uso de SAF: archivo para MP4/GIF y carpeta para PNG.
- [ ] Override de resolucion de export distinta al canvas.
- [ ] Ajustes avanzados manuales de bitrate / transparencia / loop GIF.

### Persistencia

- [x] Guardar / cargar proyecto.
- [x] Autosave.
- [x] Restaurar ultimo proyecto abierto.
- [x] Historial visible en Home.
- [x] Guardado de brush settings.
- [x] Guardado de capas, opacidad, bloques y tiles.
- [x] Migracion de formatos legacy a la estructura actual.
- [ ] UI para multiples escenas.
- [ ] Backup o export del proyecto como paquete.

### Previews / Cache

- [x] Miniaturas de timeline.
- [x] Miniaturas de proyectos en Home.
- [x] Cache reutilizable de previews.
- [x] Cache dedicada para onion skin.
- [ ] Politicas mas finas de invalidacion y limites de memoria.

### QA / Tests

- [x] Estructura base de tests.
- [x] Tests unitarios para validacion de export.
- [ ] Tests de timeline, persistencia y canvas.
- [ ] Tests UI / instrumentados reales.

## 5) Carencias principales de alto impacto

1. **UI real para multiples escenas**: el modelo soporta `scenes`, pero la app opera sobre la primera escena.
2. **Modos de mezcla y grupos de capas**.
3. **Biblioteca de pinceles y presets persistentes**.
4. **Seleccion multiple en timeline y operaciones por rango**.
5. **Ajustes avanzados de exportacion**.
6. **Cobertura de tests todavia baja**.

## 6) Protocolo de cambios

1. Cuando se haga una mejora funcional aprobada, este archivo debe actualizar:
   - checklist del modulo afectado
   - porcentaje del modulo afectado
   - historial de cambios
2. Las revisiones documentales como esta deben contrastarse contra el codigo real, no solo contra el comportamiento esperado.

## 7) Historial de cambios

- 2026-03-10: creacion inicial de `docs/skills.md`.
- 2026-03-16: auditoria completa del estado real de la app y alineacion del documento con timeline por bloques/carriles, opacidad por capa, Home con resolucion personalizada, export dialog nuevo, GIF real, rango manual de export, persistencia legacy y miniaturas.

---

**Ultima actualizacion:** 2026-03-16
