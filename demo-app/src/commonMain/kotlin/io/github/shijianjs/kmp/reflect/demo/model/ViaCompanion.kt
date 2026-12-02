package io.github.shijianjs.kmp.reflect.demo.model

import io.github.shijianjs.kmp.reflect.KmpReflectable

/**
 * Opted in through its companion object rather than the class body.
 *
 * Reflection is a static property of a declaration, so the marker does not have to be implemented by
 * the class itself — a companion object carrying it reads better when the class has nothing else to
 * say about reflection.
 */
public class ViaCompanion {
    public companion object : KmpReflectable
}
