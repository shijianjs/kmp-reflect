---
sidebar_position: 1
---

# 从源码构建

本页面向修改 `kmp-reflect` 仓库的人。只使用这个库的话，看[用户指南](../user-guide/getting-started.md)就够了。

## 环境要求

- JDK 21 或更高；Gradle wrapper 已提交（Gradle 9.4.1）。
- Node 与 npm 由 Kotlin Gradle 插件自动下载；`kotlin.js.yarn=false` 让 npm 继续作为包管理器。
- 第一次跑浏览器测试时由 Playwright 下载 Chromium。网络慢时可以在本机设置
  `PLAYWRIGHT_DOWNLOAD_HOST` 指向镜像，不要把该设置提交进仓库。
- KSP 处理器在编译器内运行；Gradle 插件是独立的 included build
  （`gradle/kmp-reflect-gradle-plugin`），版本取自根目录的 `gradle.properties`。

## 模块

| 模块 | 作用 |
| --- | --- |
| `:kmp-reflect-core` | 运行时（`commonMain`）：元数据模型、注册表、代理与资源。发布。 |
| `:kmp-reflect-ksp` | KSP 处理器：读取带注解的源码，把元数据、代理与资源写成 Kotlin。发布。 |
| `gradle/kmp-reflect-gradle-plugin` | included build：给每个目标注册处理器并转发 `kmp.reflect.*` 选项。发布。 |
| `:demo-framework`、`:demo-app`、`:demo` | 演示模块及其测试套件。不发布。 |
| `:docs` | 本站（Kotlin/JS 配置 + Markdown）。不发布。 |

## 构建与测试

```bash
./gradlew build                          # 全量编译、detekt、宿主各目标的测试
./gradlew :demo:allTests                 # 宿主能跑的每个后端上的元数据断言
./gradlew :demo:reflectionTest           # 同一批断言，只跑 JVM
./gradlew :demo:jsBrowserDistribution    # demo 页面 bundle
./gradlew :demo:e2eTest                  # 针对该 bundle 的 Playwright 套件（Chromium）
./gradlew :docs:docusaurusBuild          # 文档站
./gradlew pagesSite                      # 文档 + demo + Dokka，合成到 build/pages
```

native 目标按构建宿主声明（Windows 用 `mingwX64`、Linux 用 `linuxX64`、macOS 用 Apple 目标），
因此 `build` 不会要求宿主编译它链接不了的可执行文件。

## 代码生成

仓库里没有提交的生成物：`kmp-reflect-ksp` 在编译期把类元数据、代理与内联资源写成普通 Kotlin 源码。
要改生成逻辑就改 `:kmp-reflect-ksp` 里的 `*Writer` 类，不要改 `build/generated` 下的文件。

## 锁文件

npm 锁文件是 `kotlin-js-store/package-lock.json`；Wasm 目标另有一份
`kotlin-js-store/wasm/package-lock.json`。刷新前先切回官方源：

```bash
$env:npm_config_registry = 'https://registry.npmjs.org/'
./gradlew --stop
./gradlew kotlinUpgradePackageLock kotlinWasmUpgradePackageLock
```

## 发布

版本号只有一处：`gradle.properties` 的 `kmp-reflect.version`；工作树带 `-SNAPSHOT`，发布工作流传
`-Pkmp.reflect.release=true` 去掉后缀。发布走 `.github/workflows/release.yml`：签名产物、为每个
Maven 坐标打一个归档，并注册到共享的 Maven Central hub（`shijianjs/maven-central-publishing`）。
Pages 站点由 `gh workflow run pages.yml` 单独部署。
