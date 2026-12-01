---
title: Platforms
sidebar_position: 6
description: Every Kotlin backend KSP can generate into, and what differs on each.
---

# Platforms

## Targets

| Target | Metadata | Invocation | Proxy | Resources | Test run |
| --- | --- | --- | --- | --- | --- |
| JVM (also Android apps) | yes | yes | yes | yes | `jvmTest` / `reflectionTest` |
| Kotlin/JS (browser, Node) | yes | yes | yes | yes | `jsNodeTest` / `jsBrowserTest` |
| Kotlin/Wasm (`wasmJs`) | yes | yes | yes | yes | `wasmJsNodeTest` |
| Kotlin/Native | yes | yes | yes | yes | `<nativeTarget>Test` |

The runtime library is `commonMain`: one `expect`/`actual` pair reports a class name, and everything the
library answers otherwise comes from generated data. **KSP generates Kotlin sources, so every backend
that KSP can feed is a backend this library works on** — the generated code is plain Kotlin, with
`kotlin.io.encoding.Base64` and ordinary calls.

The pipeline is the same for every target; only the compiler that consumes the generated file changes:

```mermaid
flowchart LR
    A["commonMain: annotated classes"] --> B["KSP processor (one task per target)"]
    B --> C["generated Kotlin: metadata, proxies, resources"]
    C --> D["JVM"]
    C --> E["JS"]
    C --> F["Wasm"]
    C --> G["Native"]
```

## Native targets are declared by host

A Kotlin/Native compilation is always built for the host that runs the build, so this repository
declares exactly one native target:

| Build host | Native target |
| --- | --- |
| Windows | `mingwX64` |
| Linux (CI) | `linuxX64` |
| macOS | `macosArm64`, `macosX64` |

That keeps `./gradlew build` honest — it never asks for an executable the host cannot link or run — and
it does not limit what gets published: a klib is produced for the declared targets, and every consumer
resolves the variant it needs. If you need iOS or Android Native klibs, publish from a host that can
build them (Apple targets need macOS); declaring a cross target you cannot link only makes your own
`build` fail.

The demo follows the same rule: its `commonTest` metadata assertions run on whichever native target the
host declared, so a Windows checkout proves Native works through `mingwX64Test`.

## Wiring KSP per target

KSP 2 has no catch-all configuration: the processor is registered per target, and KSP creates one task
per target that has it. The Gradle plugin does this for every target it finds, including the native one
the host declared, so nothing has to be repeated per platform:

```kotlin
plugins {
    id("com.google.devtools.ksp")
    id("io.github.shijianjs.kmp-reflect")
}

kmpReflect {
    registry.set("com.example.reflect:AppReflection")
}
```

Doing it by hand means one line per target — and a line that silently stops working when you add a
target later:

```kotlin
dependencies {
    kotlin.targets
        .filter { it.name != "metadata" }
        .forEach { target ->
            add("ksp${target.name.replaceFirstChar { it.uppercaseChar() }}",
                "io.github.shijianjs:kmp-reflect-ksp:<version>")
        }
}
```

The processor itself is a JVM artifact: it runs inside the compiler on the build host, whichever
backend the compilation is for. `./gradlew :your-module:dependencies --configuration kspJs` shows what
each target resolved; test compilations (`ksp<Test>`) deliberately get no processor, since the metadata
is generated from the main source set.

## What differs per backend

Class **identity** works everywhere. Names do not:

| Backend | `KClass` name available | Consequence |
| --- | --- | --- |
| JVM | qualified name | name comparisons are exact |
| Kotlin/Native | simple name only | name comparisons fall back to the simple name, so two classes sharing one can collide; use the string overloads for exactness |
| Kotlin/JS, Kotlin/Wasm | none | only identity can be compared |

The metadata itself always carries the fully qualified name, so `KmpClasses.byName("com.example.Person")`
answers identically everywhere. The reified lookups — `of<T>()`, `annotatedWith<A>()`,
`implementing(K::class)` — compare the runtime class first and the platform name second, so they answer
on every backend; what differs is the cost. With no name to index by, `of(KClass)` on Kotlin/JS and
Kotlin/Wasm builds every registered class's metadata before it can compare. Nothing asks a `KClass` for
its name, so start from a string (`byName`, `annotatedWith(name)`, `implementing(name)`) whenever you
have one.

## Building this repository

```bash
# metadata for the host's targets, plus the reflection assertions on each of them
./gradlew :demo:allTests

# the browser bundle, then the Playwright suite that drives it
./gradlew :demo:jsBrowserDistribution :demo:e2eTest

# documentation site and API reference
./gradlew :docs:docusaurusBuild :kmp-reflect-core:dokkaHtml

# everything, into build/pages: docs at the root, demo at /demo, API at /api
./gradlew pagesSite
```

`pagesSite` is what the Pages workflow publishes. Per-target test tasks are the usual KMP names:
`jvmTest`, `jsNodeTest`, `jsBrowserTest`, `wasmJsNodeTest`, `mingwX64Test`, `linuxX64Test`.

The wasm target declares no linked binary, so building this repository never downloads binaryen (
a separate ~20 MB tool that Gradle fetches from GitHub releases the first time a wasm binary is optimized).
