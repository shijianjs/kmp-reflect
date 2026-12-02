package io.github.shijianjs.kmp.reflect.demo

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A minimal probe for a Kotlin/JS behaviour this project tripped over.
 *
 * `val Companion.probe` is plain Kotlin — no KSP, no generated metadata — so if this test hangs on
 * Kotlin/JS the problem is in the language/runtime, and if it passes the earlier hang came from
 * something else. Kept as a regression note rather than a permanent feature test.
 */
private class CompanionProbe {
    companion object
}

private val CompanionProbe.Companion.probe: String
    get() = "ok"

/** A second shape: the property reads an `internal` top-level `lazy`, like the generated metadata. */
private class LazyProbe {
    companion object
}

private val lazyValue: String by lazy { "lazy-ok" }

private val LazyProbe.Companion.probe: String
    get() = lazyValue

class CompanionExtensionProbeTest {
    @Test
    fun `an extension property on a companion object resolves`() {
        assertEquals("ok", CompanionProbe.probe)
    }

    @Test
    fun `an extension property on a companion object can read a lazy top-level value`() {
        assertEquals("lazy-ok", LazyProbe.probe)
    }
}
