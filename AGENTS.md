# AGENTS.md

`kmp-reflect` 是 Kotlin Multiplatform 的编译期反射库。KSP 处理器扫描标了 `@KmpReflect` 注解或实现了
`KmpReflectable` 的类，把元数据、代理实现、内联资源写成普通 Kotlin 源码；运行时只有一张注册表，没有
加载、扫描或真正的反射。

## 模块

| 目录 | 作用 |
| --- | --- |
| `kmp-reflect-core/` | 运行时（`commonMain`）：`KmpClass`、`KmpClasses`、`KmpReflection`、`proxy/`、`resource/`。发布。 |
| `kmp-reflect-ksp/` | KSP 处理器（纯 JVM）：`KmpReflectProcessor` + `Model`/`SymbolConverter` + 三个 `*Writer`。发布。 |
| `gradle/kmp-reflect-gradle-plugin/` | Gradle 插件（included build，独立构建）：按目标注册处理器、转发 `kmp.reflect.*` 选项、把资源目录声明成 KSP 任务输入。发布。 |
| `demo-framework/` | 「框架」半边：业务标记注解（`@Api` / `@RemoteApi`）、HTTP 注解（`@GET` / `@Path` …）、`RequestSpec`、`FeignClient` 与 `feign<T>()`。**不含业务类型**，也不跑 KSP；单独成模块既是为了证明「jar 里的标记注解也能入选」，也是为了让业务侧只依赖它而不依赖 core 的实现细节。不发布。 |
| `demo-app/` | 「业务」半边：被反射的类与接口（`model/`、`rest/DemoApi`）和内联资源（`data/`）。**唯一应用 KSP 与反射插件的 demo 模块**，生成的 `DemoReflection` 是 `demo` 眼里的普通依赖符号（不再需要 expect/actual 桥）。不发布。 |
| `demo/` | 演示页面（jvm + js executable）与两套测试，不再跑 KSP。`commonTest` 用 MockEngine 在四个后端断言请求构造，`src/serverTest` 起真 Ktor server 跑端到端（编进 `jvmTest`、`wasmJsTest` 与宿主 native 测试；浏览器没有 server engine）。不发布。 |
| `docs/` | Docusaurus 站点（Kotlin 写配置 + Markdown）。不发布。 |

`settings.gradle.kts` include 了 `:kmp-reflect-core`、`:kmp-reflect-ksp`、`:demo-framework`、`:demo-app`、
`:demo`、`:docs` 六个子工程，
另在 `pluginManagement` 里 `includeBuild("gradle/kmp-reflect-gradle-plugin")`——它在独立构建里才能被
`:demo-app` 以 `id("io.github.shijianjs.kmp-reflect")` 应用。缺子工程会让 `pagesSite`、CI 失败；插件构建的
版本来自根 `gradle.properties`（读文件，不读 `version` 对象）。

## 常用命令

```bash
./gradlew build                          # 编译 + detekt + 宿主各目标的测试（jvmTest 已禁用，见下）
./gradlew :demo:allTests                 # 元数据断言在每个目标上跑（JVM / JS / Wasm / Native）
./gradlew :demo:reflectionTest           # 同一批断言，只跑 JVM
./gradlew :demo:jsBrowserDistribution    # demo 页面 bundle → demo/build/dist/js/productionExecutable
./gradlew :demo:e2eTest                  # Playwright 驱动上面那个 bundle（需要 Chromium）
./gradlew :docs:docusaurusBuild          # 文档站（先跑一次 kotlinNpmInstall）
./gradlew pagesSite                      # 文档 + demo + Dokka 合成到 build/pages
```

单测过滤：两个测试任务都用 JUnit Platform，`./gradlew :demo:reflectionTest --tests '*Reflection*'`。

浏览器测试在本地首次运行前需要：

```powershell
$env:PLAYWRIGHT_DOWNLOAD_HOST = "https://npmmirror.com/mirrors/playwright/"
```

否则浏览器下载会卡住（只影响本机，见「依赖源」）。

## 代码约定

- **公开 API 一律 `Kmp` 前缀**：本库在 JVM 上也能用，那里 `java.lang.reflect` 的类型满地都是，
  不加前缀会撞名，也看不出代码里混用了两套。
- **生成的代码不是源码**：改生成逻辑要改 `kmp-reflect-ksp` 里的 Writer，不要去 `build/generated` 里
  手改，也不要把生成物提交进仓库。
- **运行时保持 `commonMain`**：目前只有一个 `expect`/`actual`（`PlatformReflection.kt`，JVM 返回全限定名、
  Native 返回简单名、JS/Wasm 返回 `null`）。新增平台支持时优先改这里，不要在 core 里加平台特化。
- **目标按「KSP 能生成到哪」决定，不按「以前支持到哪」决定**：core 声明 jvm / js / wasmJs，native 按
  构建宿主三选一（`mingwX64` / `linuxX64` / Apple）。加新目标 = 声明目标 + 一个 `PlatformReflection`
  actual，**不要**再手写 `add("ksp<Target>")`：`kmp-reflect-gradle-plugin` 按配置名自动给每个目标注册
  处理器（跳过 `Test` / `Metadata`），也不许为了省事把 target 从 `build` 里剔掉。
- **文本文件用 LF**，临时产物放 `target/` 或 `build/`，不要污染根目录。
- **`@PublishedApi internal`** 的成员是给内联函数用的，改签名前先 `grep` 调用点。

## 演示与文档

- demo 的外壳（顶栏、抽屉菜单、路由、语言与主题菜单、页面容器）来自
  `io.github.shijianjs:ktjs-demo-kit-js`；demo 只写」这一页演示什么「。外壳元素 `DemoLayout` 由
  `index.html` 里的 `<ktjs-demo-layout id="demo">` 命名，`Main.kt` 只做 `define()` 与 `mount(...)`；
  不要再自己拼 navbar、抽屉或页头（原来的 `page/DemoPage.kt` 与 `page/header/HeaderBar.kt` 就是为此删掉的）。
- 页面按 `Page` 组织：`page/SectionPage.kt` 是唯一的页面工厂，把「这一页的标题 / 说明（来自
  `page/lang/Translation.kt`）」和「这一页演示的区块」拼起来。八个区块各占一条路由，`SiteMenu.kt` 一行一条。
  外壳按路由缓存页面实例，切走再切回时区块里的状态（选中的行、展开的详情）还在。
- 区块仍然是标准自定义元素，每个组件一个文件、一个 shadow root：`page/section/OutputList.kt`（多数区块正文用的
  列表）、`page/section/sections/*.kt`（`<kmp-classes>`、`<kmp-invocation>` …）。目录层级就是归属：
  `style/` 放调色板、`RESET` 与跨文件共用的 class 常量，`page/lang/` 放文案，`page/section/sections/` 放各区块。
  **不要**把区块文件平铺回 `page/`。
- **区块只渲染正文，标题归外壳**：原来那层 `<kmp-section>`（`SectionShell`）已删除——八个区块变成八页之后，
  它会和页面自己的 `h1` 说同一句话。页面标题与说明来自 `Translation` 的 `*Heading` / `*Hint`，所以文案改动只
  改一处；区块内部的 `applyTranslation(translation)` 只改它自己那几个节点。
- 页面的「可挂载 + 可换语言」是一个契约，不是两份清单：`page/PageBlock.kt` 里的
  `internal interface PageBlock` 声明 `node`（默认实现就是 `this as HTMLElement`，因为实现者都是自定义元素）
  与 `applyTranslation`，八个区块都 `: CustomElementAdapter(), PageBlock` 并 `override`。
- 组件一律 `CustomElementAdapter` 子类：`init` 里 `attachStyledShadow(RESET, 自己的 sheet …)` 建树，节点用
  `TagName<T>.createElement { }` 建、用字段持有；状态变化只改相关节点（`applyTranslation` / `toggleSelection`），
  **不要**引入 `render()` 式整页重绘。
- **JS 目标必须 `compilerOptions { target = "es2020" }`**：默认 ES5 下 Kotlin 把类发射成
  `function X() { HTMLElement.call(this) }`，而 DOM 构造器只能 `new`，浏览器直接抛 "Please use the 'new'
  operator"，自定义元素永远不升级。这条同时是 `ktjs-dom-kit` 全仓库的设置，删了页面就白屏。
- **颜色一律走 Lumo token**（`style/Palette.kt`：`var(--lumo-*)` + 浅色回退）。区块原来硬编码了一套深色，
  在外壳里既不跟随主题、还会出现深底深字；自定义属性会继承进 shadow 树，所以主题切换一次重绘全站，组件里
  **不要**写 `[data-theme]` 选择器。
- **样式按组件分 sheet，靠 shadow root 作用域，不挂全局**：每个组件一份 `X_SHEET`（在它的
  `companion object` 里），交给 `attachStyledShadow` 只装进自己的 shadow root；`style/Reset.kt` 的 `RESET`
  是唯一共享的那份（`:host{display:block}` + `box-sizing`）。`document.adoptedStyleSheets` 保持为空。
- class 标记按「有几个文件用」分流：**两个及以上文件共用的**（`HINT_CLASS`、`DETAIL_HINT_CLASS`、
  `OUTPUT_ITEM_CLASS`、`CODE_CLASS`）放 `style/Classes.kt`；**只在一个文件里出现的**就地写成
  `private val X_CLASS: ClassName`，和它自己的 sheet 挨着。调用点一律 `classList.add(X_CLASS)`，**不要**加
  `addClass("row")` 这类把字符串透传一层的包装。
- 会随 `:hover` 变的属性（背景、边框色、文字色）必须在 sheet 里（内联优先级更高，会盖掉 hover 规则）。
  `<button>` 这类 UA 自带 `buttontext` 颜色的控件必须显式给 `color`。
- 有限枚举的状态（选中行、invokable 徽标）用 class 切换（`.row.is-selected`、`.badge-ok`），不要内联颜色；
  `:hover` 与选中态同时存在时，选中规则写在 hover 规则**之后**。
- **不要**再新增 `demo.css` 之类的集中式样式表：规则跟着组件走，sheet 只是同一文件里的一个常量。
- 文档站点的“全功能”配置是一套，别砍：`docs/build.gradle.kts` 的 `kitBundle` / `extractKitBundle` /
  `clientModuleFunction` / `browserBundle(-Files)`、`docs/.../docs/ClientModule.kt`、
  `Config.kt` 里的 `clientModules` / `themes` / `markdown.mermaid` / `themeConfig.mermaid`。首页是
  `pages/index.mdx` 里的 `<ktjs-hero>` / `<ktjs-features>` / `<ktjs-next-steps>`（中英各一份），
  `guide/platforms` 有一张 mermaid 图。改配置前先确认它确实跑不了，去掉功能不是解决方式。
- 文档英文源在 `docs/src/jsMain/resources/docs/`，中文镜像在
  `i18n/zh-Hans/docusaurus-plugin-content-docs/current/`。**改一页就要同步另一页**，否则站点两种语言
  内容不一致。
- 站点布局：文档在 `/`，demo 在 `/demo/`，Dokka 在 `/api/`。`Config.kt` 里的 `SITE_BASE_URL`、
  navbar 里的两个外链、`pagesSite` 的目录结构三者必须一致。
- 中文页内链写 `to="/guide/xxx"` 即可，Docusaurus 会自己补 locale 前缀；手写 `/zh-Hans/...` 会变成
  `/zh-Hans/zh-Hans/...`。

## 文档站

- **限制是独立章节**：`docs/guide/limitations/` 下六页（`index` / `reflection` / `proxy` / `types` / `ksp` /
  `resources`），中英各一份。新增或调整能力时先改这几页、再改功能页——「做不到什么」和「能做到什么」
  同等重要，不要把它压回一页。
- **新增页面必须同步 `docs/src/jsMain/kotlin/…/Config.kt` 的 `sidebars()`**：侧边栏是手写的 id 列表，不是
  autogenerated；漏改的话页面能构建但没人点得到。
- **分类的目录页一律用 `generatedIndex`**：凡是 `SidebarItemTypes.category`，都要带
  `link = unsafeJso<SidebarCategoryLink> { type = SidebarCategoryLinkTypes.generatedIndex; slug = "category/<名字>" }`，
  不要用一份手写的 `index.md` 充当目录页——那样「列表」和「正文」会各自漂移。分类下的第一页叫 `overview.md`。
- `onBrokenLinks = throw`，站内链接写**带 `.md` 的相对路径**（`./types.md`、`../platforms.md`）。写成
  `./types` 会被当成 URL 相对当前 slug 拼成 `guide/limitations/proxy/types`，构建直接失败。
- 中英两份成对改：`docs/src/jsMain/resources/docs/**` 与
  `docs/src/jsMain/resources/i18n/zh-Hans/docusaurus-plugin-content-docs/current/**` 一一对应。
- **新增 category 时 label 不会自动翻译**：`label` 是 Kotlin 里写死的英文串，Markdown 的翻译管不到它，
  于是中文站的侧边栏和 `generatedIndex` 目录页标题都原样显示英文。翻译键在
  `docs/src/jsMain/resources/i18n/zh-Hans/docusaurus-plugin-content-docs/current.json`，格式是
  `"sidebar.<sidebarId>.category.<label 原文>"`（**没有** `.label` 后缀，值是 `{message, description}`），
  例如 `"sidebar.guide.category.Limitations": { "message": "限制" }`；`<sidebarId>` 就是 `sidebars()` 里的
  字段名（这里是 `guide`）。不确定 key 时，在组装好的站点目录 `build/js/docusaurus/docs` 下跑
  `npx --no-install docusaurus write-translations --locale zh-Hans`，它会生成该文件。

## 技术决策（别推翻）

`docs/development/technical-decisions.md` 记录了 9 条决策，摘要：

- 资源**内联进生成的 Kotlin**（Base64），不读运行时 classpath —— 否则目标平台要么没有文件系统、
  要么没有统一的资源约定。
- 扫描只覆盖**已注册的类**，并且只有标了注解/实现接口的类才会被生成 —— 不遍历 classpath。
- 目标覆盖「KSP 能生成到哪」：JVM、JS、Wasm、Native 全部支持；native 只声明宿主这一种，避免
  `build` 要求宿主链接它链接不了的东西。
- 版本号单一来源：`gradle.properties` 的 `kmp-reflect.version`，工作树加 `-SNAPSHOT`，
  发布传 `-Pkmp.reflect.release=true`。

## 依赖源

仓库、CI 里**只用官方源**（Maven Central / npmjs / Playwright 官方）。本机拉不动时可以在
`~/.gradle/init.d/` 或环境变量里指镜像，但这些配置**不进仓库**，也不许写进 `gradle.properties`。
改 `package-lock.json` 前先 `$env:npm_config_registry = "https://registry.npmjs.org/"` 再
`./gradlew kotlinUpgradePackageLock`。

## 已知坑

- KSP 生成目录被别的进程占用时删不掉：先 `./gradlew --stop`，把 shell 的 cwd 移出
  `build/generated/**` 再重跑。
- Kotlin/JS 与 Wasm 没有 `KClass.qualifiedName`，Native 只有 `simpleName`：**从名字出发**的查找要传字符串
  （`KmpClasses.byName(...)` 等）。reified 入口（`of<T>()`、`annotatedWith<A>()`、`implementing(K::class)`）
  先比元数据里记下的 `KClass` 身份、再比名字，四个后端都能答；JS/Wasm 上没有名字可索引，`of(KClass)`
  得先把全部元数据建出来，这是唯一真实代价。
- **KSP 生成物只进各目标的 main 源集，不进 `commonMain`**：如果在**同一个模块**的 `commonTest` 里直接写
  `DemoReflection` 这类生成名，Gradle 编得过（测试编译带上本目标的 main 输出），IDE 按「common 视图」解析
  却标红。现在的做法是让生成方单独成模块（`demo-app` 跑 KSP），`demo` 把 `DemoReflection` 当普通依赖符号用，
  编译与 IDE 都成立。若哪天把注册表挪回与测试同模块，就要重新用 expect/actual 桥，且 `actual` 必须放在
  **具体目标**的 main 源集——`nativeMain` 先于目标源集编译，看不到目标里生成的对象。
- **Kotlin/Native 不允许测试函数名里出现 `,`、`'` 等特殊字符**（`Name contains illegal characters`）。
  `commonTest` 的方法名必须全平台可编译，所以别用标点，用空格分词。
- KotlinPoet 的 `%M` 渲染枚举常量会出乱码，用 `%T.%L`。
- 生成代码里空注解数组要写成 `emptyList<Any?>()`，写 `listOf()` 会类型推断失败。
- `commonTest` 的 `kotlin("test")` 与 jvmTest 的 `kotlin("test-junit5")` 会在
  `kotlin-test-framework-impl` capability 上冲突；demo 的 `build.gradle.kts` 里用
  `capabilitiesResolution` 指定 JVM 侧选 junit5，别删那段。
- Wasm 目标有自己的 npm 锁：`kotlin-js-store/wasm/package-lock.json`，加 Wasm 依赖时要一起刷新并提交。
- **新增或删除 Gradle 子工程同样会让两份 npm 锁失效**：生成的 `package.json` 里 workspaces 列表参与校验，
  `kotlinStorePackageLock` 直接报 `Lock file was changed`。先
  `$env:npm_config_registry = "https://registry.npmjs.org/"`，再跑 `kotlinUpgradePackageLock` 与
  `kotlinWasmUpgradePackageLock`，两份一起提交。

## 长期任务

本仓库用 `.agents/skills/long-task-tracking` 管理跨上下文进度：

1. 读本文件 → 2. 读 `TODO.md` → 3. 读 `docs/development/tasks.md` 与相关专项文档 →
4. `git status` 核对工作树 → 5. 核对文档状态与代码真实状态 → 6. 直接继续待办事项。

完成后立即回填 `docs/development/tasks.md` 的勾选与统计，改完再更新 `TODO.md` 的总数
（总数 = 已完成 + 明确不做 + 待完成）。文档与代码不一致时以代码为准，并修正文档。
