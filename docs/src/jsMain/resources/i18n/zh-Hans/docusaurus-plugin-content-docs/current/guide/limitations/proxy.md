# 动态代理

代理是**生成的类**，不是运行时构造：Kotlin/JS、Kotlin/Wasm 与 Kotlin/Native 都没有
`java.lang.reflect.Proxy`，所以处理器在构建期为每个接口写一份实现。这意味着：

- 每个 `@KmpReflect` 接口一个代理类，生成在与接口相同的模块里；
- 类是 `internal`，只能通过 `KmpClass.newProxy` 拿到；
- 它只持有 `KmpClass` 与 handler，没有别的东西。

## 什么时候会生成代理

下面每一条都要成立；否则 `isProxyable` 为 `false`，`newProxy` 抛异常，构建日志会说明卡在哪条。

| 条件 | 原因 |
| --- | --- |
| 声明是接口 | 生成的类没法去继承一个带状态的任意类。 |
| 至少有一个抽象函数 | 否则没有可转发的成员。 |
| **没有任何属性**，具体属性也不行 | 转发属性需要一次存储决定，代理做不了。 |
| 自身不是泛型 | `class P : Crud<*>` 本身就是非法 Kotlin，而且成员没有具体返回类型。 |
| 继承来的成员能落到具体类型 | 父类型按 `Repo<*>` 反射时签名里还留着 `T`。 |
| 没有扩展函数、没有自带类型参数的成员 | override 写不出来。 |

继承支持任意层数。从 `RemoteService` 或 `Crud<User>` 继承来的成员同样会被 override，用的是子接口给出的
类型实参——见[类型](./types.md#继承成员)。父接口在**别的模块**现在也支持了：它的成员会被复制进子接口的
元数据，而不是去链接（链接目标的元数据在那边是 `internal`）。

## `suspend` 成员

`suspend` 成员在 override 里保留修饰符，调用转给 `KmpInvocationHandler.invokeSuspend`。该方法的默认实现
**直接抛错**：同步 handler 挂不起来，把调用方的协程阻塞在那里只会掩盖问题。没有 `suspend` 成员的接口
仍然可以用 `fun interface` 的 lambda 写法。

## handler 契约

| | `invoke` | `invokeSuspend` |
| --- | --- | --- |
| 何时调用 | 普通函数 | `suspend` 函数 |
| `proxy` | 代理实例 | 代理实例 |
| `function` | 该成员的 `KmpFunction`，签名已替换 | 同上 |
| `args` | 按声明顺序、已 cast 的位置参数 | 同上 |
| 返回 | 代理按声明返回类型 cast | 同上 |
| `Unit` | 忽略 | 忽略 |

`args` 里永远没有 receiver：代理把 `this` 作为 `proxy` 传过去。vararg 参数按声明原样作为**单个数组元素**
到达。

## 代理不做的事

- **不转发属性。** 接口上只要有一个 `val`，就是「没有代理」，而不是「少一个成员的代理」。
- **不拦截 `equals`/`hashCode`/`toString`。** 生成的类继承 `Any` 的实现，所以身份比较就是引用比较，
  `toString` 打的是类名。
- **默认方法不转发。** 接口里带函数体的成员照常执行，代理只 override 抽象成员。这些函数体因此跑在代理
  内部、拦不到——通常正是你想要的，但基接口做参数校验时值得知道。
- **`fun interface` 的 SAM 不会生成代理。** `KmpProxy.create<T>` 无论如何都要元数据；SAM 只是 handler 的
  写法。

## 代价

代理在**构造时**为每个成员解析一次 `KmpFunction`，存进一张由 `KmpClass.allFunctions()` 建起的 `Map`。
每次调用是一次 map 查找加 handler 本身，调用路径上没有任何扫描。
