# LibelulArt - Roadmap de producto (6-8 semanas)

> Objetivo: priorizar las mejoras con mayor impacto visible para el usuario sin romper las funciones ya estables.
> Fecha de revision real: 2026-03-28
> Este documento reemplaza la version anterior del roadmap y queda alineado con `docs/skills.md`.

## 1) Estado actual

LibelulArt ya tiene una base fuerte de editor, persistencia y timeline. La app ya no esta en fase de "activar escenas" o "agregar presets basicos"; hoy el siguiente salto importante es subir la calidad percibida y la sensacion profesional del producto.

## 2) Que ya esta resuelto

- Escenas con CRUD visual, escena activa persistente y export por escena o por todas.
- Timeline con multi-seleccion, range selection, box selection, drag grupal, resize grupal y drag vertical libre restaurado.
- Presets de pincel persistentes con import/export JSON, presets de fabrica y soporte de texturas `asset://...` e importadas.
- Memoria por frame y por herramienta para `Pen`, `Brush` y `Eraser`.
- Capas individuales por frame; los frames nuevos ya no heredan la pila de capas completa.
- Lasso con mover, rotar, escalar y pivote central movible.
- Persistencia robusta con autosave, restauracion del ultimo proyecto y migracion legacy.

## 3) Que esta casi terminado

### Brush Library Pro

Ya tiene navegador vertical, preview en vivo, icono activo del brush, thumbnails persistentes y panel tecnico separado. Le falta una pasada fuerte de polish visual para llegar al nivel esperado.

### Lasso / Transform

La base funcional ya esta muy fuerte. Falta sobre todo refinamiento visual y mejores detalles de feedback.

### Timeline avanzado

La interaccion central ya es estable. Lo que queda pendiente es mas de herramientas pro y refinamiento que de funcionalidad basica.

## 4) Que sigue incompleto

### Brush Library Pro

- miniaturas realmente distintas por preset y familia
- preview vivo mas fiel al resultado real
- compactacion final del panel
- favoritos, tags o filtro minimo

### Scene Browser visual

- thumbnails por escena
- seleccion visual mas fuerte
- reorder manual de escenas

### Export avanzado

- override de resolucion
- loop GIF configurable
- bitrate opcional

### Capas avanzadas

- blend modes seguros
- grupos de capas
- operaciones por varias capas

### Proyecto portable

- export/import de proyecto completo
- backup sencillo entre dispositivos

## 5) Orden definitivo de prioridades

1. **Brush Library Pro**
2. **Scene Browser visual**
3. **Export avanzado**
4. **Capas avanzadas**

Este orden prioriza polish visible, claridad de uso y valor inmediato para artistas antes de tocar primero las zonas mas fragiles del compositor.

## 6) Fases de trabajo

### Fase 1: Brush Library Pro

**Objetivo de producto**

Hacer que la biblioteca de pinceles se sienta profesional y legible a primera vista.

**Exito esperado para el usuario**

El usuario debe reconocer brushes, texturas y variantes sin depender tanto del nombre y sin que el panel tape demasiado canvas.

**Mejoras visibles para el usuario**

- miniaturas realmente distintas por preset y familia
- preview vivo mas fiel
- compactacion final del panel
- icono activo del toolbar mas exacto
- favoritos o filtro minimo

**Alcance minimo seguro**

- renderer unificado de preview para thumbnails, preview vivo e icono activo
- compactacion del layout del browser
- diferenciacion visual clara entre sketching, inking, markers, textures e importadas
- filtro o favorito minimo sin tocar persistencia compleja

**Riesgos**

- sobre-diseñar la UI y volver a tapar demasiado el canvas
- generar miniaturas bonitas pero poco fieles al brush real

**Mitigacion**

- mantener cache versionado
- usar un renderer comun para todas las previews
- validar contra el estado real del brush y no solo contra categorias

**Criterios de salida**

- el usuario distingue brushes sin leer nombres
- el panel deja mas canvas visible
- preview, icono y thumbnail cuentan la misma historia visual

### Fase 2: Scene Browser visual

**Objetivo de producto**

Hacer que escenas dejen de sentirse solo como CRUD y pasen a sentirse como un navegador visual real.

**Exito esperado para el usuario**

El usuario debe poder entender rapidamente sus escenas, ubicarse y reordenarlas sin friccion.

**Mejoras visibles para el usuario**

- thumbnails por escena
- seleccion visual fuerte
- reorder manual

**Alcance minimo seguro**

- panel/lista visual de escenas con thumbnail
- persistencia del orden
- feedback claro de escena activa

**Riesgos**

- inconsistencias entre thumbnail, orden y escena activa
- reorder que no persista correctamente

**Mitigacion**

- centralizar reorder y escena activa en ViewModel
- tests de round-trip para orden y escena activa

**Criterios de salida**

- navegar escenas es rapido y visual
- el orden persiste sin inconsistencias
- la escena activa siempre coincide con el preview mostrado

### Fase 3: Export avanzado

**Objetivo de producto**

Dar mas control de salida sin volver complejo el flujo simple actual.

**Exito esperado para el usuario**

Quien quiera exportar rapido sigue haciendolo en pocos pasos; quien necesite mas control encuentra opciones avanzadas sin romper presets existentes.

**Mejoras visibles para el usuario**

- override de resolucion
- loop GIF configurable
- bitrate opcional

**Alcance minimo seguro**

- mantener presets actuales como camino por defecto
- abrir opciones avanzadas solo cuando realmente agregan valor

**Riesgos**

- combinaciones invalidas por formato
- complejidad innecesaria en el dialogo

**Mitigacion**

- validacion fuerte de requests
- mantener presets simples como default
- mostrar controles avanzados de forma progresiva

**Criterios de salida**

- export avanzado es opcional
- presets actuales siguen siendo el camino simple
- export no gana regresiones de compatibilidad

### Fase 4: Capas avanzadas

**Objetivo de producto**

Subir la potencia artistica del app sin romper compositor, previews ni export.

**Exito esperado para el usuario**

El usuario debe sentir que gana capacidad compositiva real, no solo mas controles tecnicos.

**Mejoras visibles para el usuario**

- primeros blend modes seguros
- evaluacion separada de grupos de capas

**Alcance minimo seguro**

- introducir primero `normal`, `multiply`, `screen`, `add`
- dejar grupos de capas como subfase posterior dentro de la misma linea

**Riesgos**

- divergencia entre editor y export
- onion skin o previews inconsistentes

**Mitigacion**

- tocar primero solo el compositor principal
- tests de render determinista y export

**Criterios de salida**

- mezcla consistente en editor, previews y export
- los modos iniciales son fiables antes de abrir grupos de capas

## 7) No abrir todavia

Para no dispersar el foco, estas lineas no deberian abrirse antes de cerrar las 4 fases principales:

- onboarding completo o tutorial largo
- grandes refactors de arquitectura sin impacto visible inmediato
- features experimentales de pintura avanzada o motor pictorico nuevo
- automatizaciones complejas
- sistema grande de preferencias globales si no destraba una fase prioritaria

## 8) Siguiente iniciativa real

La siguiente iniciativa con mejor relacion impacto/riesgo es **Fase 1: Brush Library Pro**.

Es donde hoy existe mas infraestructura ya hecha y donde todavia se nota mas la distancia entre lo funcional y lo profesional.

## 9) Historial del roadmap

- 2026-03-16: roadmap inicial centrado en escenas, seleccion multiple y presets basicos.
- 2026-03-28: roadmap rehecho con enfoque de producto, horizonte 6-8 semanas y prioridades reordenadas hacia polish visible y UX profesional.
