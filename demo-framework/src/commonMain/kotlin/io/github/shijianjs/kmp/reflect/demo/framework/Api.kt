package io.github.shijianjs.kmp.reflect.demo.framework

import io.github.shijianjs.kmp.reflect.KmpReflect

/**
 * A business marker, the way `@Component` works in Spring: `@KmpReflect` sits on the annotation, and
 * every declaration carrying `@Api` is reflected without naming the library's annotation.
 *
 * This lives in `demo-framework`, so `demo-app`'s classes use a marker that comes from a
 * **dependency** — the arrangement a framework would ship. The processor reads each class's
 * annotations and follows the annotation's own declaration, so a marker from a jar works the same as
 * a local one; it cannot lean on `getSymbolsWithAnnotation`, which only sees the current compilation.
 *
 * The marker itself is not reflected: `@KmpReflect` on an annotation makes it a search target, not a
 * class to describe.
 */
@KmpReflect
@Target(AnnotationTarget.CLASS, AnnotationTarget.ANNOTATION_CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class Api

/**
 * A second level on top of [Api], the way `@Service` carries `@Component`.
 *
 * `@RemoteApi` is an `@Api`, and `@Api` is `@KmpReflect`, so the processor follows the chain and
 * reflects whatever carries this one.
 */
@Api
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class RemoteApi
