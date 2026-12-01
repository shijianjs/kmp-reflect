package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.demo.framework.Api
import io.github.shijianjs.kmp.reflect.demo.framework.Column

/**
 * A base class with a constructor property, used to show that `allProperties()` reaches the
 * inheritance chain while `properties` stays at what this class declares.
 *
 * `kind` carries a use-site-targeted annotation: `@field:` lands on the backing field, which is a
 * different declaration from `@get:` or a bare annotation.
 */
@Api
public open class Animal(@field:Column("animal_kind") public val kind: String)

/** Declares nothing itself; `kind` is only visible through `allProperties()`. */
@Api
public class Dog : Animal("dog")

/**
 * A class holding an extension function.
 *
 * The receiver type is recorded (`extensionReceiver`), but the function is not invokable: a member
 * extension has two receivers — this instance and the `User` — and `KmpFunction.invoke` only carries
 * one. A top-level extension would be callable, but top-level declarations are not part of this model.
 */
@Api
public class TextExtensions {
    public fun User.toLabel(): String = "$id: $name"
}
