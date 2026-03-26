# LibelulArt

LibelulArt es una aplicacion de animacion 2D para Android pensada para artistas, estudiantes y equipos pequenos que quieren dibujar, organizar escenas y exportar animaciones desde una interfaz tactil.

El proyecto esta construido con Kotlin + Jetpack Compose y actualmente vive como una app Android con enfoque en edicion en horizontal, timeline visual, guardado local y exportacion a varios formatos.

## Estado del proyecto

- Plataforma actual: Android
- Lenguaje principal: Kotlin
- UI: Jetpack Compose
- Namespace / applicationId: `com.animation.libelulart`
- Min SDK: 31
- Target SDK: 36
- Version actual: `1.0`

## Funciones actuales

- Lienzo de dibujo con herramientas de ilustracion y trabajo por capas.
- Timeline visual para organizar bloques, duraciones y flujo de animacion.
- Soporte para multiples escenas dentro de un mismo proyecto.
- Onion skin para facilitar animacion cuadro por cuadro.
- Presets de pincel con almacenamiento local.
- Texturas de pincel incluidas en `app/src/main/assets/brushes/`.
- Guardado y carga de proyectos locales con miniaturas.
- Exportacion en GIF, MP4 y secuencia PNG.
- Ruta experimental para exportacion de video con alpha cuando el dispositivo lo soporta.
- Suite de pruebas unitarias e instrumentadas, mas workflow de CI en GitHub Actions.

## Stack tecnico

- Kotlin `2.2.10`
- Android Gradle Plugin `9.1.0`
- Gradle Wrapper `9.3.1`
- Compose BOM `2024.09.00`
- Material 3
- Robolectric + JUnit + AndroidX Test
- JaCoCo para reportes y verificacion minima de cobertura

## Requisitos para abrir el proyecto

- Android Studio reciente con soporte para AGP 9.x
- JDK 17
- Android SDK Platform 36
- Un emulador o dispositivo Android si quieres correr pruebas instrumentadas

## Como ejecutar el proyecto

Clona el repositorio:

```bash
git clone https://github.com/DavidSnow12/LibelulArt.git
cd LibelulArt
```

Abre la carpeta en Android Studio y espera a que Gradle sincronice el proyecto.

Si prefieres usar terminal:

```bash
./gradlew assembleDebug
```

En Windows:

```powershell
.\gradlew.bat assembleDebug
```

## Comandos utiles

Compilacion debug:

```bash
./gradlew assembleDebug
```

Suite rapida de regresion:

```bash
./gradlew qaSmoke
```

Suite profunda con cobertura:

```bash
./gradlew qaDeep
```

Suite UI instrumentada:

```bash
./gradlew qaUi
```

Suite Android de exportacion:

```bash
./gradlew qaUiExport
```

Suite Android de estres:

```bash
./gradlew qaUiStress
```

## Integracion continua

El repositorio incluye el workflow `.github/workflows/android-ci.yml`, que ejecuta:

- `qaSmoke`
- `qaDeep`
- `qaUi` en emulador Android
- `qaUiExport` en ejecuciones manuales o programadas con matrix `phone/tablet`
- `qaUiStress` en ejecuciones manuales o programadas con matrix `phone/tablet`
- subida del reporte JaCoCo como artefacto
- subida de reportes de pruebas instrumentadas para diagnostico cuando fallan
- gates JaCoCo mas estrictos para `data.brush`, `data.project`, `model`, `viewmodel`, `timeline` y `export`

## Estructura del repositorio

- `app/`: modulo principal Android
- `app/src/main/java/com/animation/libelulart/`: codigo fuente de la app
- `app/src/test/`: pruebas JVM
- `app/src/androidTest/`: pruebas instrumentadas
- `docs/`: notas y roadmap del proyecto
- `gradle/libs.versions.toml`: catalogo de versiones

## Roadmap

El roadmap actual esta en `docs/roadmap-mejoras.md`. Las prioridades mas visibles hoy son:

- fortalecer el flujo de multiples escenas
- mejorar la seleccion y edicion por rangos en timeline
- seguir ampliando presets de pincel
- sumar capas avanzadas y export avanzado sin romper estabilidad

## Notas

- El proyecto ignora archivos generados y caches locales para mantener el repositorio limpio.
- La app esta orientada a uso en horizontal (`landscape`) segun la configuracion actual del `AndroidManifest`.
- La exportacion con alpha esta marcada como experimental y depende de capacidades reales del dispositivo.

## Licencia

Por ahora este repositorio no declara una licencia publica. Si quieres abrirlo a contribuciones externas, conviene agregar un archivo `LICENSE`.
