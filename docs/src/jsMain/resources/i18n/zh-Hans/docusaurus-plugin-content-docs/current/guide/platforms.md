---
title: 平台
sidebar_position: 6
description: KSP 能生成代码的每个 Kotlin 后端，以及各后端之间的差异。
---

# 平台

## 目标

| 目标 | 元数据 | 调用 | 代理 | 资源 | 测试任务 |
| --- | --- | --- | --- | --- | --- |
| JVM（Android 应用同样可用） | 支持 | 支持 | 支持 | 支持 | `jvmTest` / `reflectionTest` |
| Kotlin/JS（浏览器、Node） | 支持 | 支持 | 支持 | 支持 | `jsNodeTest` / `jsBrowserTest` |
| Kotlin/Wasm（`wasmJs`） | 支持 | 支持 | 支持 | 支持 | `wasmJsNodeTest` |
| Kotlin/Native | 支持 | 支持 | 支持 | 支持 | `<nativeTarget>Test` |

运行库只有 `commonMain`：一处 `expect`/`actual` 负责报告类名，其余答案全部来自生成数据。
**KSP 生成的是 Kotlin 源码，所以 KSP 能喂进去的每个后端，本库都成立** —— 生成的代码是普通 Kotlin，
只用到 `kotlin.io.encoding.Base64` 与普通调用。

每个目标走同一条流水线，变的只是消费生成文件的编译器：

```mermaid
flowchart LR
    A["commonMain：带注解的类"] --> B["KSP 处理器（每个目标一个任务）"]
    B --> C["生成的 Kotlin：元数据、代理、资源"]
    C --> D["JVM"]
    C --> E["JS"]
    C --> F["Wasm"]
    C --> G["Native"]
```

## Native 目标按宿主声明

Kotlin/Native 的 compilation 永远是为「跑构建的这台机器」构建的，因此本仓库只声明一个 native 目标：

| 构建宿主 | native 目标 |
| --- | --- |
| Windows | `mingwX64` |
| Linux（CI） | `linuxX64` |
| macOS | `macosArm64`、`macosX64` |

这样 `./gradlew build` 永远是诚实的 —— 不会要求宿主编译或运行它做不到的可执行文件；而这并不限制
发布内容：声明的目标各自产出 klib，消费方按需解析变体。如果确实需要 iOS / Android Native 的 klib，
从能构建它们的宿主发布（Apple 目标需要 macOS）；声明一个自己链接不了的交叉目标，只会让自己这边
`build` 失败。

demo 用同一条规则：`commonTest` 里的元数据断言在宿主声明的那个 native 目标上运行，于是 Windows
工作树通过 `mingwX64Test` 就能证明 Native 可用。

## 按目标接入 KSP

KSP 2 没有 catch-all 配置：处理器按目标注册，KSP 为每个配了处理器的目标各建一个任务。Gradle 插件会
替每个目标（含宿主声明的那个 native 目标）做这件事，不用按平台重复写：

```kotlin
plugins {
    id("com.google.devtools.ksp")
    id("io.github.shijianjs.kmp-reflect")
}

kmpReflect {
    registry.set("com.example.reflect:AppReflection")
}
```

手写就是每个目标一行——而且以后新增目标时会悄悄漏掉：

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

处理器本身是纯 JVM 产物：无论 compilation 面向哪个后端，它都在构建宿主的编译器进程里运行。
`./gradlew :your-module:dependencies --configuration kspJs` 能看到各目标实际解析到什么；测试编译
（`ksp<Test>`）故意不配处理器，元数据只从主源码集生成。

## 各后端的差异

类的**身份**在所有后端都可用，名字则不然：

| 后端 | 可用的 `KClass` 名字 | 影响 |
| --- | --- | --- |
| JVM | 全限定名 | 按名字比较是精确的 |
| Kotlin/Native | 只有简单名 | 名字比较退化为简单名，同名的两个类可能撞上；需要精确时改用字符串重载 |
| Kotlin/JS、Kotlin/Wasm | 没有 | 只能比较身份 |

元数据里始终带全限定名，所以 `KmpClasses.byName("com.example.Person")` 在所有平台结果一致。reified 查找
（`of<T>()`、`annotatedWith<A>()`、`implementing(K::class)`）先比运行时类、再比平台给的名字，所以四个后端
都能答；差别只在代价。没有名字可索引时，Kotlin/JS 与 Kotlin/Wasm 上的 `of(KClass)` 要先把所有已注册类的
元数据建出来才能比较。没有任何地方会向 `KClass` 要名字——手上有名字就直接用字符串重载（`byName`、
`annotatedWith(name)`、`implementing(name)`）。

## 构建本仓库

```bash
# 宿主所有目标的元数据，以及每个目标上的反射断言
./gradlew :demo:allTests

# 浏览器 bundle，以及驱动它的 Playwright 套件
./gradlew :demo:jsBrowserDistribution :demo:e2eTest

# 文档站与 API 文档
./gradlew :docs:docusaurusBuild :kmp-reflect-core:dokkaHtml

# 全部合成到 build/pages：文档在根，demo 在 /demo，API 在 /api
./gradlew pagesSite
```

Pages 工作流发布的就是 `pagesSite` 的产物。各目标的测试任务就是 KMP 的常规名字：`jvmTest`、
`jsNodeTest`、`jsBrowserTest`、`wasmJsNodeTest`、`mingwX64Test`、`linuxX64Test`。

Wasm 目标不声明链接产物，所以构建本仓库不会下载 binaryen（一个约 20 MB 的独立工具，Gradle 只在
第一次优化 wasm 二进制时从 GitHub releases 拉它）。
