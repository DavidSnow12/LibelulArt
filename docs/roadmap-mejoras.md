# LibelulArt - Roadmap de mejoras seguras

> Objetivo: priorizar las siguientes mejoras de la app sin romper las funciones ya estables.
> Fecha: 2026-03-16

## Principios para no romper lo actual

- Cambiar una sola area grande por fase.
- Mantener compatibilidad con proyectos guardados anteriores.
- Evitar refactors globales si no desbloquean una mejora concreta.
- Separar primero modelo/logica, luego UI.
- Agregar tests en cada fase sobre la parte tocada.
- Mantener rutas actuales como fallback mientras la nueva UI madura.

## Orden recomendado

1. Multiples escenas.
2. Seleccion multiple y edicion por rangos en timeline.
3. Presets de pincel.

## Fase 1: Multiples escenas

### Objetivo

Permitir que el proyecto tenga varias escenas editables desde la UI sin romper el flujo actual de una sola escena.

### Alcance minimo seguro

- Agregar `currentSceneIndex` o `currentSceneId` al `AnimationViewModel`.
- Reemplazar accesos rigidos a `project.scenes.first()` por accesos a la escena activa.
- Mantener como fallback la primera escena si no hay seleccion valida.
- Crear UI minima para:
  - listar escenas
  - crear escena
  - renombrar escena
  - duplicar escena
  - borrar escena
  - cambiar de escena

### Por que empezar aqui

- El modelo ya soporta `scenes`.
- Hoy la app ya guarda/carga escenas, pero no las expone bien.
- Desbloquea proyectos mas grandes sin tocar el motor de dibujo.

### Riesgos

- Que timeline, onion skin o playback sigan leyendo siempre la primera escena.
- Que al borrar una escena quede un indice invalido.
- Que previews/export sigan saliendo de la escena incorrecta.

### Mitigacion

- Centralizar acceso a escena activa en un solo helper.
- Prohibir escenas vacias: siempre debe existir al menos una.
- Agregar tests de `load/save/switch/delete scene`.

### Criterios de salida

- Cambiar de escena actualiza canvas, timeline, capas y playback.
- Guardar/cargar conserva todas las escenas.
- Exportar usa la escena activa.
- Los proyectos viejos siguen abriendo bien.

## Fase 2: Seleccion multiple y edicion por rangos en timeline

### Objetivo

Poder seleccionar varios bloques y aplicar acciones de timeline de forma segura.

### Alcance minimo seguro

- Agregar estado de seleccion multiple en `AnimationViewModel`.
- Soportar:
  - seleccionar bloque individual
  - agregar/quitar bloques a la seleccion
  - limpiar seleccion
  - borrar seleccion
  - duplicar seleccion
  - mover seleccion manteniendo offsets relativos
- UI minima:
  - modo seleccion
  - estados visuales de seleccion
  - acciones basicas en menu contextual

### Segunda iteracion de esta fase

- Seleccion por rango horizontal.
- Edicion por rango de duracion.
- Markers o etiquetas en timeline.

### Riesgos

- Colisiones entre drag individual y drag multiple.
- Superposiciones no deseadas en carriles.
- Que scrubbing/playhead interfiera con el modo seleccion.

### Mitigacion

- Introducir `selection mode` explicito.
- Reusar el motor actual de layout para validar destinos antes de confirmar cambios.
- Desactivar operaciones ambiguas mientras haya resize o drag activo.

### Criterios de salida

- Seleccionar varios bloques no rompe el drag actual de un bloque.
- Duplicar y mover seleccion conserva duraciones y carriles.
- Autosave y carga restauran el timeline correctamente.

## Fase 3: Presets de pincel

### Objetivo

Guardar y reutilizar configuraciones de pincel sin tocar el motor de dibujo base.

### Alcance minimo seguro

- Crear modelo `BrushPreset`.
- Guardar presets en persistencia local separada del proyecto.
- Soportar:
  - crear preset desde configuracion actual
  - aplicar preset
  - renombrar preset
  - borrar preset
- UI minima en el panel de brush/pen.

### Riesgos

- Mezclar estado temporal del pincel con presets persistidos.
- Aplicar un preset y sobrescribir settings sin refrescar el canvas.

### Mitigacion

- Tratar el preset como snapshot de `BrushSettings`.
- Aplicar siempre presets via `AnimationViewModel`.
- Testear round-trip: guardar preset, recargar, aplicar, verificar.

### Criterios de salida

- Los presets sobreviven reinicios.
- Aplicar preset actualiza sliders, forma, presion y herramienta.
- Los proyectos siguen guardando el brush actual como hasta ahora.

## Fase 4: Capas avanzadas

### Objetivo

Subir la potencia de composicion sin romper capas actuales.

### Alcance minimo seguro

- Modos de mezcla basicos primero:
  - normal
  - multiply
  - screen
  - add
- Luego grupos de capas.

### Nota

Esta fase conviene despues de escenas/timeline/presets, porque toca composicion, render y export.

## Fase 5: Export avanzado

### Objetivo

Agregar mas control de salida sin comprometer las rutas estables actuales.

### Alcance minimo seguro

- Override de resolucion de export.
- Loop count para GIF.
- Bitrate manual opcional en MP4.
- Mantener presets actuales como opcion por defecto.

## Fase 6: QA y proteccion de regresiones

### Objetivo

Convertir las mejoras anteriores en una base mas segura para seguir creciendo.

### Tests minimos recomendados

- Persistencia:
  - proyecto con varias escenas
  - cambio de escena activa
  - timeline con bloques en varios carriles
- Timeline:
  - mover bloque
  - resize
  - seleccion multiple
- Export:
  - escena activa correcta
  - rango correcto
  - nombres y destinos correctos
- Brush presets:
  - guardar/aplicar/eliminar

## Plan de entrega recomendado

### Entrega 1

- Multiples escenas con UI minima.
- Tests de persistencia.

### Entrega 2

- Seleccion multiple basica.
- Duplicar / borrar / mover seleccion.
- Tests de timeline.

### Entrega 3

- Presets de pincel.
- Tests de persistencia de presets.

### Entrega 4

- Modos de mezcla basicos.
- Export avanzado.

## Recomendacion practica

Si quieres avanzar sin riesgo, el mejor siguiente desarrollo real es:

1. activar escena actual en `ViewModel`
2. adaptar timeline/canvas/export a escena activa
3. agregar selector simple de escenas en UI

Ese cambio da mucho valor y aprovecha una capacidad que ya esta en el modelo, asi que es la mejora con mejor relacion impacto/riesgo.
