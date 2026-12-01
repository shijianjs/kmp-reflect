package io.github.shijianjs.kmp.reflect.demo.framework

/**
 * A minimal Feign-style annotation set.
 *
 * These are ordinary annotations: the processor records them on the reflected interface, and the
 * client reads them back from [io.github.shijianjs.kmp.reflect.KmpFunction.annotations] at call time.
 * Nothing here is JVM reflection — the same lookup works on Kotlin/JS, Kotlin/Wasm and native.
 *
 * Matching is done on the annotation's simple name. A real client would compare the qualified name
 * instead; the demo keeps it short because the set is closed.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class GET(public val path: String)

/** The `POST` counterpart of [GET]. */
@Target(AnnotationTarget.FUNCTION)
public annotation class POST(public val path: String)

/** A path segment: `{id}` in the template is replaced by this parameter. */
@Target(AnnotationTarget.VALUE_PARAMETER)
public annotation class Path(public val name: String = "")

/** A query parameter. The Kotlin name is used when [name] is empty. */
@Target(AnnotationTarget.VALUE_PARAMETER)
public annotation class Query(public val name: String = "")

/** A request header. */
@Target(AnnotationTarget.VALUE_PARAMETER)
public annotation class Header(public val name: String)

/** The request body, sent as JSON text. */
@Target(AnnotationTarget.VALUE_PARAMETER)
public annotation class Body
