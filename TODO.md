# TODO

## kmp-reflect v0.1：编译期反射生成

用 KSP 在编译期把 KMP 类的元数据生成为 Kotlin 代码（内联，无运行时扫描、无资源加载），使被注解或实现
`KmpReflectable` 的类获得接近 JVM 反射的编程体验，命名统一带 `Kmp` 前缀以和 JVM 反射区分。
目标覆盖「KSP 能生成到哪」：JVM、Kotlin/JS、Kotlin/Wasm、Kotlin/Native。

- 总计：91
- 已完成：90
- 明确不做：1
- 待完成：0

详细清单：[docs/development/tasks.md](docs/development/tasks.md)
技术决策：[docs/development/technical-decisions.md](docs/development/technical-decisions.md)
工程说明：[AGENTS.md](AGENTS.md)

### 当前待办

91 项已全部收敛（90 项完成、1 项明确不做）。剩下的都是 v0.2 候选，见
[technical-decisions.md](docs/development/technical-decisions.md) 末节：

- [ ] `androidTarget` 发布，让 Android 消费方拿到自己的变体
- [ ] Gradle 插件随主仓库发布到 Central 并验证 plugin marker（插件本身已落地，见第 78 项）
- [ ] 代理支持具体属性（调用方提供存储）
- [ ] 交叉 native 目标（iOS 等）的发布矩阵

### 注意事项

- 源仓库是 `ktjs-wrapper-template` 的克隆，npm wrapper 相关产物已全部移除；版本改用
  `gradle.properties` 的 `kmp-reflect.version`，工作树加 `-SNAPSHOT`。
- 演示页的外壳已换成 `ktjs-demo-kit`（`ktjs-demo-kit.version=0.1.0-SNAPSHOT`，由 `ktjs-dom-kit` 工作树
  `publishToMavenLocal` 提供）：八个区块各占一条路由，标题与说明由 `page/lang/Translation.kt` 提供，颜色一律走
  Lumo token，所以跟随外壳的亮暗主题。原来那层 `<kmp-section>` 与手写 header 已删除。
- 反射元数据一律编译期内联成 Kotlin 代码，不做运行时类加载、不做资源文件读取。
- 公开 API 一律带 `Kmp` 前缀，包名 `io.github.shijianjs.kmp.reflect`。
- Native 目标按构建宿主声明（Windows `mingwX64` / Linux `linuxX64` / macOS Apple），交叉目标只在能
  链接它的宿主上构建；Wasm 目标不声明链接产物，`build` 不需要 binaryen。
- 本地依赖可走国内镜像，仓库与 CI 只用官方源。
- 提交信息用中文简述；每个阶段完成后提交一次。

## kmp-reflect v0.2：审查修正

2026-11-22 对代码审查结论的复核与补强，逐条明细在
[docs/development/tasks.md](docs/development/tasks.md) 的 S 节。

- 总计：9
- 已完成：8
- 明确不做：1
- 待完成：0

### 当前待办

无。S 批的 92–99 全部落地，100 明确不做；四个后端 `:demo:allTests` 各 26 项全绿。

### 注意事项

- `private` / `protected` 成员与构造器不进元数据：生成文件在类外，调用它们无法编译。
- 注册表是惰性的：`KmpReflection.register` 只记名字，模块的 `classes` 由 `classNames + load` 派生；
  不要把 `classes` 改回 `listOf(…)`，那会让生成的 `by lazy` 全部提前求值。
- `vararg` 成员的调用必须走文件私有桥函数：Kotlin/Wasm 在 lowering 阶段处理「函数值里 spread 一个 cast
  结果」时会内部报错，`*(args[0] as Array<T>)` 只能出现在普通函数体里。
- `kotlin.jvm.*` 注解（`@JvmInline` 等）不要写 `runtime = X::class`：非 JVM 目标上是 optional expectation，
  Native 链接会把整个初始化器报成 `IrConstantObjectImpl`；commonMain 里用 `@JvmInline` 记得显式 import。
- 泛型类的接收者一律写 `Box<*>`（`ClassModel.ownerType()`），不要再退化成裸 `Box`。
- 数据类合成成员保留现状（`copy` / `componentN` 照常反射），过滤选项明确不做，理由见 tasks.md。

## kmp-reflect v0.3：声明模型补全（候选，未排期）

2026-12-01 对照现有模型重新梳理。判据只有一条：**只补 KSP 编译期能拿到、能生成普通 Kotlin 代码、
四个平台行为一致的能力**；不为「像 JVM 反射」而引入平台特定实现。`docs/guide/limitations/` 是这份清单
的现状版，做完一项就要同步改那边。

先纠正三条容易误判的现状（写在这里，避免重复评估）：

- **泛型父类型的成员已经会按子类上下文替换**（v0.2 第 110 项），`Crud<User>` 的 `find` 报 `User`；
  仍受限于类型擦除与「泛型接口自身不能代理」。
- **默认参数只有 `hasDefault` 标志**，调用必须传齐参数——这是真缺口，不是误判。
- **扩展函数目前连接收者类型都没有**：`KmpFunction` 里没有 `extensionReceiver` 字段，`isInvokable` 为
  `false`。比「能描述但不能调」更少一层信息。

### 已做：生成代码瘦身（2026-12-01）

生成物从 **124.9 KB / 3108 行（源码的 10.0 倍）** 降到 **77.9 KB / 1697 行（6.4 倍）**，行为零变化：
`KmpTypeRef` 改成单行、首参用位置实参、只写非默认字段；`KmpClass` 的空列表与 `PUBLIC` / `CLASS` /
`null` 一律省略；`isInvokable = true`、`annotations = emptyList()` 这类只在例外时写。
`:demo:allTests` 与 `:kmp-reflect-ksp:test` 未改动任何断言即通过。

剩下的体积就是「被描述的成员本身」，再压只能少描述成员。

### 值得做（5 项）

- [ ] 1. **扩展函数的接收者与调用**（价值高 / 成本低）：`KmpFunction` 现在连接收者类型都没有，
  `isInvokable` 恒为 `false`。加 `extensionReceiver: KmpTypeRef?`，invoker 生成
  `{ receiver, args -> (receiver as User).toDto(…) }`。要区分**扩展接收者**与**成员扩展函数的分发接收者**。
  注意：这只解决「调用」，代理仍不能转发扩展函数——接口没法 override 一个普通扩展。
- [ ] 2. **sealed 子类发现**（高 / 中）：`KmpClass.sealedSubclasses`（沿用 `reflectedSupertypes` 的链接，
  另留 `sealedSubclassNames`）。KSP 没有这个 API，要遍历源文件找 `superTypes` 直接指向它的类。
  **只能看到本模块源码里的子类**，依赖里的看不见——文档必须写死，否则会被当成完整封闭集合。
- [ ] 3. **use-site 注解**（高 / 低）：`KmpAnnotation.useSiteTarget: String?`（`field` / `get` / `set` /
  `param` / `property` / `receiver`），取自 `KSAnnotation.useSiteTarget`，`null` 表示「按 `@Target` 的默认
  位置」。ORM 与校验框架靠它区分同名注解，不能合并。
- [ ] 4. **主构造参数 ↔ 属性关联**（高 / 低）：`KmpConstructor` 的参数加 `propertyName: String?`（或反过来的
  `KmpProperty.constructorParameterIndex`）。序列化与 ORM 都需要「这个参数落到哪个属性」，现在只能靠名字猜。
- [ ] 5. **`allProperties()` 与 `inheritedProperties`**（中 / 中）：和 `allFunctions()` 对称。属性只有声明
  成员，继承链上的查不到；泛型父类型同样要按上下文替换（复用第 110 项的 `ancestorsOf` + `TypeModel.substitute`）。

这五项的共同点：补的都是**元数据缺失**，不是便利，也不是「像 JVM」——四个平台都能生成同样的代码。

### 已否决（2026-12-01 评估，附理由）

| 项 | 否决理由 |
| --- | --- |
| 顶层函数 / 属性（`KmpFile`） | 反射的主要用途是「按名字找到实现并调用」，而实现注册用接口或 `KmpReflectable` 更可靠；工具函数发现靠 DI/注册表，不需要元数据。新增一整套文件级模型的成本远超收益。 |
| KDoc / 源码位置 | KDoc 是给人读的，复制进产物只会让本已 6 倍的体积继续膨胀；源码位置对「找实现」没有帮助。真要做也只能是默认关的开关。 |
| 包过滤选入（`kmp.reflect.packages`） | 与「没有 classpath 扫描」的定位冲突，而 `@Api` 这类标记注解已经很好写；省几个注解不值得多一个配置项。 |
| 资源目录的直接子项 | `all()` + 前缀过滤就够；空目录在产物里本就不存在，为它造目录节点没有真实用途。 |

### 暂缓（先想清楚再动）

- **按成员种类过滤的注解参数**（`@KmpReflect(members = [FUNCTIONS])`，只要方法 / 只要属性）：复杂度中等
  （模型过滤 + 代理准入检查 + 文档），但瘦身已经拿掉样板（−38%），剩下的体积就是「被描述的成员」本身；
  只有「一个类里大半成员都不需要」的项目才受益。等真有项目被体积卡住再做，届时要同步定义
  「被过滤掉的抽象函数还能不能代理」。
- **默认参数省略调用**：Kotlin 的默认值是调用点生成的，跨平台没有 `callBy`；按「省略哪些参数」生成分支
  最多 2^N 个。可行收敛是**只支持尾部连续默认**并设个数上限。框架一般会传齐参数，价值不高。
- **类型别名身份**：可给 `KmpTypeRef` 加 `aliases`，运行时类型仍用展开的那个；风险是「`UserId` 与 `Long`
  算不算同一类型」变成语义问题，得先写进 `limitations/types`。
- **自动聚合模块注册表**：靠 Gradle 依赖关系生成汇总 registry，要处理每个 KMP 目标的依赖变体与符号可见性；
  现在显式 `register(DemoReflection)` 只有一行，不划算。

### 明确不做（沿用现状，不再评估）

运行时任意类加载 / 任意 classpath 扫描 / 动态生成任意代理类 / 修改类结构 / 运行时取泛型实参 /
访问 private 成员 / 反射函数值 / 运行时新增资源。前六条是平台或生成代码的限制，后两条与「声明模型」
这个前提不符：函数值不是声明，资源是编译期内联的。
