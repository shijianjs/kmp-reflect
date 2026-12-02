# Reflection model

What the generated metadata describes, what it leaves out, and what calling through it guarantees.

## Opt-in

A declaration is described when it carries `@KmpReflect`, implements `KmpReflectable`, carries an
annotation that (directly or through a chain) carries `@KmpReflect`, or declares a companion object
that implements `KmpReflectable` — reflection is a static property, so the marker does not have to sit
on the class body. The marker annotation can come from a dependency. See
[Getting started](../getting-started.md) for the forms.

Everything else in the module is invisible to `KmpClasses`, and there is no way to ask for a class by
name that was not opted in — including `Any`, `String`, or anything from the standard library.

## Which declarations

| Declaration | Described? | Notes |
| --- | --- | --- |
| Class, interface, object, enum, annotation class | yes, when opted in | annotation classes are described only if opted in *as classes*; a marker annotation is skipped |
| Companion object | yes, pulled in with its class | has its own `KmpClass` |
| Nested class | only when opted in itself | nesting is recorded in the name, not in the hierarchy |
| `data class` component functions | yes | they are ordinary functions; there is no flag saying "synthetic" |
| Top-level functions and properties | **no** | they belong to a file, and a file is not a `KmpClass` |
| Local and anonymous classes | **no** | KSP sees them, but there is nothing to name them by |
| Lambdas, function values | **no** | they are values, not declarations |
| Type aliases | **no** | the alias is expanded everywhere a type is recorded |

## Members

A `KmpClass` describes its **declared** members; inherited ones are reached through
`reflectedSupertypes` or, when that link cannot work, through `inheritedFunctions` (see
[types](./types.md#inherited-members)). Neither route describes members of a supertype that was never
reflected.

| Member | Carried |
| --- | --- |
| Function | name, return type, parameters (name, type, vararg flag, default flag, annotations), type parameters, modifiers, annotations, visibility, `suspend` flag, invokability, invoker, **extension receiver** (for a member extension) |
| Property | name, type, mutability, modifiers, annotations, visibility, getter/setter invoker, **primary-constructor parameter index** when the property is declared by one |
| Constructor | parameters as above |
| Annotation | type, literal arguments, **use-site target** (`field`, `get`, `param`, …) or `null` when none was written |
| Type parameter | name, bounds, variance |

What is **not** carried:

- **Default values.** Only `hasDefault` is recorded. A call must pass every argument; a proxy override
  cannot repeat the defaults, so the call site has to fill them in.
- **Annotation instances.** Only the annotation type and its literal arguments are recorded; you cannot
  obtain an instance, and `@Repeatable` collapses into separate entries.
- **Parameter annotations of a function type argument** — nested function types are recorded as types,
  and their parameter names are lost.
- **`@JvmName`, `@JsName` and other platform renames** — the Kotlin name is what you get.
- **KDoc, line numbers, source files.**

## Visibility

`public` declarations are always reflected. `internal` ones are reflected when
`kmp.reflect.visibility = all`, which is the default; with `public` they are skipped.

`private` and `protected` members are **never** reflected, and this is a hard limit rather than a
missing feature: metadata is a top-level file outside the class, so a call to a private member from
there would not compile, and the generated code could not reference it at all.

## Calling

`KmpFunction.invoke` and `KmpProperty.get` are generated lambdas, not runtime reflection. They check
nothing they cannot check at compile time:

| Situation | Result |
| --- | --- |
| Receiver of the wrong type | `ClassCastException` from the generated cast |
| Return value of the wrong type | `ClassCastException` at the cast site |
| `null` returned for a non-null return type | `NullPointerException` where the value is assigned |
| Non-null argument for a nullable parameter | accepted; only a null for a non-null parameter fails |
| `suspend` function through `invoke` | `KmpReflectException`, use `invokeSuspend` |
| Generic member (`List<T>`, `T`) | recorded, **not** invokable |
| Member extension function | receiver recorded, **not** invokable: it has two receivers (the class and the extension target) and the invoker carries one |
| Abstract function | no invoker exists — there is no body to call |

An invokable function round-trips the receiver through the declared class, so an object of a subclass
works, and so does one wrapped in a class that implements the interface by delegation.

## Zero-lookup access

A class that declares a **companion object** also gets a generated accessor:

```kotlin
val Person.Companion.kmpClass: KmpClass get() = …   // use it as `Person.kmpClass`
```

It returns the class's own metadata value directly — no registry call, no name resolution, no scan.
A class without a companion object gives no expression to hang the property on, so there you use
`KmpClasses.of(Person::class)`, which is a map lookup on every backend.

## Values and types

Metadata says what a type *is* by name, never what an instance holds. Anything that needs the runtime
class is answered by the `runtime` reference recorded on the type, which is erased — see
[types](./types.md).
