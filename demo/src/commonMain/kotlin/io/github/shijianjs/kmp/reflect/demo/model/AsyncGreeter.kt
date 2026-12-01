package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.demo.annotations.Api

/**
 * A reflected interface mixing `suspend` and plain members.
 *
 * A plain `fun interface` cannot declare a `suspend` member, so this one is a regular interface; the
 * generated proxy overrides both kinds and routes them to the handler's matching entry point.
 *
 * The opt-in is [Api], a marker that comes from the `demo-annotations` module rather than from this
 * one — a library-provided annotation, the way a framework would ship it.
 */
@Api
public interface AsyncGreeter {
    public suspend fun greet(name: String): String

    public fun greetingCount(): Int
}
