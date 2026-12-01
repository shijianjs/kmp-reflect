# Limits, in one place

A library is defined as much by what it refuses to do as by what it does. This section is the refusal
list for `kmp-reflect`; read it before designing a framework on top, because several of the limits
below are deliberate and will not change.

Three different things live here, and telling them apart saves a lot of guessing:

| Kind | Meaning | Will it change? |
| --- | --- | --- |
| **By design** | The model does not describe it at all — there is no data to query. | Only with a new model, i.e. a major version. |
| **Not yet** | The mechanism exists; the version you have does not cover the case. | Yes, possibly in a minor release. |
| **Platform** | Kotlin itself does not provide the information. | No — work around it. |

| Page | Answers |
| --- | --- |
| [Reflection model](./reflection.md) | Which declarations are described, what a member carries, and what `invoke` guarantees. |
| [Dynamic proxy](./proxy.md) | Which interfaces get a proxy, how inheritance and generics behave, the handler contract. |
| [Types](./types.md) | Erasure, type parameters, projections, `isInstance`, and how substitution works. |
| [Processor](./ksp.md) | What KSP sees, where the output lands, incremental behaviour, cross-module cases. |
| [Resources](./resources.md) | Inlined files: MIME, encoding, size, path layout. |
| [Platforms](../platforms.md) | What each backend answers for a `KClass`. Kept on its own page. |

## Three questions to ask before building on this

1. **Do I need a name, or a class?** Names are metadata and always available. The `KClass` behind a
   declaration is available too, but a *reverse* lookup starting from a `KClass` behaves differently
   per backend — see [platforms](../platforms.md).
2. **Do I need the type, or an instance?** Metadata carries type descriptions, never values.
   Validation that needs `is T` only works where the type is neither erased nor generic — see
   [types](./types.md).
3. **Do I need declarations the processor never saw?** Then no: metadata only describes declarations
   in source sets the processor ran for. See [processor](./ksp.md).

## What "not supported" looks like at runtime

The library never returns wrong data. When it cannot answer, it either refuses to generate the thing
(no proxy class, with a warning in the build log) or answers with the widened truth (`true` from
`isInstance` when the type is erased, an empty list from a lookup that proves nothing). If you are
looking for a silent `false` or a `null` where a value belongs, you will not find one.
