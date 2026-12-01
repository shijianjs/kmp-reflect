package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.KmpReflect

/**
 * A business marker, the way `@Component` works in Spring: `@KmpReflect` sits on the annotation, and
 * every declaration carrying `@Api` is reflected without naming the library's annotation.
 *
 * The marker itself is not reflected — putting `@KmpReflect` on an annotation makes it a search
 * target, not a class to describe.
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
