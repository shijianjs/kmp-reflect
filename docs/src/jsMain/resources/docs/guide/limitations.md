---
title: Limitations
sidebar_position: 7
description: What v0.1 does not do, and what is planned.
---

# Limitations

Everything here is a decision, not an oversight; each entry names the consequence so you can tell
whether it affects you.

```mermaid
flowchart TD
    M["a declared member"] --> Q1{"its signature mentions a type parameter?"}
    Q1 -- yes --> D["described only, isInvokable = false"]
    Q1 -- no --> Q2{"suspend?"}
    Q2 -- yes --> S["invokeSuspend, only from inside a coroutine"]
    Q2 -- no --> I["invoke / new call the real Kotlin function"]
    M --> O["outside the model: extension members, a default in the middle,<br/>supertypes from another artifact"]
    O --> O2["extensions absent, middle defaults need every argument,<br/>foreign supertypes matched by name only"]
```

## Model

- **`suspend` invocation needs a coroutine.** A `suspend` function is described and callable, but only
  through `KmpFunction.invokeSuspend` from inside a coroutine: the generated lambda carries the
  `suspend` modifier, so there is no synchronous entry point to hand to a scheduler. The lambda type is
  standard library `suspend` — no coroutines dependency is added.
- **No generic invocation.** A function or constructor whose signature mentions a type parameter
  cannot be called through `Any?` arguments, because the generated call site has no type to cast to.
  It is described instead.
- **`private` and `protected` members are never reflected.** The generated metadata is a top-level file
  outside the class, so a call to either would not compile. They are dropped instead of described —
  `internal` members stay, because that file is in the same module.
- **No extension members.** Extension functions and properties are not reflected; they are not members
  of the class in the bytecode sense either.
- **Defaults are only applied at the tail.** A trailing run of parameters with defaults may be omitted
  (`new("Ada")`, `greet()`); a default in the middle keeps every parameter after it required, because
  the generated call is positional. Named-argument skipping is not modelled.
- **Supertype links stop at the module boundary.** `reflectedSupertypes` links the declared supertypes
  that were reflected in the *same module* (interfaces included), and `allReflectedSupertypes` walks
  that chain; `isSubclassOf(name)` and `allFunctions()` follow it too. A supertype from another
  artifact stays in `supertypes` only, because its generated metadata is `internal` there; use
  `KmpClasses.implementing(name)` to match by name across everything registered. Inherited members
  from an unreflected supertype are absent from `allFunctions()`.
- **Annotations are a snapshot.** Values are read from the source at compile time; an annotation whose
  argument is computed elsewhere is recorded as that expression's value only when it is a literal.

## Proxies

- Interfaces only, function-only, no type parameters; `suspend` members are supported and go through
  the handler's suspend entry point. Inherited members are proxied only when the supertype is reflected
  in the same module. See [Dynamic proxy](proxy.md) for the exact rule.
- No properties are forwarded in v0.1, not even concrete ones — a proxy cannot satisfy the compiler
  without also guessing their storage.

## Resources

- MIME types come from Tika's database, read at build time — the dependency stays in the processor and
  never reaches the runtime library. A small override table keeps `kt`, `jsonl`, `toml` and friends;
  unknown extensions fall back to `application/octet-stream`, and `text()` always decodes as UTF-8.
- Resource directories are not registered as incremental inputs yet, so a stale resource may require
  `--rerun-tasks`.

## Platforms

- **Reified lookups compare identity first, names second.** `KmpClasses.of<T>()`, `annotatedWith<A>()` and
  `implementing(K::class)` resolve on every backend, because the generated metadata records each class's
  `KClass`. A name only adds precision: Kotlin/Native exposes simple names, so two same-named classes can
  collide there; Kotlin/JS and Kotlin/Wasm expose none, so those lookups compare identity alone and
  `of(KClass)` has to build every class before it can compare. Metadata always carries the qualified
  name — use the string overloads (`byName`, `annotatedWith(name)`, `implementing(name)`) when you are
  starting from a name.
- **A native target is declared per build host.** This repository builds one native target that the
  host can link and run (`mingwX64`, `linuxX64` or the Apple ones). Consuming a published klib for
  another native target works; building one requires a matching host.
- **Android is covered by the JVM artifact.** There is no `androidTarget` publication yet: an Android
  application consumes the JVM variant, which is why the runtime has no JDK-only API.

## API surface

- Registration is global and last-write-wins per qualified name. There is no scoping, and `clear()`
  exists mainly for tests.
- `KmpInvocationHandler` gets positional arguments only; named arguments, defaults and varargs
  semantics are the caller's business.

## Candidates for v0.2

1. A Gradle plugin that declares resource directories as KSP inputs and wires the options per target,
   including looping over every declared target.
2. Proxy support for concrete properties (backed by a supplied map).
3. Recursive reflection of supertypes that belong to the same module.
4. An `androidTarget` publication, so Android consumers get a variant of their own instead of falling
   back to the JVM one.
