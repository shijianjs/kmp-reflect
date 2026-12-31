---
title: 动态代理
description: 接口会生成一个代理类，把所有调用转发给 handler。
---

# 动态代理

JVM 的 `Proxy.newProxyInstance` 在别的目标上不存在。这里的做法是让处理器直接写一个接口实现类 ——
一段和你代码一起编译的真实 Kotlin 类。

## 生成条件

以下条件**全部**满足时才会生成代理：

- 接口本身参与反射（`@KmpReflect` 或 `KmpReflectable`）；
- 至少有 1 个抽象函数；
- **完全没有**属性，连具体属性也不行；
- 接口自身不是泛型 —— `class P : Crud<*>` 本身非法，而且它的成员没有具体类型；
- 继承来的成员都能落到具体类型 —— 泛型父接口（`Crud<User>`）会被替换，但按 `Repo<*>` 反射的
  父接口会在签名里留下 `T`；
- 没有扩展函数，也没有自带类型参数的成员。

继承可以任意多层，来自本模块或依赖都行。生成的代理会一起 override 继承来的成员，按子接口给出的实参
重新定型，并通过 `KmpClass.allFunctions()` 找到它们的 `KmpFunction` —— 所以 handler 看到的是
`find(id: Int): User`，不是 `T`。

```kotlin
@KmpReflect interface Crud<T> { suspend fun find(id: Int): T }
@KmpReflect interface RemoteService { suspend fun ping(): String }
@KmpReflect interface UserService : Crud<User>, RemoteService { suspend fun rename(id: Int, name: String) }

// UserService 的代理覆盖 find(Int): User、ping(): String 与 rename(Int, String)。
```

泛型接口自身无法代理：用具体实参扩展它，再代理子接口。每一条拒绝的理由见
`docs/user-guide/limitations/proxy`。

任一条件不满足就不会生成代理类、`KmpClass.isProxyable` 为 `false`、`newProxy` 抛出
`KmpReflectException`，同时处理器会打印一条说明原因的警告。
```mermaid
flowchart LR
  I["@KmpReflect fun interface Greeter"] -->|"构建期 KSP"| G["生成的 GreeterProxy<br/>（真实 Kotlin 类）"]
  G -->|"每次调用"| H["KmpInvocationHandler<br/>proxy、function、arguments"]
  H -->|"返回值 / 异常"| C["调用方"]
  I -->|"不生成代理"| N["KmpClass.isProxyable = false<br/>newProxy 抛异常，处理器给警告"]
```

代理是编译出来的，不是反射出来的：在没有 `Proxy.newProxyInstance` 的目标上，调用照样走一个被编译器检查过的类。

## 用法

```kotlin
@KmpReflect
fun interface Greeter {
    fun greet(name: String): String
}
```

```kotlin
val handler = KmpInvocationHandler { proxy, function, arguments ->
    "hello, ${arguments.first()}"
}

val greeter = KmpClasses.of<Greeter>().newProxy(handler) as Greeter
greeter.greet("world")      // "hello, world"
```

`KmpProxy.create<Greeter> { _, function, args -> … }` 等价，省掉一次查找。

handler 收到的参数：

| 参数 | 含义 |
| --- | --- |
| `proxy` | 代理实例本身，便于 `equals`/`toString` 之类的自引用 |
| `function` | 该调用对应的 `KmpFunction`，带完整元数据 |
| `arguments` | 按位置传入的实参，已转成声明类型 |

返回值会被转成声明返回类型；`Unit` 函数忽略返回值。类型不对，或非空返回类型给了 `null`，会在调用处
失败 —— 代理不替你吞掉这类错误。

## `suspend` 成员

`suspend` 成员在生成的 override 里保留修饰符，调用转给 `KmpInvocationHandler.invokeSuspend`，所以挂起点和
没有代理时完全一致。Feign 风格「接口即远程 API」的写法就是靠这一条：

```kotlin
@KmpReflect
interface Api {
    suspend fun user(id: Int): String
}

val api = KmpProxy.create<Api>(
    object : KmpInvocationHandler {
        override fun invoke(proxy: Any?, function: KmpFunction, args: List<Any?>) =
            error("这个接口没有同步成员")

        override suspend fun invokeSuspend(proxy: Any?, function: KmpFunction, args: List<Any?>): Any? =
            http.get("https://example.test/users/${args.single()}").bodyAsText()
    },
)
```

`invokeSuspend` 的默认实现直接抛错，而不是去调 `invoke`：同步 handler 挂不起来，把调用方的协程阻塞在
那里只会掩盖问题。没有 `suspend` 成员的接口仍然可以用 `fun interface` 的 lambda 写法 —— 第二个方法带
方法体，不影响 SAM 转换。

生成的 override 不能重复声明默认值（Kotlin 不允许覆盖时再给默认值），所以接口上的尾部默认值由调用点按
接口声明解析，handler 收到的永远是补齐后的全部实参。

## 它不是

- 不是子类工厂：只实现接口，且只覆盖元数据描述了的成员。
- 不是有状态的：代理只持有 handler 与反射类，其余状态放在 handler 的闭包里。
- 不是 mock 框架：没有打桩、校验、参数匹配器。它只是机制，上层框架由你决定要不要搭。
- 不是预热的：调用 `newProxy` 之前不创建任何实例。
