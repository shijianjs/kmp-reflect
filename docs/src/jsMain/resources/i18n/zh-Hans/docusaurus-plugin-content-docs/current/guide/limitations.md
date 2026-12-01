---
title: 限制
description: v0.1 做不到什么，以及后续计划。
---

# 限制

下面每一条都是决策而非疏漏；每条都写明了后果，便于判断是否影响你。

```mermaid
flowchart TD
    M["一个声明出来的成员"] --> Q1{"签名里有类型参数？"}
    Q1 -- 是 --> D["只描述，isInvokable = false"]
    Q1 -- 否 --> Q2{"suspend？"}
    Q2 -- 是 --> S["invokeSuspend，只能从协程里调"]
    Q2 -- 否 --> I["invoke / new 真正执行那个 Kotlin 函数"]
    M --> O["模型外：扩展成员、夹在中间的默认值、别的产物里的父类型"]
    O --> O2["扩展不反射 / 中间默认仍需全传 / 外部父类型只按名字匹配"]
```

## 模型

- **调用 `suspend` 函数必须在协程里。** suspend 函数会被描述，也能调用，但只能从协程内部通过
  `KmpFunction.invokeSuspend` 调用：生成的 lambda 带 `suspend` 修饰，给不出可交给调度器的同步入口。
  该 lambda 用的是标准库的 `suspend` 函数类型，不引入协程依赖。
- **不能泛型调用。** 签名含类型参数的函数或构造函数无法通过 `Any?` 实参调用，因为生成的调用点没有可
  转型的目标类型。它们会被描述。
- **`private` / `protected` 成员永远不进元数据。** 生成的元数据是类外的顶层文件，在里面调用它们无法编译。
  这类成员直接丢弃而不是只描述——`internal` 成员保留，因为生成文件与类在同一个模块。
- **没有扩展成员。** 扩展函数与扩展属性不参与反射；它们在字节码意义上也不是类的成员。
- **默认值只作用于尾部。** 尾部连续的默认参数可以省略（`new("Ada")`、`greet()`）；默认值在中间时，它之后
  的参数仍必须给，因为生成的调用是按位置传。命名参数式的“跳过中间”不建模。
- **父类型链接止于模块边界。** `reflectedSupertypes` 链接的是**同一模块内**参与反射的直接父类型（接口也算），
  `allReflectedSupertypes` 沿这条链上溯；`isSubclassOf(name)` 与 `allFunctions()` 也沿同一条链。来自其他产物的
  父类型只出现在 `supertypes` 里（那边的生成元数据是 `internal`）；需要跨已注册类按名字匹配时用
  `KmpClasses.implementing(name)`。未被反射的父类型上的成员不会出现在 `allFunctions()` 里。
- **注解是快照。** 值在编译期从源码读取；实参来自别处的表达式只有在它是字面量时才会被原样记录。

## 代理

- 仅接口、仅函数、无类型参数；`suspend` 成员已支持，走 handler 的挂起入口。继承来的成员只有在父接口
  同模块参与反射时才会被代理。准确规则见[动态代理](proxy.md)。
- 不转发任何属性，具体属性也不行 —— 不猜测存储方式就无法让编译器满意。

## 资源

- MIME 来自 Tika 的扩展名库，在构建期读取 —— 依赖只在处理器里，不进运行库。`kt`、`jsonl`、`toml` 这类
  Tika 不认识的扩展名由一张小覆盖表兜底；未知扩展名回退 `application/octet-stream`，`text()` 始终按
  UTF-8 解码。
- 资源目录尚未注册为增量输入，资源可能过期，需要 `--rerun-tasks`。

## 平台

- **reified 查找先比身份、再比名字。** `KmpClasses.of<T>()`、`annotatedWith<A>()`、`implementing(K::class)`
  在四个后端都能答，因为生成的元数据里记着每个类的 `KClass`。名字只负责精确：Kotlin/Native 只有简单名，
  同名的两个类在那里可能撞上；Kotlin/JS 与 Kotlin/Wasm 完全没有名字，这几个查找只比身份，`of(KClass)`
  得先把所有类建出来才能比较。元数据里始终带全限定名：手上有名字时用字符串重载（`byName`、
  `annotatedWith(name)`、`implementing(name)`）。
- **native 目标按构建宿主声明。** 本仓库只构建宿主能链接、能运行的那一个 native 目标（`mingwX64`、
  `linuxX64` 或 Apple 的那些）。消费别人发布的其它 native 目标 klib 没问题；自己构建则需要匹配的宿主。
- **Android 由 JVM 产物覆盖。** 目前没有 `androidTarget` 发布：Android 应用消费 JVM 变体，这也是运行库
  不碰 JDK 专属 API 的原因之一。

## API 面

- 注册是全局的，同名类后写覆盖先写；没有作用域隔离，`clear()` 主要供测试使用。
- `KmpInvocationHandler` 只拿到位置实参；命名参数、默认值、vararg 语义由调用方自己负责。

## v0.2 候选

1. Gradle 插件：把资源目录声明为 KSP 输入，并按目标（含所有已声明目标）自动配置选项。
2. 代理支持具体属性（由调用方提供 map 存储）。
3. `androidTarget` 发布，让 Android 消费方拿到自己的变体，而不是回落到 JVM 变体。
