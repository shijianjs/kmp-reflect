# Processor

The processor is not a runtime component: everything below happens while compiling, and what ships is
plain Kotlin source that the compiler then treats like any other code.

## What it can see

| Visible | Why |
| --- | --- |
| Declarations in this module's source sets | KSP runs per compilation, over source files |
| Declarations from dependencies, as symbols | they resolve, and their annotations can be read |
| Annotations on those dependency declarations | this is what makes a marker from a jar work |
| Types, type arguments, nullability, bounds | all part of the symbol model |

| Invisible | Why |
| --- | --- |
| Classes in a dependency that are already compiled and opted in there | no source to generate from; that module's own processor run already emitted their metadata |
| Anything on the classpath that was never opted in | there is no discovery step — no package scanning |
| Runtime state: instances, actual generic arguments | not available at compile time by definition |

One consequence is worth stating plainly because it differs from Spring: a marker annotation **can**
live in a dependency (the walk starts at each source class's annotations and follows the annotation's
own declaration), but a *class* in a dependency cannot be pulled into this module's metadata. Each
module describes its own declarations.

## Where the output lands

One file per declaration, plus one registry object per module, per target:

```
build/generated/ksp/<target>/<target>Main/kotlin/…/KmpReflect_…_Person.kt
build/generated/ksp/<target>/<target>Main/kotlin/…/…Registry.kt
build/generated/ksp/<target>/<target>Main/kotlin/…/KmpProxy_…_Greeter.kt   (when proxyable)
```

`commonMain` never receives generated code — there is no such compilation for KSP. The practical
effects:

- In a module that also has tests, `commonTest` can name generated symbols only because it is compiled
  together with one target's output; the IDE, which resolves `commonTest` against the common view,
  shows them as unresolved. Put the reflected declarations in their own module and consume the registry
  as an ordinary dependency instead.
- `nativeMain` is compiled before a target's own source set, so an `expect`/`actual` bridge that names
  generated symbols has to put the `actual` in `<target>Main`, not in `nativeMain`.

## Incremental behaviour

Per-class metadata is written as an isolating output tied to its source file, so editing one class
regenerates that class only. The registry and the proxies are aggregating: a new class, or a change to
an interface's member list, reprocesses them.

`inheritedFunctions` reads the declarations of supertypes, including ones from dependencies. That is
why a change in a dependency's public surface should be treated as a change to this module too; the
generated code is regenerated when the dependency resolves differently, but KSP cannot see inside a
binary dependency's source.

## Configuration

| Option | Default | Meaning |
| --- | --- | --- |
| `kmp.reflect.registry` | `"<module>:<Name>Reflection"` | Qualified name of the generated module object. |
| `kmp.reflect.module` | the Gradle module name | Value reported by `KmpReflection.register` bookkeeping. |
| `kmp.reflect.resources` | unset | Directories inlined as `KmpResource`s; comma separated. |
| `kmp.reflect.visibility` | `all` | `all` reflects `internal` too; `public` skips it. |
| `kmp.reflect.processorProject` | unset | Only for this repository: the processor is built from source. |

## Requirements

- The processor is a **KSP2** processor. KSP1 is not supported.
- It must be applied to every target you want metadata for; the Gradle plugin does that, and skips test
  compilations and the common-metadata compilation on purpose.
- The version of the processor has to match the version of `kmp-reflect-core` on the runtime classpath:
  the generated code calls `KmpClass` constructors by name.
