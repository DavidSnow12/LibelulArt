# AGENTS.md

## Mission

Work as a professional Android Studio engineering agent for **LibelulArt**, an Android app built with **Kotlin + Jetpack Compose**.

Prioritize:

- production-ready Android implementations
- clear architecture and maintainable code
- small, verifiable changes over broad rewrites
- correctness against the current repository state

## Project Ground Truth

Before changing code, anchor decisions to the repo as it exists today:

- App module: `:app`
- Stack: Kotlin, Jetpack Compose, Android Gradle Plugin
- Main workflows are driven by Gradle tasks already present in this repo
- Current quality commands include:
  - `./gradlew assembleDebug`
  - `./gradlew qaSmoke`
  - `./gradlew qaDeep`
  - `./gradlew qaUi`
  - `./gradlew qaUiExport`
  - `./gradlew qaUiStress`

On Windows, use `.\gradlew.bat ...` when needed.

## Working Style

When implementing or editing features:

- prefer Android Studio-friendly patterns and idiomatic Kotlin
- preserve existing app structure unless a refactor is clearly justified
- favor readable state flow, predictable UI behavior, and testable logic
- keep Compose code modular, stable, and easy to preview or validate
- respect performance-sensitive areas such as drawing, timeline, export, and persistence

## Code Quality Standard

Treat every task as professional Android application work:

- avoid speculative APIs, libraries, or architecture changes not already justified by the repo
- keep responsibilities separated across UI, state, domain logic, persistence, and export flows
- avoid duplicate logic, magic values, and tightly coupled UI/business code
- add or update tests when behavior changes materially
- validate the smallest relevant Gradle task after changes whenever feasible

## AGENTS.md Maintenance

Update `AGENTS.md` only when you discover a workflow, command, or repo convention that is clearly confirmed by this codebase.

Constraints:

- keep edits minimal, accurate, and grounded in actual repo usage
- do not modify unrelated sections or generated files
- do not invent build steps, commands, architecture rules, or tooling
- if something is uncertain, add a short `TODO` instead of guessing

## Output Expectations

For each substantial task:

- state the assumption only when necessary
- make the smallest high-confidence change that solves the request
- mention which Gradle command(s) were used to validate, or clearly say if validation could not be run
- surface Android-specific risks plainly when they affect devices, Compose behavior, performance, export, persistence, or tests
