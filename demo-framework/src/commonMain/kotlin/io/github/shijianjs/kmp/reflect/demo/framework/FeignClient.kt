package io.github.shijianjs.kmp.reflect.demo.framework

import io.github.shijianjs.kmp.reflect.KmpFunction
import io.github.shijianjs.kmp.reflect.KmpReflectException
import io.github.shijianjs.kmp.reflect.proxy.KmpInvocationHandler
import io.github.shijianjs.kmp.reflect.proxy.KmpProxy
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType

/**
 * A Feign-style client: every proxied call becomes an HTTP request.
 *
 * This is the shape the proxy is for — the interface is the API description, the handler is the
 * transport. The handler is stateless apart from the [HttpClient] and the base URL, so one instance
 * serves any number of proxies.
 *
 * `suspend` members suspend for real: the proxy routes them to [invokeSuspend], which awaits the
 * response inside the caller's coroutine.
 */
public class FeignClient(
    private val http: HttpClient,
    private val baseUrl: String,
) : KmpInvocationHandler {
    override fun invoke(proxy: Any?, function: KmpFunction, args: List<Any?>): Any? =
        throw KmpReflectException(
            "'${function.name}' is not a suspend member; this client only forwards suspend calls. " +
                "Declare the interface function as `suspend`.",
        )

    override suspend fun invokeSuspend(proxy: Any?, function: KmpFunction, args: List<Any?>): Any? {
        val spec = RequestSpec.of(function, args)
        val response = http.request(spec.url(baseUrl)) {
            method = HttpMethod.parse(spec.method)
            spec.headers.forEach { (name, value) -> header(name, value) }
            val payload = spec.body
            if (payload != null) {
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
        }
        return response.bodyAsText()
    }
}

/**
 * Creates a proxy of [T] that answers every `suspend` call over [http].
 *
 * The generic entry point is what keeps the transport free of business types: the framework knows how
 * to speak HTTP, the application owns the interface.
 */
public inline fun <reified T : Any> feign(http: HttpClient, baseUrl: String): T =
    KmpProxy.create<T>(FeignClient(http, baseUrl))
