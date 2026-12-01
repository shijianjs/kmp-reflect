package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.demo.framework.Api

/**
 * A sealed hierarchy: the processor records its direct subclasses by walking this module's source.
 *
 * The list is "what this compilation knows". A subclass declared in another module is invisible — a
 * sealed type does not close over modules the way it closes over a file set.
 */
@Api
public sealed interface Outcome

/** The success branch. */
@Api
public data class Ok(public val value: String) : Outcome

/** The failure branch. */
@Api
public data class Failed(public val reason: String) : Outcome
