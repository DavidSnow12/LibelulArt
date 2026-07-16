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

## Test Suites

| Command | Description | Scope |
|---------|-------------|-------|
| `./gradlew qaSmoke` | Fast JVM regression | Compile + 259 unit tests |
| `./gradlew qaDeep` | Deep regression + coverage | qaSmoke + JaCoCo report + coverage gates |
| `./gradlew qaUi` | Instrumented UI tests | Connected device required |
| `./gradlew qaUiExport` | Export E2E tests | PNG/GIF/MP4/Alpha pipeline |
| `./gradlew qaUiStress` | Stress UI tests | High-load editor session |

**Coverage gates** (enforced by `qaDeep`):
- `data.brush` ≥ 85% | `data.project` ≥ 85% | `model` ≥ 85%
- `viewmodel` ≥ 45% | `timeline` ≥ 60% | `export` ≥ 35%

**Test count**: 259 JVM unit tests (Robolectric @Config sdk=34) + instrumented E2E suite.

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

El roadmap completo está en [`docs/roadmap-mejoras.md`](docs/roadmap-mejoras.md) con 21 fases detalladas.

**Progreso actual:**
- Fases 1-6: ✅ Completadas (coordinadores, storyboard, blend modes, timeline, export, packaging)
- Fase 8/8b/8c: ✅ Completadas (audio import, scrub, TimelineBlock nativo)
- Fase 15: ✅ Autosave inteligente
- Fase 18: ✅ 19/20 bug fixes críticos
- Fase 19: ✅ 14/16 refactorización arquitectónica
- Fase 20: ✅ 9/10 UI/UX/accesibilidad/i18n
- Fase 21: 🔄 6/15 tests/CI/CD/calidad (en progreso)

## Licencia

Este proyecto está bajo la licencia MIT — ver [`LICENSE`](LICENSE).
