import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    kotlin("multiplatform")
}

description = "Business annotations the demo opts in with: the framework side of `@KmpReflect`'s marker chain."

// A separate module on purpose. The demo's classes are annotated with a marker that lives *here*,
// which is how a consumer would use a library-provided annotation; keeping it in the same module as
// the annotated classes would hide the cross-module case behind a test that cannot fail.
kotlin {
    jvm()

    js {
        useEsModules()
        nodejs()
        binaries.library()
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    // The demo declares one native target per host, so this module has to cover exactly that one:
    // a target the consumer needs but this module does not publish cannot be resolved.
    when {
        HostManager.hostIsMingw -> mingwX64()
        HostManager.hostIsLinux -> linuxX64()
        HostManager.hostIsMac -> macosArm64()
    }

    sourceSets {
        commonMain.dependencies {
            // `@KmpReflect` has to be on the compile classpath to write the marker annotation.
            api(project(":kmp-reflect-core"))
        }
    }
}
