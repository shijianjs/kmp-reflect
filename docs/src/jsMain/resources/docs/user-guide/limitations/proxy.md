# Dynamic proxy

A proxy is a **generated class**, not a runtime construct: Kotlin/JS, Kotlin/Wasm and Kotlin/Native
have no `java.lang.reflect.Proxy`, so the processor writes one implementation per interface at build
time. What that means in practice:

- one proxy class per `@KmpReflect` interface, generated into the same module as the interface;
- the class is `internal`, reachable only through `KmpClass.newProxy`;
- it holds the `KmpClass` and the handler, and nothing else.

## When a proxy is generated

All of these must hold; otherwise `isProxyable` is `false`, `newProxy` throws, and the build log says
which rule failed.

| Requirement | Why |
| --- | --- |
| The declaration is an interface | A generated class cannot extend an arbitrary class with state. |
| It has at least one abstract function | Nothing to forward otherwise. |
| It declares **no properties**, concrete ones included | Forwarding a property needs a storage decision the proxy cannot make. |
| It is not generic itself | `class P : Crud<*>` is illegal Kotlin, and the members have no concrete return type. |
| Its inherited members reach a concrete type | A supertype reflected as `Repo<*>` leaves `T` in the signature. |
| No member is an extension function or has its own type parameters | The override could not be written. |

Inheritance is supported to any depth. A member inherited from `RemoteService` or from `Crud<User>` is
overridden too, using the type arguments the sub-interface supplies — see
[types](./types.md#inherited-members). A supertype reflected in **another module** now works as well: its
members are copied into the sub-interface's metadata instead of being linked, because the linked
metadata value is `internal` there.

## Suspend members

A `suspend` member keeps its modifier in the override and is routed to
`KmpInvocationHandler.invokeSuspend`. The default implementation of that method **throws**: a
synchronous handler cannot suspend, and blocking the caller's coroutine on it would hide the mistake.
Interfaces without `suspend` members keep working with the `fun interface` lambda form.

## The handler contract

| | `invoke` | `invokeSuspend` |
| --- | --- | --- |
| Called for | plain functions | `suspend` functions |
| `proxy` | the proxy instance | the proxy instance |
| `function` | the member's `KmpFunction`, signatures already substituted | same |
| `args` | positional, in declaration order, already cast | same |
| Return | cast to the declared return type by the proxy | same |
| For `Unit` | ignored | ignored |

`args` never carries a receiver: the proxy passes `this` as `proxy`. A vararg parameter arrives as a
single array element, exactly as declared.

## What a proxy does not do

- **No properties.** A `val` on the interface means no proxy at all, not a proxy without that member.
- **No `equals`, `hashCode`, `toString` interception.** The generated class inherits `Any`'s
  implementations, so identity comparison is reference comparison and `toString` prints the class name.
- **Default methods are not forwarded.** A function with a body in the interface runs as written; the
  proxy overrides abstract members only. Those bodies therefore run inside the proxy and cannot be
  intercepted — usually what you want, but worth knowing when a base interface validates its arguments.
- **`fun interface` SAM does not create a proxy.** `KmpProxy.create<T>` needs the metadata either way;
  the SAM form only exists for the handler.

## Cost

The proxy resolves each member's `KmpFunction` **once**, in a `Map` built in its constructor from
`KmpClass.allFunctions()`. Per-call cost is a map lookup plus the handler. Nothing scans at call time.
