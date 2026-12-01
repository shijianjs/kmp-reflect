package io.github.shijianjs.kmp.reflect.demo

import io.github.shijianjs.kmp.reflect.KmpReflectModule

// Counterpart of the mingw actual: the Linux host builds `linuxX64`, and the generated object lives
// in that target's source set only.
internal actual fun demoModule(): KmpReflectModule = DemoReflection
