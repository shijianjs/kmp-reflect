package io.github.shijianjs.kmp.reflect.demo

import io.github.shijianjs.kmp.reflect.KmpReflectModule

// The generated `DemoReflection` lives in this target's own source set, so the `actual` has to sit
// here too: `nativeMain` is compiled before the target sets and cannot see it.
internal actual fun demoModule(): KmpReflectModule = DemoReflection
