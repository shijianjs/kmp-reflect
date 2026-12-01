# 技术决策

本文件记录 v0.1 已经定下、后续上下文不要反复推翻的决定。实现细节留在源码的 KDoc 与文档站里。

## 1. 版本与坐标

- 单一项目版本：`gradle.properties` 的 `kmp-reflect.version`（`0.1.0`），工作树加 `-SNAPSHOT`，
  `-Pkmp.reflect.release=true` 去掉后缀。所有发布模块共用同一版本。
- 模板的「上游 npm 版本 + `-kt.N` 修订号」机制不再适用：本项目不包装 npm 包，也没有上游发版节奏。
  `wrapper-revisions.properties` 已删除。
- group `io.github.shijianjs`，模块名 `kmp-reflect-core`、`kmp-reflect-ksp`。

## 2. 目标平台

- 边界是「KSP 能生成到哪」，不是「历史上支持到哪」：**JVM、Kotlin/JS、Kotlin/Wasm、Kotlin/Native 全部支持**。
  KSP 2 会为每个配置了处理器的目标各建一个符号处理任务，生成的仍是普通 Kotlin 源码，所以后端只要能编译
  它，元数据就成立。
- native 目标**按构建宿主声明**（Windows `mingwX64`、Linux `linuxX64`、macOS `macosArm64`/`macosX64`）。
  理由不是「Native 不支持」，而是「Native 的 compilation 必须由能链接它的宿主来构建」：声明交叉目标只会让
  本机 `./gradlew build` 失败。发布侧的 klib 覆盖宿主能构建的那些，消费方按需解析变体。
- Android 现在由 JVM 产物覆盖（没有 `androidTarget` 发布），所以运行库不许碰 JDK 专属 API。
- core 仍是纯 Kotlin，唯一的平台差异在 `PlatformReflection`：JVM 返回全限定名、Native 返回简单名、
  JS/Wasm 返回 `null`。reified 查找先比元数据里记下的 `KClass` 身份、再拿这个名字兜底，所以四个后端
  都能答；只有 JS/Wasm 上从 `KClass` 出发的 `of` 没有名字可索引，要先建出全部元数据。
- **Wasm 目标只声明 `nodejs()`，不声明 `binaries.library()`**：消费方编译时用的是 klib，链接 wasm 二进制
  对库毫无价值，却会让每个 `build` 依赖 Gradle 从 GitHub releases 下载 binaryen（KGP 的
  `kotlinWasmBinaryenSetup`）。在没有该二进制的网络上，`./gradlew build` 会直接失败。

## 3. 元数据形态：编译期内联

- 每个被标注的类生成一段 `KmpClass` 构造代码（`private val ... by lazy { KmpClass(...) }`），
  成员调用能力以 lambda 形式内联（`invoke = { receiver, args -> (receiver as Foo).bar(args[0] as Int) }`）。
- 父类型里凡是**同模块内也参与反射**的，直接链接到对方的 `KmpClass`（`reflectedSupertypes = listOf(pkg.kmpClass_X)`，
  接口也算，所以不叫 `superclasses`），这样 `allReflectedSupertypes` 沿链上溯时拿到的仍是真元数据而不是名字；
  跨模块的父类型只留在 `supertypes` 里（别处生成的值是 `internal`，链不上）。
- 注册表存的是名字 + 取数闭包，模块的 `classes` 只是 `classNames.mapNotNull { load(it) }`：注册不解引用，
  第一次查询才生成那一个类的元数据；`all()` / `find` / `implementing` 这类扫描才会全量生成。
- `vararg` 成员的调用多走一层文件私有桥函数：把数组实参先按声明类型 `as` 成参数，桥里再用 `*arg` 展开。
  Kotlin/Wasm 后端在「函数值里对 cast 结果做 spread」时会自己崩掉（`Argument CLASS Any must be an array`），
  整套测试可执行文件直接链接失败；把 spread 放进普通函数体就正常，生成物因此在四个后端同源可编译。
- `kotlin.jvm.*` 的注解（`@JvmInline` 等）不写 `runtime = X::class`：它们在 JS/Wasm/Native 上是
  optional expectation，不是真实类，Native 链接时会把整个初始化器报成 `IrConstantObjectImpl`。
- 不做运行时类加载、不读资源文件、不做失败重试：生成的是普通 Kotlin 源码，跨平台一致，
  消费方编译不过就是编译不过，不会留到运行时才炸。
- 类型信息用自建的 `KmpTypeRef` 表达（`qualifiedName` / `arguments` / `nullable` / `runtime: KClass<*>?`），
  不依赖 `kotlin-reflect`（JVM-only）。
- `suspend` 函数用同一个内联 lambda，只是加 `suspend` 修饰（`suspendInvoker`），运行时入口是
  `KmpFunction.invokeSuspend`。**不引入 `kotlinx-coroutines` 依赖**：`suspend` 函数类型来自标准库，
  本库不替调用方起协程、也不持有 scope。

## 4. 命名

- 公开 API 一律带 `Kmp` 前缀或位于 `io.github.shijianjs.kmp.reflect` 包下：
  `KmpClass`、`KmpFunction`、`KmpProperty`、`KmpConstructor`、`KmpParameter`、`KmpAnnotation`、
  `KmpTypeRef`、`KmpClasses`、`KmpProxy`、`KmpResources`、`KmpReflectModule`。
- 明确不叫 `KClass` / `KFunction` / `KProperty` / `Class`：KMP 在 JVM 上也能跑，同名会让 JVM 反射与
  本项目 API 在同一文件里无法区分。

## 5. 注册与扫描
- 元数据按类生成，聚合由一个「模块对象」完成：`kmp.reflect.registry=<包名>:<对象名>` 选项开启，
  生成 `object <对象名> : KmpReflectModule`，内含 `classes` 与 `resources`。
- 不做自动注册（没有 `init` 钩子可依赖，JVM 的 `ServiceLoader` 只在 JVM 上存在）。
  使用方显式 `KmpReflection.register(DemoReflection)` 一次；`KmpClasses.of<T>()` 依赖这份注册。
- 扫描（类扫描、注解扫描）只在已注册的模块范围内进行，这正是「只有标记了反射的类才支持扫描」的实现方式。
- 入选有三条入口，且互为补充：`@KmpReflect`、`KmpReflectable`、以及**被 `@KmpReflect` 标注的注解**
  （Spring `@Component` 式传播）。第三条**从「每个源类的注解」出发**反查注解声明（`markerOf` 递归 + 按
  注解全名缓存 + `visiting` 防环），**不用** `getSymbolsWithAnnotation`：那个 API 只回答当前编译单元的
  符号，jar 里的标记注解会被漏掉（实测：注解放进依赖模块后类不再入选）。标记注解本身不反射；
  `includeNonPublic` 沿链继承，类自身写的优先。没有包扫描：只遍历当前模块的源文件，这是与 Spring 最大的差别。

## 6. 动态代理

- 不用 `java.lang.reflect.Proxy`（JVM-only）。KSP 为每个被标注的接口生成一个代理类，
  每个成员直接调用 `KmpInvocationHandler`，因此代理在 JS 上同样可用。
- 代理只覆盖函数，接口里的属性不生成代理成员（见 limitations）。`suspend` 成员已覆盖：生成的 override
  保留 `suspend` 修饰符、转给 `KmpInvocationHandler.invokeSuspend`，默认实现直接抛错而不是把同步 handler
  阻塞在协程里。这一条是 Feign 风格客户端（`demo` 的 `rest` 包）成立的前提。
- 代理的 override 不写默认值（Kotlin 不允许覆盖时再声明默认值）：接口上的尾部默认值由调用点按接口声明
  解析，代理收到的永远是补齐后的实参。
- 继承成员的类型替换由处理器自己做（`ancestorsOf` 收集祖先并逐层合并实参，`TypeModel.substitute` 替换），
  不用 KSP 的 `asMemberOf`：实测 KSP2 对**泛型**父接口根本不返回其成员，`getAllFunctions()` 只看得到
  `Any` 的三件套。替换结果写进 `KmpClass.inheritedFunctions`，代理按 `KmpFunction.signature` 在
  `allFunctions()` 里定位成员（不再按下标查 `functions`）。
- 父类型**同模块且非泛型**时仍只用链接、不复制（`inheritedFunctions` 为空）；泛型父接口与跨模块父接口
  才复制成员，因为链接过去拿到的是声明处的 `T`，或者根本拿不到（`kmpClass_X` 在别的模块是 `internal`）。
  泛型接口自身不生成代理：`class P : Crud<*>` 非法，成员也没有具体类型。

## 7. classpath 资源

- `kmp.reflect.resources=<目录列表>` 指向资源根目录，KSP 在编译期读出文件内容，
  以 Base64 字符串内联进生成的 `KmpResource(path, mimeType, size) { Base64.decode(...) }`。
- MIME 由 Tika 的扩展名库在构建期推断（依赖只进 `kmp-reflect-ksp`，不进运行库）；`kt`、`jsonl`、`toml`
  这类 Tika 不认识或叫法不同的扩展名由一张小覆盖表兜底，未知扩展名回落 `application/octet-stream`。
- 路径一律相对资源根，`/` 分隔；不做运行时 I/O，不做 classpath 探测。

## 8. 测试策略

- core：`commonTest` 覆盖模型与注册表语义，跑在宿主能执行的每个目标上（JVM、JS Node、Wasm Node、宿主 native）。
- 集成：`demo` 模块的 `commonMain` 放被标注的模型类，KSP 作用于每个声明了 `ksp<Target>` 的目标；
  `commonTest` 的 `ReflectionTest` 断言同一份生成结果在四个后端上一致（jvm → `jvmTest`/`reflectionTest`，
  js → `jsNodeTest`/`jsBrowserTest`，wasm → `wasmJsNodeTest`，native → `<target>Test`）。
- 页面：`e2eTest`（Playwright + JUnit 5）跑打包后的 demo 页面，只在 JVM 上。

## 9. 本地镜像与 CI

- 仓库与 CI 只用官方源；本机镜像走 `~/.gradle/init.d/aliyun-mirror.gradle` 与 `~/.npmrc`，不入库。
- 刷新 `kotlin-js-store/package-lock.json` 时必须先切回官方 npm 源，否则 CI 报 `Lock file was changed`。
- **CI 按宿主分矩阵**（`ubuntu-latest` / `macos-latest` / `windows-latest`），每个 job 只构建并运行自己
  链接得了的 native 目标。理由与「按宿主声明 native 目标」同源：平台支持不是编译一次就成立，得在对应
  宿主上真的跑起来。浏览器（Playwright/Chromium）与 `pagesSite` 只在 ubuntu 跑，装一次就够。
- JDK 与 Gradle 的装配收在 `.github/actions/gradle-setup` 复合 action，避免各 job 漂移（官方 KMP CI
  指南的做法）。`GRADLE_OPTS` 关 daemon、开并行与 build cache。

## 10. Gradle 插件

- 插件（`io.github.shijianjs.kmp-reflect`）是一个 **included build**（`gradle/kmp-reflect-gradle-plugin`），
  不是根构建的子工程：只有独立构建才能被 `pluginManagement { includeBuild(...) }` 解析，`:demo` 也才能
  按 id 应用它——和外部消费方走同一条路径，集成测试测的就是用户用的那条。
- **不依赖 Kotlin 插件 API**，按 configuration 名字识别目标：`ksp<Target>` 存在就注册处理器，跳过
  `ksp<Target>Test`（元数据只从主源码集生成）与 `*Metadata`（metadata 编译会往 `commonMain` 重复生成，
  与各目标自己的产物冲突）。纯 JVM 工程只有 `ksp`，那个也认。
- 处理器的坐标默认取插件自身的版本（构建时生成常量），避免处理器与插件版本漂移；本仓库 `:demo` 用
  `processorProject = ":kmp-reflect-ksp"` 指向在工作树里编译的处理器，不需要先发布。
- **资源目录声明成 KSP 任务的 `inputs`**（`withPathSensitivity(RELATIVE)`）：处理器在编译期读文件，
  不声明输入的话，改资源不会重跑，旧内容会一直留在生成代码里。这一条是插件存在的主要理由，比省几行
  配置重要得多。

## v0.2 候选（不在 v0.1 计分范围）

- 插件随主仓库发布到 Central 并验证 plugin marker（`java-gradle-plugin` 的 marker 与 vanniktech 是否
  共存尚未验证；插件本身已落地，见 tasks.md 第 78 项）。
- `androidTarget` 发布，让 Android 消费方拿到自己的变体。
- 接口属性、默认参数参与代理。
- 注解实例化（`KmpAnnotation` 直接返回注解实例）。
- 增量编译下的更细粒度失效（v0.1 一次全量生成，功能正确但粒度粗）。
- 交叉 native 目标（iOS 等）的发布矩阵：需要 macOS 构建机，属于发布流程而非库能力。
- 跨模块父类型链接（需要发布方把元数据值暴露成非 `internal`，或提供一张名字到元数据的注册表）。
