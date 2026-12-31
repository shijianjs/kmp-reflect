---
title: Dynamic proxy
sidebar_position: 4
description: Interfaces get a generated proxy class that forwards every call to your handler.
---

# Dynamic proxy

The JVM's `Proxy.newProxyInstance` does not exist on other targets. Here, the processor writes an
implementation of the interface instead — a real Kotlin class, compiled with your code.

## Requirements

A proxy is generated when **all** of these hold:

- the interface is reflected (`@KmpReflect` or `KmpReflectable`);
- it has at least one abstract function;
- it declares **no** properties at all — not even concrete ones;
- it is not generic itself — `class P : Crud<*>` is illegal, and its members have no concrete type;
- every inherited member reaches a concrete type — a generic supertype (`Crud<User>`) is substituted,
  but one reflected as `Repo<*>` leaves `T` in the signature;
- no member is an extension function or declares its own type parameters.

Inheritance works to any depth, from this module or from a dependency. The generated proxy overrides
the inherited members too, re-typed with the arguments the sub-interface supplies, and finds their
`KmpFunction` through `KmpClass.allFunctions()` — so the handler sees `find(id: Int): User`, not `T`.

```kotlin
@KmpReflect interface Crud<T> { suspend fun find(id: Int): T }
@KmpReflect interface RemoteService { suspend fun ping(): String }
@KmpReflect interface UserService : Crud<User>, RemoteService { suspend fun rename(id: Int, name: String) }

// The proxy for UserService covers find(Int): User, ping(): String and rename(Int, String).
```

A generic interface cannot be proxied itself; extend it with concrete arguments and proxy the
sub-interface. `docs/user-guide/limitations/proxy` lists every refusal with its reason.

When a condition fails, no proxy class is written, `KmpClass.isProxyable` is `false`, `newProxy` throws
`KmpReflectException`, and the processor prints a warning naming the reason.
```mermaid
flowchart LR
  I["@KmpReflect fun interface Greeter"] -->|"KSP at build time"| G["generated GreeterProxy<br/>(a real Kotlin class)"]
  G -->|"every call"| H["KmpInvocationHandler<br/>proxy, function, arguments"]
  H -->|"return value / exception"| C["caller"]
  I -->|"no proxy written"| N["KmpClass.isProxyable = false<br/>newProxy throws, processor warns"]
```

The proxy is compiled, not reflected: on targets without `Proxy.newProxyInstance` the call still goes
through a class the compiler checked.

## Using one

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

`KmpProxy.create<Greeter> { _, function, args -> … }` is the same thing without a lookup first.

The handler receives:

| Parameter | Meaning |
| --- | --- |
| `proxy` | the proxy instance, for `equals`/`toString`-style self reference |
| `function` | the `KmpFunction` the call maps to, with its metadata |
| `arguments` | positional arguments, already cast to the declared types |

Its return value is cast to the declared return type; a `Unit` function ignores it. A wrong type,
or a handler that returns `null` for a non-null return type, fails at the call site — the proxy does
not hide it.

## Suspend members

A `suspend` member keeps its modifier in the generated override and is forwarded to
`KmpInvocationHandler.invokeSuspend`, so the call suspends at the same point it would without a proxy.
That is what lets an interface describe a remote API, Feign-style:

```kotlin
@KmpReflect
interface Api {
    suspend fun user(id: Int): String
}

val api = KmpProxy.create<Api>(
    object : KmpInvocationHandler {
        override fun invoke(proxy: Any?, function: KmpFunction, args: List<Any?>) =
            error("this interface has no synchronous members")

        override suspend fun invokeSuspend(proxy: Any?, function: KmpFunction, args: List<Any?>): Any? =
            http.get("https://example.test/users/${args.single()}").bodyAsText()
    },
)
```

The default `invokeSuspend` throws instead of calling `invoke`: a synchronous handler cannot suspend,
and blocking the caller's coroutine on it would hide the mistake. SAM conversion for `fun interface`
still works for interfaces without `suspend` members, because the second method has a body.

A generated override cannot repeat default values (Kotlin forbids it), so a trailing default is
resolved by the call site against the interface declaration — the handler always receives every
argument.

## What a proxy is not

- Not a subclass factory: it implements interfaces only, and only for members the metadata describes.
- Not stateful: the proxy holds the handler and the reflected class, nothing else. Anything else lives
  in your handler's closure.
- Not a mock framework: no stubbing, no verification, no argument matchers. It is the mechanism; build
  the framework on top if you need one.
- Not eager: nothing is instantiated until `newProxy` is called.
