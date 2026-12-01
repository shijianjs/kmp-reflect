package io.github.shijianjs.kmp.reflect.demo.framework

import io.github.shijianjs.kmp.reflect.KmpFunction
import io.ktor.http.encodeURLParameter

/**
 * What one proxied call turns into: method, path, query, headers and body.
 *
 * The metadata-to-request step lives here rather than inside the handler so it can be asserted
 * without a coroutine — which is what lets the same assertions run on every target. [of] is the
 * whole "Feign" part: method and template come from the function's annotations, the substitution
 * targets from the parameter annotations.
 */
public class RequestSpec(
    public val method: String,
    public val path: String,
    public val query: Map<String, String> = emptyMap(),
    public val headers: Map<String, String> = emptyMap(),
    public val body: String? = null,
) {
    /** The full URL for this call against [baseUrl]. */
    public fun url(baseUrl: String): String = buildString {
        append(baseUrl.trimEnd('/'))
        append(if (path.startsWith('/')) path else "/$path")
        if (query.isNotEmpty()) {
            append('?')
            append(
                query.entries.joinToString("&") { (name, value) ->
                    "${name.encodeURLParameter()}=${value.encodeURLParameter()}"
                },
            )
        }
    }

    override fun toString(): String = "$method ${url("")}"

    public companion object {
        /** Maps [function] plus the arguments of one call onto a request. */
        public fun of(function: KmpFunction, arguments: List<Any?>): RequestSpec {
            val http = function.annotations.firstOrNull { annotation -> annotation.type.simpleName in HTTP_METHODS }
                ?: error("'${function.name}' has no HTTP method annotation")
            val template = http.string("path").orEmpty()
            var path = template
            val query = mutableMapOf<String, String>()
            val headers = mutableMapOf<String, String>()
            var body: String? = null

            function.parameters.forEach { parameter ->
                val value = arguments.getOrNull(parameter.index).asText()
                parameter.annotations.forEach { annotation ->
                    when (annotation.type.simpleName) {
                        "Path" -> {
                            val placeholder = annotation.string("name").orEmpty().ifEmpty { parameter.name }
                            path = path.replace("{$placeholder}", value)
                        }

                        "Query" -> {
                            val name = annotation.string("name").orEmpty().ifEmpty { parameter.name }
                            query[name] = value
                        }

                        "Header" -> headers[annotation.string("name").orEmpty().ifEmpty { parameter.name }] = value
                        "Body" -> body = value
                    }
                }
            }

            return RequestSpec(http.type.simpleName, path, query, headers, body)
        }

        private val HTTP_METHODS: Set<String> = setOf("GET", "POST")

        private fun Any?.asText(): String = this?.toString() ?: ""
    }
}
