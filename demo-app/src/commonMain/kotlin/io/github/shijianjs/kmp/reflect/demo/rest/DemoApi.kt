package io.github.shijianjs.kmp.reflect.demo.rest

import io.github.shijianjs.kmp.reflect.demo.framework.Body
import io.github.shijianjs.kmp.reflect.demo.framework.GET
import io.github.shijianjs.kmp.reflect.demo.framework.Header
import io.github.shijianjs.kmp.reflect.demo.framework.POST
import io.github.shijianjs.kmp.reflect.demo.framework.Path
import io.github.shijianjs.kmp.reflect.demo.framework.Query
import io.github.shijianjs.kmp.reflect.demo.framework.RemoteApi

/**
 * A remote API described as an interface, Feign style.
 *
 * The interface carries everything the client needs: the HTTP method and path on the function, the
 * role of each argument on the parameters. The opt-in is `@RemoteApi` — a marker two steps removed
 * from `@KmpReflect`, shipped by `demo-framework` — and the annotations come from the same module,
 * which is exactly how an application consumes a client library. The generated proxy forwards each
 * call to `FeignClient`.
 *
 * Trailing defaults are declared here, not on the proxy: the call site resolves them against this
 * declaration, so `api.user(7)` and `api.user(7, verbose = true)` both work through one override.
 */
@RemoteApi
public interface DemoApi {
    /** `GET /users/{id}?verbose=…` */
    @GET("/users/{id}")
    public suspend fun user(@Path("id") id: Int, @Query("verbose") verbose: Boolean = false): String

    /** `POST /users`, JSON body plus a trace header. */
    @POST("/users")
    public suspend fun create(@Body body: String, @Header("X-Trace") trace: String): String

    /** `GET /health` */
    @GET("/health")
    public suspend fun health(): String
}
