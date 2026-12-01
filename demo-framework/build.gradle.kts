import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    kotlin("multiplatform")
}

description = "The framework half of the demo: opt-in markers, HTTP annotations and the Feign-style client, with no business code."

// What a library author would publish: the markers applications opt in with and the transport that
// turns an interface into HTTP calls. Deliberately free of business types, so `demo-app` is the only
// module that has to run KSP.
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

    // `demo`/`demo-app` declare one native target per host, so this module covers exactly that one.
    when {
        HostManager.hostIsMingw -> mingwX64()
        HostManager.hostIsLinux -> linuxX64()
        HostManager.hostIsMac -> macosArm64()
    }

    sourceSets {
        commonMain.dependencies {
            // `@KmpReflect` for the markers, `KmpInvocationHandler` / `KmpProxy` for the client: both
            // appear in this module's public API.
            api(project(":kmp-reflect-core"))
            // `FeignClient` takes an `HttpClient`, so the HTTP stack is part of the surface too.
            api(libs.ktor.client.core)
        }
    }
}
