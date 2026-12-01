package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.demo.framework.Api

/**
 * A base interface, reflected in this module so a sub-interface can inherit from it.
 *
 * The proxy generated for [UserService] overrides `ping` as well: the member comes from here, its
 * metadata lives in this interface's own generated value, and the proxy reaches it through
 * `KmpClass.allFunctions()`. A supertype reflected in *another* module would be refused, because its
 * metadata value is `internal` there.
 */
@Api
public interface RemoteService {
    public suspend fun ping(): String
}

/** Extends [RemoteService]: the generated proxy covers both interfaces' abstract members. */
@Api
public interface UserService : RemoteService {
    public suspend fun user(id: Int): String
}
