package io.github.shijianjs.kmp.reflect.demo.rest

import io.github.shijianjs.kmp.reflect.KmpClasses
import io.github.shijianjs.kmp.reflect.KmpFunction
import io.github.shijianjs.kmp.reflect.KmpReflectException
import io.github.shijianjs.kmp.reflect.KmpReflection
import io.github.shijianjs.kmp.reflect.KmpTypeRef
import io.github.shijianjs.kmp.reflect.demo.DemoReflection
import io.github.shijianjs.kmp.reflect.demo.framework.FeignClient
import io.github.shijianjs.kmp.reflect.demo.framework.RequestSpec
import io.github.shijianjs.kmp.reflect.demo.framework.feign
import io.github.shijianjs.kmp.reflect.demo.model.Greeter
import io.github.shijianjs.kmp.reflect.proxy.KmpProxy
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Drives the Feign-style client against a mock engine.
 *
 * `commonTest`, so the same assertions run on the JVM, in Node (JS), in Node (Wasm) and on the
 * host's native target: the proxy, the metadata lookup and the annotation reading are exactly the
 * parts that differ per backend, and nothing here touches the network.
 */
class FeignClientTest {
    @BeforeTest
    fun register() {
        KmpReflection.clear()
        KmpReflection.register(DemoReflection)
    }

    /** Records every request the mock engine sees, so a test can assert on it. */
    private class Recorder {
        val requests: MutableList<HttpRequestData> = mutableListOf()

        val client: HttpClient = HttpClient(
            MockEngine { request ->
                requests += request
                respond(
                    content = """{"echo":"${request.url.encodedPath}"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )
    }

    @Test
    fun `path and query annotations become the request url`() = runTest {
        val recorder = Recorder()
        val api = feign<DemoApi>(recorder.client, "http://api.test")

        assertEquals("""{"echo":"/users/7"}""", api.user(7, verbose = true))

        val request = assertNotNull(recorder.requests.singleOrNull())
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("http://api.test/users/7?verbose=true", request.url.toString())
    }

    @Test
    fun `a trailing default is applied at the call site`() = runTest {
        val recorder = Recorder()

        feign<DemoApi>(recorder.client, "http://api.test").user(42)

        // The proxy override declares no defaults; the interface's default fills the argument in
        // before the call reaches it.
        assertEquals("http://api.test/users/42?verbose=false", recorder.requests.single().url.toString())
    }

    @Test
    fun `body and header annotations reach the request`() = runTest {
        val recorder = Recorder()

        feign<DemoApi>(recorder.client, "http://api.test").create("""{"name":"ada"}""", "trace-1")

        val request = recorder.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/users", request.url.encodedPath)
        assertEquals("trace-1", request.headers["X-Trace"])
        assertEquals("application/json", request.body.contentType?.withoutParameters().toString())
    }

    @Test
    fun `a synchronous member is refused by the transport`() = runTest {
        val recorder = Recorder()
        // `Greeter.greet` is not `suspend`, so it reaches `invoke` — the transport answers HTTP
        // from a coroutine only and says so instead of blocking a call.
        val greeter = KmpProxy.create<Greeter>(FeignClient(recorder.client, "http://api.test"))

        val error = assertFailsWith<KmpReflectException> { greeter.greet("world") }

        assertTrue(assertNotNull(error.message).contains("not a suspend member"))
        assertNull(recorder.requests.singleOrNull())
    }

    @Test
    fun `a function without an http annotation is rejected`() {
        val error = assertFailsWith<IllegalStateException> {
            RequestSpec.of(KmpFunction("health", KmpTypeRef("kotlin.String")), emptyList())
        }

        assertEquals("'health' has no HTTP method annotation", error.message)
    }

    @Test
    fun `the metadata keeps the annotations the client reads`() {
        val user = assertNotNull(KmpClasses.of(DemoApi::class).function("user", 2))

        assertEquals("GET", user.annotations.single().type.simpleName)
        assertEquals("/users/{id}", user.annotations.single().string("path"))
        assertEquals(
            listOf("Path", "Query"),
            user.parameters.map { parameter -> parameter.annotations.single().type.simpleName },
        )
    }
}
