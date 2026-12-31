# Types

Metadata describes types by name. This page is about how far that description goes, and where it
stops being useful.

## What a type reference carries

`KmpTypeRef` holds the qualified name, the simple name, the kind (`CLASS`, `INTERFACE`, `ENUM`,
`ANNOTATION`, `TYPE_PARAMETER`), nullability, the generic arguments, the projection this reference was
written with, and a `KClass` when one exists on the target.

| Question | Answer |
| --- | --- |
| Is it `List<String>`? | Yes — arguments are recorded recursively. |
| Is it `List<*>` or `List<out T>`? | Yes — projection and variance are recorded per argument. |
| Is it a type alias? | No — the alias is expanded, you see the underlying type. |
| Is it a function type? | Yes, as `kotlin.Function1`, with arguments; parameter names are lost. |
| Is it an array of a nullable type? | Yes — `Array<String?>`. |
| Is it `Int` or `Int?`? | Yes — nullability is a flag. |

Nesting deeper than **8** levels is recorded as `Any?`, with a warning in the build log. That is a
guard against a pathological declaration, not a limit you should design around.

## Erasure

The `runtime` reference on a type is the erased class: `List<String>` carries `List::class`. So:

```kotlin
KmpClasses.of(Box::class).property("items")!!.type.isInstance(listOf("a"))   // true
```

is the strongest answer available — it can tell a `List` from a `String`, never a `List<String>` from
a `List<Int>`.

`isInstance` has one more rule, and it is deliberate: when the type is a **type parameter**, or has no
runtime class at all, it answers `true` rather than `false`. "I cannot prove otherwise" is not "no", and
a framework that treated it as `no` would reject valid calls on the JVM only, which is worse.

| Type | `isInstance(value)` |
| --- | --- |
| `String` | `value is String` |
| `String?` | `value == null \|\| value is String` |
| `List<String>` | `value is List<*>` |
| `List<*>` | `value is List<*>` |
| `T` (type parameter) | always `true` |
| A type with no `KClass` on this backend | always `true` |
| `null` for a non-null type | `false` |

## Inherited members

Two different things can be true of an inherited member, and the difference matters:

- **Linked.** When the supertype is reflected **in the same module** and is not generic, the member is
  reached through `reflectedSupertypes` and no copy exists. Its types are the ones written at the
  declaration site.
- **Copied.** When the supertype is generic (`Crud<T>`) or lives in another module, the member is
  re-typed into `inheritedFunctions` with the arguments the current class supplies:
  `Crud<User>` makes `find(id: Int): User`.

`allFunctions()` merges both, nearest declaration first, deduplicated by signature. The practical
consequence:

```kotlin
KmpClasses.of(UserApi::class).allFunctions().first { it.name == "find" }.returnType.qualifiedName
// "…model.User", not "T"
```

A type parameter that survives substitution — `Repo<T> : Crud<T>` reflected as `Repo<*>` — stays `T`,
and the member is described but not invokable.

## Sealed hierarchies

`sealedSubclassNames` lists the **direct** subclasses found in this module's source; `sealedSubclasses`
resolves the ones that were reflected, and `isSealed` is a shortcut for the modifier. Two limits:

- a subclass declared in **another module** is not in the list — the processor only walks the source it
  was given, so a split hierarchy looks smaller than it is;
- only direct subclasses are listed. Recurse through `sealedSubclasses` if you need the whole tree, and
  expect branches to stop where a module boundary is.

## Generics on the declaration itself

`Box<T>` is reflected like any other class: its type parameters, their bounds, and members whose types
mention `T`. What you cannot do is *instantiate* it: `Box::class` is `Box<*>`, so a member returning
`T` has no concrete type to cast to and reports `isInvokable == false`.

There is no way to ask for `Box<String>` at runtime — the request itself would have to name a type
argument, and `KmpClasses` works with classes, not with instantiations.

## Nullability and primitives

Metadata keeps nullability, and it keeps the difference between `Int` and `Int?`. It does **not** keep
the JVM's distinction between `Int` and `java.lang.Integer` — the Kotlin type is what was written.
Boxed and unboxed representations are a JVM implementation detail and never appear in metadata.
