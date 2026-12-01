package io.github.shijianjs.kmp.reflect.demo.rest

import io.github.shijianjs.kmp.reflect.demo.annotations.RemoteApi
import io.github.shijianjs.kmp.reflect.proxy.KmpProxy
import io.ktor.client.HttpClient

/**
 * A remote API described as an interface, Feign style.
 *
 * The interface carries everything the client needs: the HTTP method and path on the function, the
 * role of each argument on the parameters. The opt-in is `@RemoteApi` — a business annotation two
 * steps removed from `@KmpReflect` — which is all the processor needs to record both, and the
 * generated proxy forwards each call to [FeignClient].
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

/** Creates the proxy that implements [DemoApi] over [http]. */
public fun demoApi(http: HttpClient, baseUrl: String): DemoApi =
    KmpProxy.create<DemoApi>(FeignClient(http, baseUrl))
