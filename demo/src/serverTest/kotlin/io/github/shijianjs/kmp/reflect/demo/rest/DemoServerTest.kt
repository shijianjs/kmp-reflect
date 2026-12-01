package io.github.shijianjs.kmp.reflect.demo.rest

import io.github.shijianjs.kmp.reflect.KmpReflection
import io.github.shijianjs.kmp.reflect.demo.DemoReflection
import io.github.shijianjs.kmp.reflect.demo.framework.feign
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO as ClientCio
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO as ServerCio
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The end-to-end half of the Feign example: a real Ktor server, a real socket, the proxied interface.
 *
 * The mock-engine assertions in `commonTest` prove the request is built correctly on every backend;
 * this proves the built request actually works against a server. It lives in `src/serverTest` because
 * Ktor ships a server engine for the JVM, for native and for Wasm/Node, but none for the browser —
 * the JS target here tests in Chromium, so it stays out of that one.
 *
 * The server is started and stopped inside the test rather than in `@BeforeTest`: only a coroutine
 * can ask a started engine for its port, and the suspending start/stop pair is the only one that
 * exists on every backend (`start` / `stop` go through `runBlocking`).
 */
class DemoServerTest {
    @Test
    fun `the proxied interface talks to a real server`() = runTest {
        KmpReflection.clear()
        KmpReflection.register(DemoReflection)

        val server = embeddedServer(ServerCio, port = 0, host = "127.0.0.1") {
            routing {
                get("/health") { call.respondText("ok") }
                get("/users/{id}") {
                    val id = call.parameters["id"].orEmpty()
                    val verbose = call.request.queryParameters["verbose"] == "true"
                    call.respondText("""{"id":$id,"verbose":$verbose}""", ContentType.Application.Json)
                }
                post("/users") {
                    val trace = call.request.headers["X-Trace"].orEmpty()
                    call.respondText(
                        """{"trace":"$trace","body":${call.receiveText()}}""",
                        ContentType.Application.Json,
                    )
                }
            }
        }
        // `start(wait = false)` is the blocking form and is not available on every backend (Wasm
        // throws); the suspending one works on all of them.
        server.startSuspend(wait = false)

        try {
            // `port = 0` asks the OS for a free port; the resolved connector is the only place it shows.
            val port = server.engine.resolvedConnectors().first().port
            val api = feign<DemoApi>(HttpClient(ClientCio), "http://127.0.0.1:$port")

            assertEquals("ok", api.health())
            // The trailing default travels as an argument: the proxy override has no defaults of its own.
            assertEquals("""{"id":7,"verbose":false}""", api.user(7))
            assertEquals("""{"id":7,"verbose":true}""", api.user(7, verbose = true))
            assertEquals("""{"trace":"t-1","body":{"name":"ada"}}""", api.create("""{"name":"ada"}""", "t-1"))
        } finally {
            // Same reason as `startSuspend`: the blocking form calls `runBlocking`, which JS and Wasm
            // do not have.
            server.stopSuspend(0, 0)
        }
    }
}
