---
sidebar_position: 1
title: Building from source
---

# Building from source

This page is for people changing the `kmp-reflect` repository. If you only consume the library, the
[User guide](../user-guide/getting-started.md) has everything you need.

## Requirements

- JDK 21 or newer; the Gradle wrapper is checked in (Gradle 9.4.1).
- Node/npm are downloaded by the Kotlin Gradle plugin; `kotlin.js.yarn=false` keeps npm as the package
  manager.
- Chromium is downloaded by Playwright the first time browser tests run. On a slow network, point
  `PLAYWRIGHT_DOWNLOAD_HOST` at a mirror locally; never commit that setting.
- The KSP processor runs inside the compiler, and the Gradle plugin is an included build
  (`gradle/kmp-reflect-gradle-plugin`) that takes its version from the root `gradle.properties`.

## Modules

| Module | Role |
| --- | --- |
| `:kmp-reflect-core` | Runtime (`commonMain`): metadata model, registry, proxies, resources. Published. |
| `:kmp-reflect-ksp` | KSP processor: reads annotated sources and writes metadata, proxies and resources as Kotlin. Published. |
| `gradle/kmp-reflect-gradle-plugin` | Included build: registers the processor on every target and forwards `kmp.reflect.*` options. Published. |
| `:demo-framework`, `:demo-app`, `:demo` | Demo modules and their test suites. Not published. |
| `:docs` | This Docusaurus site (Kotlin/JS + Markdown). Not published. |

## Build and test

```bash
./gradlew build                          # compile everything, detekt, tests on the host's targets
./gradlew :demo:allTests                 # metadata assertions on every backend this host can run
./gradlew :demo:reflectionTest           # the same assertions, JVM only
./gradlew :demo:jsBrowserDistribution    # the demo page bundle
./gradlew :demo:e2eTest                  # Playwright suite over that bundle (Chromium)
./gradlew :docs:docusaurusBuild          # the documentation site
./gradlew pagesSite                      # docs + demo + Dokka assembled into build/pages
```

Native targets are declared per build host (`mingwX64` on Windows, `linuxX64` on Linux, the Apple
targets on macOS), so `build` never asks the host to link an executable it cannot.

## Code generation

There is no committed generated code: `kmp-reflect-ksp` writes class metadata, proxies and inlined
resources as ordinary Kotlin sources during compilation. Change the generators in the `*Writer`
classes of `:kmp-reflect-ksp`, never a file under `build/generated`.

## Lock files

The npm lock is `kotlin-js-store/package-lock.json`; the Wasm target keeps its own copy in
`kotlin-js-store/wasm/package-lock.json`. Refresh them against the official registry:

```bash
$env:npm_config_registry = 'https://registry.npmjs.org/'
./gradlew --stop
./gradlew kotlinUpgradePackageLock kotlinWasmUpgradePackageLock
```

## Releasing

The single version lives in `gradle.properties` (`kmp-reflect.version`); working trees append
`-SNAPSHOT`, and the release workflow passes `-Pkmp.reflect.release=true` to drop it. Releases run
through `.github/workflows/release.yml`, which signs the artifacts, packages one archive per Maven
coordinate and registers them with the shared Maven Central hub (`shijianjs/maven-central-publishing`).
The Pages site is deployed separately with `gh workflow run pages.yml`.
