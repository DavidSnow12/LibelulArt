# Contributing to LibelulArt

## Build & Test

```bash
# Quick smoke (compile + JVM unit tests)
./gradlew qaSmoke

# Deep suite (smoke + JaCoCo coverage)
./gradlew qaDeep

# Instrumented UI tests (requires connected device/emulator)
./gradlew qaUi

# Export-specific instrumented tests
./gradlew qaUiExport

# Stress tests
./gradlew qaUiStress
```

## Code Style

- Kotlin 2.x, JDK 17 target.
- Follow existing naming conventions: `camelCase` for functions/variables, `PascalCase` for classes.
- Keep functions small (< 80 lines). Extract God methods into named helpers.
- Add `// 19.x` style comments when refactoring per roadmap sub-point.
- No new Gradle dependencies without explicit approval.

## Testing

- Every new feature or bug fix must include JVM unit tests.
- Use Robolectric `@Config(sdk = 34)` for Android framework APIs.
- Avoid `Thread.sleep()` in tests — use `IdlingResource` or polling.
- Instrumented tests go in `app/src/androidTest/`.
- Run `./gradlew qaSmoke` before pushing — it must be green.

## Pull Requests

1. Create a feature branch from `main`.
2. Keep commits focused — one logical change per commit.
3. Run `./gradlew qaSmoke` and ensure it passes.
4. Write a clear commit message following the existing style.
5. Link the PR to any relevant roadmap sub-point (e.g., "Fase 21.6").
