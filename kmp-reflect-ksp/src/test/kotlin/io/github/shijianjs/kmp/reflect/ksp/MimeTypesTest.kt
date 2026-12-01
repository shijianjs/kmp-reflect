package io.github.shijianjs.kmp.reflect.ksp

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The recorded MIME type is a literal in the generated code, so a wrong answer here is wrong in the
 * consumer's app. These assertions pin the types a resource directory actually holds, plus the
 * overrides Tika would answer differently.
 */
class MimeTypesTest {
    @Test
    fun `tika answers the common formats`() {
        assertEquals("image/png", MimeTypes.of("logo.png"))
        assertEquals("image/jpeg", MimeTypes.of("photo.jpg"))
        assertEquals("application/pdf", MimeTypes.of("guide.pdf"))
        assertEquals("application/json", MimeTypes.of("data.json"))
        assertEquals("text/html", MimeTypes.of("index.html"))
        assertEquals("application/zip", MimeTypes.of("bundle.zip"))
        assertEquals("application/gzip", MimeTypes.of("archive.gz"))
    }

    @Test
    fun `formats the hand-written table never had are covered`() {
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            MimeTypes.of("report.docx"),
        )
        assertEquals("application/vnd.oasis.opendocument.text", MimeTypes.of("notes.odt"))
        assertEquals("image/avif", MimeTypes.of("photo.avif"))
    }

    @Test
    fun `overrides win where tika disagrees`() {
        assertEquals("text/x-kotlin", MimeTypes.of("Main.kt"))
        assertEquals("application/x-ndjson", MimeTypes.of("events.jsonl"))
        assertEquals("application/toml", MimeTypes.of("gradle.toml"))
        assertEquals("text/javascript", MimeTypes.of("module.mjs"))
        assertEquals("text/markdown", MimeTypes.of("README.md"))
        assertEquals("application/wasm", MimeTypes.of("app.wasm"))
    }

    @Test
    fun `unknown and missing extensions fall back`() {
        assertEquals(MimeTypes.DEFAULT, MimeTypes.of("data.unknownext"))
        assertEquals(MimeTypes.DEFAULT, MimeTypes.of("Makefile"))
        assertEquals(MimeTypes.DEFAULT, MimeTypes.of(""))
    }
}
