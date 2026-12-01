package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.demo.framework.Api

/** A resource the demo hands back; not reflected itself. */
public data class User(val id: Int, val name: String)

/**
 * A generic supertype, the shape a Repository or Feign client would share.
 *
 * The members are described with `T` here — that is what was written — and are not invokable, since
 * no call can cast the result to a type parameter. [UserApi] gets its own copy with `User` substituted.
 */
@Api
public interface Crud<T> {
    public suspend fun find(id: Int): T

    public suspend fun list(): List<T>
}

/**
 * The concrete side of the same hierarchy: `T` is `User` here, so every inherited member is re-typed
 * and callable, and the generated proxy covers all three abstract functions.
 */
@Api
public interface UserApi : Crud<User> {
    public suspend fun rename(id: Int, name: String): String
}
