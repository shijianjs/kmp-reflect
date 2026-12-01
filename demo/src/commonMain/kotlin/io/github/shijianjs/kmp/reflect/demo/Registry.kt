package io.github.shijianjs.kmp.reflect.demo

import io.github.shijianjs.kmp.reflect.KmpReflectModule

/**
 * The generated module object for the demo.
 *
 * KSP writes `DemoReflection` into each target's own source set, never into `commonMain`, so
 * `commonTest` cannot name it: Gradle compiles the test source against its own target's main output
 * and is happy, while the IDE resolves `commonTest` against the common view, sees no
 * `DemoReflection` there, and flags it unresolved.
 *
 * The `expect` keeps the shared sources platform-agnostic: only the `actual`s name the generated
 * object, and those live in source sets the IDE resolves against the generated output.
 */
internal expect fun demoModule(): KmpReflectModule
