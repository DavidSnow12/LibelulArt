# LibelulArt - Skills (Mapa de capacidades)

> Objetivo: este documento describe que hace hoy la app, que partes estan confirmadas en codigo y que sigue pendiente.
> Esta revision fue actualizada contra el estado real del proyecto el 2026-04-01.
> La auditoria se hizo contrastando `main`, `viewmodel`, repositorios, export, UI Compose y la suite de tests presente en el repo, incluyendo los flujos nuevos de timeline, persistencia y biblioteca de pinceles.

## 1) Resumen de la aplicacion

**LibelulArt** es una app Android de animacion 2D orientada a dibujo por frames con editor propio, timeline libre por bloques/carriles, escenas, capas por bloque, onion skin, reproduccion, exportacion y gestion local de proyectos.

Estado confirmado en codigo:

- Editor principal con toolbar, canvas fijo, timeline superpuesto, panel flotante de capas y navegacion rapida entre escenas.
- Herramientas de dibujo `Pen`, `Brush`, `Eraser`, `Fill` y `Lasso`.
- Ajustes de pincel con presion, estabilizacion, suavizado, spacing, flow, hardness, texture strength, rango pro de tamano, 6 formas de punta, presets persistentes, favoritos, presets de fabrica, import/export JSON y soporte de texturas personalizadas.
- Timeline por bloques con duracion variable, scrubbing, drag, resize, zoom, paneo, seleccion multiple, rango temporal y box selection.
- Escenas con seleccion, renombrado, creacion, duplicado y borrado seguro desde dialogo dedicado.
- Capas por bloque con renombrado, visibilidad, bloqueo, opacidad, duplicado, merge y reordenamiento por drag.
- Home con historial de proyectos, miniaturas, renombrado, borrado, cambio de FPS, resumen de escenas y creacion/edicion con resoluciones predefinidas o personalizadas.
- Exportacion a secuencia PNG, MP4 H264, MP4 Transparente experimental y GIF real, con rango manual, export de escena actual o todas las escenas y fondo configurable.
- Persistencia local con autosave, restauracion del ultimo proyecto, miniaturas, escena activa, color de canvas, brush settings, `customTexturePath` y migracion de formatos legacy.
- Base de QA real con tests JVM/Android, tareas `qaSmoke`, `qaDeep`, `qaUi`, `qaUiExport` y `qaUiStress`, reporte Jacoco, thresholds reforzados por paquetes criticos y jobs pesados en matrix `phone/tablet`.

## 2) Cambios confirmados en esta revision

Estos puntos no estaban bien reflejados en la version anterior del documento y ya existen en la app:

1. **Gestion de escenas mas madura**: hay dialogo visual para crear, duplicar, borrar, renombrar y seleccionar escenas activas.
2. **Box selection real en timeline**: ya no esta pendiente; funciona en modo seleccion, con drag sobre la grilla y auto-scroll en bordes.
3. **Biblioteca de presets mas avanzada**: ya no es solo guardar/aplicar/borrar; ahora incluye renombrado, favoritos persistentes, confirmacion de borrado y feedback de importacion/exportacion.
4. **Presets de fabrica reales**: la app siembra 14 presets protegidos repartidos entre `Sketching`, `Inking`, `Calligraphy` y `Markers`, y evita duplicarlos.
5. **Import/export JSON de presets**: existe flujo de biblioteca global con versionado, merge, regeneracion de ids y resolucion de conflictos de nombres.
6. **Texturas de pincel funcionales**: se pueden importar imagenes, normalizarlas a mascara, almacenarlas en privado y reutilizarlas desde presets/proyecto.
7. **Texturas de assets soportadas**: los presets de fabrica pueden apuntar a `asset://brushes/...` y el canvas las carga de verdad.
8. **Persistencia mas rica de brush settings**: `customTexturePath` se guarda tanto en presets como en el snapshot del proyecto.
9. **QA ampliado en dibujo y timeline**: ya hay tests especificos para texture brushes, factory presets, scene management y box/range selection.
10. **Pipeline QA del modulo**: `app/build.gradle.kts` define `qaSmoke`, `qaDeep`, `qaUi` y verificaciones Jacoco por paquete para `data.project`, `viewmodel`, `timeline` y `export`.
11. **Drag same-lane estabilizado**: mover un bloque dentro del mismo carril ya no compacta huecos ni atrae frames posteriores si no existe solape real.
12. **Colision vertical restaurada**: el drag vertical entre carriles volvio al comportamiento libre anterior por insercion con empuje del destino; se elimino la variante que cerraba huecos del origen y bloqueaba el movimiento.
13. **Resize grupal real por lane**: cuando varios frames seleccionados comparten carril, se redimensionan con el mismo delta sin montarse unos sobre otros, y empujan followers cuando hace falta.
14. **Persistencia reforzada al salir/reabrir**: autosave y guardado final ahora se serializan para evitar que un snapshot viejo reintroduzca fotogramas al volver a abrir la app.
15. **Memoria por frame y por herramienta**: cada frame recuerda su capa activa, `Pen` / `Brush` / `Eraser` guardan settings propios y los proyectos antiguos migran con fallback seguro.
16. **Capas realmente individuales por frame**: los frames nuevos ya no heredan toda la pila de capas; comienzan con una sola capa propia, limpia y desacoplada.
17. **Biblioteca de pinceles mas rica visualmente**: se reforzo el navegador vertical de brushes/texturas, la categoria `Favoritos`, el preview en vivo, el panel de tuning desacoplado, el icono activo del toolbar y la infraestructura de thumbnails persistentes.
18. **Lasso refinado para flujo profesional**: el lasso normal ahora usa handle de rotacion en esquina superior derecha, handle de escala dedicado, pivote central movible y prioridad de `MOVE` dentro de la seleccion para no bloquear el gesto.
19. **Modo avanzado de transform intacto**: `FREE_DEFORM_4_POINT` mantiene sus handles 4/8 y ya no queda afectado por el hit-testing especial del lasso normal.
20. **Brush library responsive**: el navegador ya resuelve layouts `PHONE`, `TABLET_COMPACT` y `WIDE`, con rail vertical, lista densa en tablet y panel de tuning dedicado.
21. **Motor de pincel mas profesional**: cada familia usa `engineProfile` explicito y la dinamica ya responde a velocidad, inclinacion y orientacion del stylus para ancho, suavidad y textura.
22. **Rango pro de tamano confirmado**: el slider ya no se limita al maximo legacy; mapea en curva fina de `1f` a `200f` con comportamiento reforzado para pinceles grandes.
23. **Importacion de texturas mas robusta**: las texturas grandes se reducen al presupuesto real de `512px`, se normalizan a mascara y quedan listas para reutilizarse.

## 3) Mapa de modulos

> Escala: 0-100% segun completitud funcional visible + consistencia con el codigo actual.

| Modulo | Descripcion | Estado | % | Evidencia / Archivos |
|---|---|---|---:|---|
| **UI principal** | Editor, toolbar, feedback de export, escenas, ajustes de proyecto y panel flotante de capas | casi listo | **95%** | `AnimationScreen.kt`, `TopToolbar.kt`, `ScenesDialog.kt`, `ExportDialog.kt`, `ProjectSettingsSheet.kt` |
| **Home / Proyectos** | Lista, miniaturas, crear/editar con resolucion/FPS/color, renombrar, borrar, abrir | casi listo | **94%** | `HomeScreen.kt`, `ProjectFileRepository.kt`, `ProjectSettingsSheet.kt` |
| **Dibujo / Canvas** | Input nativo, herramientas, presion, smoothing, spacing, lasso con pivote movible, engine profiles, rango pro de tamano, color de canvas y texturas de pincel | funcional | **97%** | `DrawingView.kt`, `DrawingCanvas.kt`, `AnimationViewModel.kt`, `BrushStrokeDynamics.kt`, `BrushSizeTuning.kt`, `BrushTextureStorage.kt`, `BrushTextureReferenceLoader.kt` |
| **Biblioteca de pinceles** | Presets persistentes, favoritos, presets de fabrica por familias, import/export JSON, thumbnails, tuning panel y navegador visual adaptativo | funcional | **92%** | `BrushPreset.kt`, `BrushPresetRepository.kt`, `BrushTextureFavoritesRepository.kt`, `BrushBrowserModels.kt`, `TopToolbar.kt`, `AnimationViewModel.kt` |
| **Capas** | Crear, duplicar, borrar, renombrar, lock, visible, opacidad, merge, reorder y memoria de capa activa por frame | funcional | **91%** | `AnimationScreen.kt`, `AnimationViewModel.kt`, `WorkspaceCompositor.kt` |
| **Escenas** | Seleccion, CRUD basico, persistencia de escena activa y export por escena o todas | funcional | **84%** | `ScenesDialog.kt`, `AnimationViewModel.kt`, `SceneSelectionResolver.kt` |
| **Timeline / Bloques** | Bloques por carril, drag, resize, scrub, zoom, playhead, range selection, box selection y drag grupal | casi listo | **97%** | `Timeline.kt`, `TimelineModels.kt`, `TimelineBoxSelection.kt`, `TimelineRangeSelection.kt`, `TimelineLayoutEngine.kt`, `AnimationViewModel.kt` |
| **Onion Skin** | Toggle, prev/next, opacidad, color y cache de mascaras | funcional | **86%** | `DrawingCanvas.kt`, `OnionSkinRenderer.kt`, `AnimationViewModel.kt` |
| **Playback** | Play/pause, loop completo, FPS, respeta slots y duracion variable | funcional | **80%** | `AnimationViewModel.kt` |
| **Exportacion** | PNG, MP4 H264, MP4 Transparente experimental, GIF, calidad, escena actual/todas y fondo configurable | casi listo | **93%** | `AnimationExporter.kt`, `ExportModels.kt`, `PngSequenceExporter.kt`, `Mp4Exporter.kt`, `AlphaVideoExporter.kt`, `GifExporter.kt`, `ExportDialog.kt` |
| **Persistencia** | Save/load, autosave, thumbnails, ultimo proyecto, color de canvas, escena activa, presets, memoria por herramienta/frame y migracion legacy | casi listo | **98%** | `ProjectFileRepository.kt`, `AnimationViewModel.kt`, `BrushPresetRepository.kt` |
| **Previews / Cache** | Miniaturas de timeline/proyectos y cache de onion skin | funcional | **87%** | `FrameThumbnail.kt`, `PreviewBitmapCache.kt`, `DrawingCanvas.kt` |
| **QA / Tests** | Suites JVM y Android reales para persistencia, viewmodel, timeline, escenas, render, canvas, export, presets, brush library y regresion UI estable | funcional | **86%** | `AnimationViewModelSceneManagementTest.kt`, `AnimationViewModelSaveLoadFlowTest.kt`, `AnimationViewModelTimelineFlowTest.kt`, `DrawingViewTextureBrushTest.kt`, `BrushStrokeDynamicsTest.kt`, `BrushSizeTuningTest.kt`, `BrushPresetRepositoryTest.kt`, `BrushLibraryTabletCompactTest.kt`, `ExportAndroidEndToEndTest.kt`, `EditorTimelineCanvasFlowsTest.kt`, `EditorComposeFlowsTest.kt`, `HomeToolbarRegressionTest.kt`, `app/build.gradle.kts`, `.github/workflows/android-ci.yml` |

## 4) Checklist detallado por modulo

### UI principal

- [x] Layout del editor con toolbar, canvas y timeline superpuesto.
- [x] Panel flotante de capas.
- [x] Feedback visual de exportacion en toolbar.
- [x] Menu de proyecto con guardar, renombrar, nuevo proyecto y carga rapida.
- [x] Navegacion rapida entre escenas desde el toolbar.
- [x] Dialogo de escenas con crear, duplicar, borrar, renombrar y seleccionar.
- [x] Ajustes compartidos de proyecto para crear/editar nombre, FPS, resolucion y color de canvas.
- [x] Botones `Undo` / `Redo` accesibles y testeables con semantica estable.
- [x] Long press con haptica para abrir panel Pro en `Pen` / `Brush`.
- [ ] Preferencias globales / ajustes persistentes del editor.
- [ ] Onboarding o tutorial integrado.

### Home / Proyectos

- [x] Crear proyecto con nombre y FPS.
- [x] Crear proyecto con resolucion preset o personalizada.
- [x] Listado de proyectos con miniatura.
- [x] Miniaturas respetan la escena activa guardada del proyecto.
- [x] Tarjetas muestran cantidad de escenas y escena activa.
- [x] Abrir proyecto actual o cualquier proyecto reciente.
- [x] Renombrar / borrar proyecto.
- [x] Cambiar FPS desde Home.
- [x] Editar nombre, FPS y color de canvas desde Home.
- [ ] Importar / exportar proyecto completo.
- [ ] Filtros, busqueda o carpetas para proyectos.

### Dibujo / Canvas / Herramientas

- [x] `Pen`, `Brush`, `Eraser`, `Fill`, `Lasso`.
- [x] Presion para tamano y opacidad.
- [x] Estabilizacion, suavizado y spacing.
- [x] Formas de pincel: `Round`, `Square`, `Calligraphy`, `Marker`, `Pencil`, `Airbrush`.
- [x] `Pen`, `Brush` y `Eraser` recuerdan sus propios settings al cambiar de herramienta.
- [x] Guardar, aplicar y borrar presets de pincel persistentes desde el panel Pro.
- [x] Opacidad y tamano ajustables en sliders dedicados.
- [x] Slider de tamano con curva pro y rango real `1..200`.
- [x] `Flow`, `Hardness` y `Texture Strength` ajustables desde el tuning panel.
- [x] Perfiles de motor de pincel por preset/familia (`engineProfile`) con respuesta distinta.
- [x] Dinamica de stylus para velocidad, inclinacion y orientacion aplicada a ancho y textura cuando corresponde.
- [x] Lasso con estampado de seleccion al cambiar de herramienta.
- [x] Lasso auto-committeado al cambiar de frame sin contaminar otros frames.
- [x] Undo/redo de transformaciones lasso auto-committeadas probado contra navegacion entre frames.
- [x] Lasso normal con handle de rotacion en esquina superior derecha.
- [x] Lasso normal con handle de escala dedicado e iconografia propia.
- [x] Pivote central movible para fijar el ancla de rotacion / escala.
- [x] Prioridad de mover seleccion desde el interior sin que el pivote robe el gesto.
- [x] `FREE_DEFORM_4_POINT` preservado con su contrato de handles independiente.
- [x] Color de canvas persistente por proyecto.
- [x] Importar texturas de pincel desde imagen y normalizarlas a mascara reutilizable.
- [x] Cargar texturas de assets desde presets de fabrica.
- [x] Dibujo texturizado validado en tests del canvas.
- [ ] Seleccion multiple entre capas.

### Biblioteca de pinceles

- [x] Biblioteca global persistente en almacenamiento interno.
- [x] Guardar preset desde el estado actual del pincel.
- [x] Aplicar preset y sincronizarlo con `brushSettings` y snapshot del proyecto.
- [x] Marcar presets y texturas como favoritos con persistencia real.
- [x] Renombrar presets de usuario.
- [x] Borrar presets de usuario con confirmacion.
- [x] Exportar la biblioteca a JSON versionado.
- [x] Importar biblioteca desde JSON con merge, ids nuevos y resumen de errores/omitidos.
- [x] Presets de fabrica protegidos contra borrado o renombrado.
- [x] 14 presets de fabrica sembrados automaticamente y sin duplicados.
- [x] Presets conservan `customTexturePath`.
- [x] Familias reales en biblioteca: `Favoritos`, `Sketching`, `Inking`, `Calligraphy`, `Markers`, `Textures`, `Importadas` y `Mis pinceles`.
- [x] Biblioteca visual vertical con rail de categorias, preview en vivo y panel tecnico desacoplado.
- [x] Layout adaptativo `PHONE` / `TABLET_COMPACT` / `WIDE` para la biblioteca de pinceles.
- [x] Icono del brush activo en toolbar sincronizado con el estado actual del brush.
- [x] Infraestructura de thumbnails persistentes para presets y texturas.
- [ ] Miniaturas realmente distintivas por preset/familia aun no estan al nivel objetivo; varias previews siguen viendose demasiado parecidas.
- [ ] Layout del brush library aun necesita mas compactacion fina para igualar mejor la referencia tipo Procreate.
- [ ] Organizacion por carpetas, tags o colecciones personalizadas.
- [ ] Import/export parcial por grupos o colecciones.

### Escenas

- [x] Seleccionar escena activa.
- [x] Crear escenas nuevas.
- [x] Duplicar escena actual o seleccionada.
- [x] Renombrar escenas.
- [x] Borrar escenas manteniendo al menos una disponible.
- [x] Persistir escena activa al guardar/cargar.
- [x] Navegacion rapida anterior/siguiente desde toolbar.
- [x] Exportar escena actual o todas las escenas.
- [ ] Reordenar escenas manualmente.
- [ ] Vista global mas visual con thumbnails por escena.

### Capas

- [x] Anadir, duplicar y borrar capas.
- [x] Reordenar capas por drag.
- [x] Renombrar capa.
- [x] Lock / visible.
- [x] Opacidad por capa.
- [x] Merge down.
- [x] Cada frame recuerda su capa activa al navegar, guardar y reabrir.
- [x] Los frames nuevos empiezan con una sola capa propia, sin heredar la pila global.
- [ ] Modos de mezcla.
- [ ] Grupos de capas.
- [ ] Operaciones por varias capas a la vez.

### Timeline / Bloques

- [x] Anadir, borrar y duplicar bloques.
- [x] Reordenar bloques por drag.
- [x] Mover bloques entre carriles.
- [x] Duracion variable por bloque con resize.
- [x] Drag en la misma lane sin compactacion automatica de huecos.
- [x] Tap o drag leve sobre un bloque no altera el layout si no cambia realmente de destino.
- [x] Colision vertical entre lanes resuelta por insercion + empuje, no por swap.
- [x] Drag vertical restaurado al comportamiento libre anterior; ya no usa la variante que cerraba huecos del origen y endurecia el movimiento.
- [x] Resize grupal con delta uniforme sin solape entre seleccionados de la misma lane.
- [x] Resize grupal empuja followers no seleccionados hacia adelante cuando el grupo los alcanza.
- [x] Playhead y scrubbing.
- [x] Zoom horizontal y vertical.
- [x] Paneo con gesto y fling.
- [x] Panel de capas desacoplado del timeline.
- [x] Seleccion multiple v1 por modo explicito: seleccionar, limpiar, borrar, duplicar y mover grupo.
- [x] Seleccion por rango temporal v1 por modo explicito.
- [x] Box selection por drag en la grilla con union aditiva sobre la seleccion actual.
- [x] Auto-scroll durante box selection cerca de los bordes del viewport.
- [ ] Markers / etiquetas.
- [ ] Operaciones de ripple o desplazamiento inteligente mas completas.
- [ ] Combinaciones mas avanzadas de seleccion y rango.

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
- [x] MP4 Transparente experimental con deteccion de compatibilidad.
- [x] GIF real.
- [x] Exportar escena actual o todas las escenas.
- [x] Fondo configurable por color o transparencia segun formato.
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
- [x] Restaurar escena activa al reabrir proyecto.
- [x] Historial visible en Home.
- [x] Guardado de brush settings.
- [x] Guardado separado de settings para `Pen`, `Brush` y `Eraser`.
- [x] Guardado del color de canvas.
- [x] Guardado de capas, opacidad, bloques y tiles.
- [x] Guardado de capa activa por frame.
- [x] Persistencia local de presets de pincel.
- [x] Persistencia de `customTexturePath` en brush settings.
- [x] Serializacion de guardados para evitar que autosaves viejos reintroduzcan estados del timeline al reabrir.
- [x] Recarga del timeline validada sin clonar bloques ni reaparecer frames al volver a entrar.
- [x] Migracion de formatos legacy a la estructura actual.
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
- [x] Tests unitarios de layout del timeline, seleccion por rango, box selection y drag same-lane/cross-lane.
- [x] Tests de persistencia real: round-trip, metadata, thumbnails, migracion legacy y recarga sin clonar bloques.
- [x] Tests de `AnimationViewModel`: undo/redo, timeline flows, save/load, playback, escenas, presets y resize grupal por lane.
- [x] Tests de memoria separada por herramienta (`Pen` / `Brush` / `Eraser`) y capa activa por frame.
- [x] Tests unitarios de presets de pincel: repositorio, favoritos, siembra factory expandida, import/export y aplicacion desde `AnimationViewModel`.
- [x] Tests del brush library adaptativo, incluyendo `TABLET_COMPACT` en Android.
- [x] Tests unitarios de tuning de tamano pro y dinamica de trazo por perfil/speed/tilt/orientation.
- [x] Tests de importacion de texturas con downscale al presupuesto real de `512px`.
- [x] Tests de texture brushes y carga de texturas `asset://...`.
- [x] Tests de render determinista: compositor y onion skin.
- [x] Tests de canvas: estado, interaccion, fill async, lasso, scale/rotate y auto-commit al cambiar frame.
- [x] Tests de export con IO realista en JVM.
- [x] Android tests reales del editor: canvas + timeline + undo/redo + playback/onion skin + lasso entre frames.
- [x] Android tests end-to-end de export con `ContentResolver` / `DocumentsProvider`.
- [x] Tareas `qaSmoke`, `qaDeep`, `qaUi`, `qaUiExport` y `qaUiStress` definidas en Gradle.
- [x] Thresholds Jacoco reforzados por paquetes criticos de dominio y flujo central.
- [x] Hooks estables de testabilidad Compose para Home, toolbar, escenas, project sheet y controles principales del timeline.
- [x] Regresiones instrumentadas dedicadas para Home, toolbar, escenas, project sheet, timeline UI, validaciones del dialogo de export y flujos save/reopen desde UI real.
- [x] Jobs pesados manuales/programados para `qaUiExport` y `qaUiStress` con matrix minima `phone/tablet`.
- [ ] Cobertura amplia de UI completa en device matrix o emulador estable.
- [ ] Cobertura JVM de paquetes Compose todavia limitada frente a la cobertura Android UI.

## 5) Carencias principales de alto impacto

1. **Biblioteca de pinceles aun no alcanza el nivel visual y organizativo objetivo**: ya existen favoritos, familias, tuning panel, preview en vivo e infraestructura persistente, pero falta una diferenciacion mucho mas fuerte entre miniaturas, mejor compactacion final y organizacion mas profunda por carpetas/tags.
2. **Escenas aun sin board visual completo**: ya hay CRUD y seleccion solidos, pero falta una vista mas rica con overview, thumbnails y reorder.
3. **Modos de mezcla y grupos de capas**.
4. **Timeline avanzado**: faltan markers, ripple mas inteligente y combinaciones de seleccion mas profundas.
5. **Ajustes avanzados de exportacion**.
6. **Cobertura de QA aun incompleta**: la base ya es seria, pero falta ampliar matriz de dispositivos y subir el liston de cobertura global.

## 6) Protocolo de cambios

1. Cuando se haga una mejora funcional aprobada, este archivo debe actualizar:
   - checklist del modulo afectado
   - porcentaje del modulo afectado
   - historial de cambios
2. Las revisiones documentales como esta deben contrastarse contra el codigo real, no solo contra el comportamiento esperado.

## 7) Historial de cambios

- 2026-03-10: creacion inicial de `docs/skills.md`.
- 2026-03-16: auditoria completa del estado real de la app y alineacion del documento con timeline por bloques/carriles, opacidad por capa, Home con resolucion personalizada, export dialog nuevo, GIF real, rango manual de export, persistencia legacy y miniaturas.
- 2026-03-16: persistencia de escena activa y miniaturas de Home alineadas con la escena activa del proyecto.
- 2026-03-16: Home ahora muestra resumen de escenas por proyecto, incluyendo cantidad y escena activa guardada.
- 2026-03-16: toolbar del editor con navegacion rapida entre escenas activas.
- 2026-03-16: timeline con seleccion multiple v1 en modo explicito, duplicado/borrado en lote y drag grupal con tests del layout engine.
- 2026-03-16: timeline con seleccion por rango temporal v1, overlay visual del rango y reemplazo de seleccion por interseccion.
- 2026-03-17: actualizado el progreso de QA y documentados los tests reales de persistencia, viewmodel, render, canvas, export y editor Android.
- 2026-03-17: documentados los cambios de accesibilidad/testabilidad de `Undo` / `Redo` y la validacion real del flujo lasso auto-committeado con undo/redo desde toolbar.
- 2026-03-17: documentados presets de pincel persistentes con guardado/aplicacion/borrado, sus tests unitarios y el long press con haptica para abrir panel Pro de `Pen` / `Brush`.
- 2026-03-23: auditoria rehecha contra el codigo actual para documentar CRUD visual de escenas, box selection real en timeline y soporte de texturas de pincel.
- 2026-03-23: documentados presets de fabrica, import/export JSON de biblioteca, renombrado de presets y persistencia de `customTexturePath`.
- 2026-03-23: actualizada la seccion QA con tests de scene management, texture brushes, box selection y tareas `qaSmoke` / `qaDeep` con thresholds Jacoco por paquete.
- 2026-03-24: documentados los cambios de timeline para drag same-lane sin compactacion, colision vertical por empuje y resize grupal por lane sin solape.
- 2026-03-24: documentado el refuerzo de persistencia para serializar autosave/guardado final y evitar reaparicion de fotogramas al salir y volver a entrar.
- 2026-03-24: actualizada la seccion QA con cobertura nueva de `AnimationViewModelTimelineFlowTest`, `EditorTimelineCanvasFlowsTest` y `AnimationViewModelSaveLoadFlowTest`.
- 2026-03-25: QA separado en `qaSmoke`, `qaDeep` y `qaUi`, con hooks Compose mas estables y nuevas regresiones instrumentadas para Home, toolbar, escenas, project sheet y timeline UI.
- 2026-03-25: Fase 2A de QA iniciada con thresholds Jacoco mas exigentes, suite dedicada `qaUiExport`, stress opt-in `qaUiStress` y workflow CI con jobs pesados manuales/programados.
- 2026-03-25: Fase 2B.1 anade matrix `phone/tablet` para export/stress en CI y nuevas regresiones UI para save/reopen y cambios de visibilidad del dialogo de export.
- 2026-03-27: documentada la biblioteca visual de pinceles con rail vertical, preview en vivo, icono activo en toolbar y soporte de thumbnails persistentes para presets/texturas.
- 2026-03-27: documentada la memoria por herramienta para `Pen`, `Brush` y `Eraser`, junto con la persistencia de capa activa por frame.
- 2026-03-27: documentado que los frames nuevos empiezan con una sola capa individual y no heredan la pila de capas de otros frames.
- 2026-03-27: documentada la restauracion del drag vertical libre del timeline, revirtiendo la variante que endurecia el movimiento entre carriles.
- 2026-03-28: documentado el lasso refinado con handle de rotacion en esquina superior derecha, handle de escala dedicado, pivote central movible y prioridad de `MOVE` dentro de la seleccion.
- 2026-03-28: rebajada la completitud declarada de la biblioteca de pinceles para reflejar honestamente que las miniaturas y el layout compacto aun necesitan otra pasada fuerte de polish visual.
- 2026-04-01: documentados favoritos persistentes para presets y texturas, junto con la categoria `Favoritos` y la clasificacion real de la biblioteca por familias.
- 2026-04-01: actualizada la biblioteca de pinceles a 14 presets de fabrica y layouts `PHONE` / `TABLET_COMPACT` / `WIDE` con tuning panel dedicado.
- 2026-04-01: documentados el rango pro de tamano `1..200`, `Texture Strength`, el motor de `engineProfile` por familia y las pruebas nuevas de dinamica/stylus/importacion de texturas.

---

**Ultima actualizacion:** 2026-04-01
