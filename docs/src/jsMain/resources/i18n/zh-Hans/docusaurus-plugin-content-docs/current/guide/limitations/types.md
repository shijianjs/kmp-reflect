# 类型

元数据用名字描述类型。这一页说清这份描述能走多远，以及走到哪里就没用了。

## 一个类型引用带什么

`KmpTypeRef` 带全限定名、简单名、种类（`CLASS`、`INTERFACE`、`ENUM`、`ANNOTATION`、
`TYPE_PARAMETER`）、可空性、泛型实参、写出这个引用时的投影，以及目标平台上存在时的 `KClass`。

| 问题 | 答案 |
| --- | --- |
| 是 `List<String>` 吗？ | 是——实参递归记录。 |
| 是 `List<*>` 还是 `List<out T>`？ | 是——每个实参的投影与型变都记录。 |
| 是 typealias 吗？ | 不是——别名已展开，看到的是底层类型。 |
| 是函数类型吗？ | 是，记成 `kotlin.Function1` 带实参；参数名丢失。 |
| 是「可空类型的数组」吗？ | 是——`Array<String?>`。 |
| 是 `Int` 还是 `Int?`？ | 是——可空性是一个标志。 |

嵌套超过 **8** 层会记成 `Any?`，并在构建日志里警告。这是一道防病态声明的闸门，不是你应该绕着设计的限制。

## 擦除

类型上的 `runtime` 是擦除后的类：`List<String>` 带的是 `List::class`。所以：

```kotlin
KmpClasses.of(Box::class).property("items")!!.type.isInstance(listOf("a"))   // true
```

这已经是最强的答案——能区分 `List` 和 `String`，永远区分不了 `List<String>` 和 `List<Int>`。

`isInstance` 还有一条规则，而且是有意的：当类型是**类型参数**，或者根本没有运行时类时，它回答 `true`
而不是 `false`。「证明不了」不等于「否定」，把前者当否定的框架只会在 JVM 上拒绝合法调用，更糟。

| 类型 | `isInstance(value)` |
| --- | --- |
| `String` | `value is String` |
| `String?` | `value == null \|\| value is String` |
| `List<String>` | `value is List<*>` |
| `List<*>` | `value is List<*>` |
| `T`（类型参数） | 恒为 `true` |
| 该后端没有 `KClass` 的类型 | 恒为 `true` |
| 非空类型遇到 `null` | `false` |

## 继承成员

继承来的成员有两种截然不同的情形，区别很重要：

- **链接**。父类型**在同一模块**参与反射、且不是泛型时，成员通过 `reflectedSupertypes` 链接过去，
  不产生副本。它的类型就是声明处写的那些。
- **复制**。父类型是泛型（`Crud<T>`）或在别的模块时，成员会被按当前类给出的实参重新定型，写进
  `inheritedFunctions`：`Crud<User>` 让 `find(id: Int)` 变成 `User`。

`allFunctions()` 合并两者，最近声明优先，按签名去重。实际后果：

```kotlin
KmpClasses.of(UserApi::class).allFunctions().first { it.name == "find" }.returnType.qualifiedName
// "…model.User"，不是 "T"
```

替换后仍然留下的类型参数——`Repo<T> : Crud<T>` 被反射成 `Repo<*>`——就还是 `T`，成员会被描述但不可调用。

## sealed 层级

`sealedSubclassNames` 列出**本模块源码**里能找到的直接子类，`sealedSubclasses` 把其中参与反射的解析成
`KmpClass`，`isSealed` 是修饰符的快捷判断。两条限制：

- **别的模块**里的子类不在列表里——处理器只遍历给它的源码，跨模块拆开的层级看起来会比实际小；
- 只列直接子类。要整棵树就沿 `sealedSubclasses` 递归，并在模块边界处接受它会断掉。

## 声明自身的泛型

`Box<T>` 和其它类一样被反射：类型参数、上界、以及类型里出现 `T` 的成员。做不到的是**实例化**它：
`Box::class` 就是 `Box<*>`，返回 `T` 的成员没有具体类型可 cast，于是 `isInvokable == false`。

运行时也没有办法要「`Box<String>`」——这个请求本身就得写出类型实参，而 `KmpClasses` 处理的是类，不是实例化。

## 可空性与基本类型

元数据保留可空性，也保留 `Int` 与 `Int?` 的区别。它**不**保留 JVM 上 `Int` 与 `java.lang.Integer` 的区别
——写的是什么 Kotlin 类型，记的就是什么。装箱/拆箱是 JVM 实现细节，不会出现在元数据里。
