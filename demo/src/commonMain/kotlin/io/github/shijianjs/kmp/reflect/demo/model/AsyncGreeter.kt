package io.github.shijianjs.kmp.reflect.demo.model

/**
 * A reflected interface mixing `suspend` and plain members.
 *
 * A plain `fun interface` cannot declare a `suspend` member, so this one is a regular interface; the
 * generated proxy overrides both kinds and routes them to the handler's matching entry point.
 *
 * The opt-in is [Api], a business annotation carrying `@KmpReflect`, not the library's annotation
 * directly — see [Api] for the chain.
 */
@Api
public interface AsyncGreeter {
    public suspend fun greet(name: String): String

    public fun greetingCount(): Int
}
