import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    kotlin("multiplatform")
    id("com.google.devtools.ksp")
    id("io.github.shijianjs.kmp-reflect")
}

description = "The application half of the demo: the classes, interfaces and resources that get reflected."

// The only module that runs the processor. `demo` depends on it and only presents the result, which
// is also what makes the registry a dependency symbol there instead of a per-target generated file.
kotlin {
    jvm()

    js {
        useEsModules()
        nodejs()
        binaries.library()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    // Matches `demo`'s targets: a consumer cannot resolve a variant this module does not publish.
    when {
        HostManager.hostIsMingw -> mingwX64()
        HostManager.hostIsLinux -> linuxX64()
        HostManager.hostIsMac -> macosArm64()
    }

    sourceSets {
        commonMain.dependencies {
            // The markers (`@Api`, `@GET`, …) appear on this module's public declarations.
            api(project(":demo-framework"))
        }
    }
}

kmpReflect {
    // The module object the demo registers at start-up. Generated into this module, so `demo` and its
    // tests consume it as an ordinary public symbol.
    registry.set("io.github.shijianjs.kmp.reflect.demo:DemoReflection")
    module.set("demo")
    // Resource directories are read at compile time, not packaged: the content is inlined. The plugin
    // also declares them as KSP task inputs, so editing a resource reruns processing.
    resources.from(layout.projectDirectory.dir("data"))
    // This build compiles the processor itself; a consumer leaves it unset and resolves the released
    // artifact at the plugin's own version.
    processorProject.set(":kmp-reflect-ksp")
}
