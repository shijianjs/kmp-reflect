# 处理器

处理器不是运行时组件：下面的一切都发生在编译期，产物是普通 Kotlin 源码，随后由编译器当作普通代码处理。

## 它能看见什么

| 看得见 | 原因 |
| --- | --- |
| 本模块源集里的声明 | KSP 按编译单元运行，读源文件 |
| 依赖里的声明（作为符号） | 能解析，也能读它们身上的注解 |
| 依赖声明上的注解 | 这正是「jar 里的标记注解」能成立的原因 |
| 类型、类型实参、可空性、上界 | 都在符号模型里 |

| 看不见 | 原因 |
| --- | --- |
| 依赖里**已经编译好、且在自己模块参与过反射**的类 | 没有源码可生成；那边的处理器跑过，元数据已经产出 |
| classpath 上从未参与反射的东西 | 没有发现机制——不做包扫描 |
| 运行时状态：实例、真实的泛型实参 | 按定义在编译期不存在 |

有一条后果值得明说，因为它和 Spring 不同：标记注解**可以**在依赖里（遍历从每个源类的注解出发、顺着
注解自身的声明往上走），但依赖里的**类**无法被拉进本模块的元数据。每个模块只描述自己的声明。

## 产物落在哪

每个声明的文件一个，另加每个模块、每个目标一个注册表对象：

```
build/generated/ksp/<target>/<target>Main/kotlin/…/KmpReflect_…_Person.kt
build/generated/ksp/<target>/<target>Main/kotlin/…/…Registry.kt
build/generated/ksp/<target>/<target>Main/kotlin/…/KmpProxy_…_Greeter.kt   （可代理时）
```

`commonMain` 永远收不到生成代码——KSP 没有那样一个编译单元。实际影响：

- 在同模块的测试里，`commonTest` 能写出生成符号，只是因为测试编译会带上某个目标的产物；而 IDE 按
  「common 视图」解析 `commonTest`，会标红。正确做法是把被反射的声明放进独立模块，让消费方把注册表当
  普通依赖用。
- `nativeMain` 先于具体目标的源集编译，所以用 `expect`/`actual` 桥接生成符号时，`actual` 必须放在
  `<target>Main`，不能放在 `nativeMain`。

## 增量行为

每类的元数据是 isolating 输出、绑定到自己的源文件，所以改一个类只重生成那个类。注册表与代理是
aggregating 的：新增一个类，或改动接口的成员列表，都会重跑它们。

`inheritedFunctions` 会读父类型的声明，包括来自依赖的那些。所以依赖公开面变化时，应当把它当作本模块的
变化看待；依赖解析结果变了会触发重生成，但 KSP 看不进二进制依赖的源码。

## 配置项

| 选项 | 默认 | 含义 |
| --- | --- | --- |
| `kmp.reflect.registry` | `"<module>:<Name>Reflection"` | 生成模块对象的全限定名。 |
| `kmp.reflect.module` | Gradle 模块名 | `KmpReflection.register` 记账用的值。 |
| `kmp.reflect.resources` | 未设 | 内联成 `KmpResource` 的目录，逗号分隔。 |
| `kmp.reflect.visibility` | `all` | `all` 也会反射 `internal`；`public` 跳过它。 |
| `kmp.reflect.processorProject` | 未设 | 只有本仓库用：从源码构建处理器。 |

## 要求

- 处理器是 **KSP2** 处理器，不支持 KSP1。
- 必须应用到每个需要元数据的目标；Gradle 插件替你做这件事，并**故意**跳过测试编译与 common-metadata 编译。
- 处理器版本必须与运行时 classpath 上的 `kmp-reflect-core` 版本一致：生成的代码按名字调用 `KmpClass`
  的构造器。
