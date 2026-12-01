package io.github.shijianjs.kmp.reflect.demo.framework

/**
 * A column mapping, written with a use-site target in the demo: `@field:Column("animal_kind")`.
 *
 * The target is part of the information a framework needs — `@field:` and `@get:` are different
 * declarations — so it is recorded on the annotation instead of being flattened away.
 */
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Column(public val name: String)
