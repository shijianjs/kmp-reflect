package io.github.shijianjs.kmp.reflect.ksp

import org.apache.tika.metadata.Metadata
import org.apache.tika.metadata.TikaCoreProperties
import org.apache.tika.mime.MimeTypes as TikaMimeTypes
import org.apache.tika.parser.ParseContext

/**
 * Maps a file extension to the MIME type recorded in the inlined resource.
 *
 * The table itself comes from Tika, which is the database a web server answers from too, so the
 * recorded type is right for the formats a resource directory actually holds — office documents,
 * archives, fonts, media — without this file growing one entry at a time. Tika does not name every
 * extension this project cares about (`kt`, `jsonl`, `toml`), so [OVERRIDES] answers first and
 * [DEFAULT] covers the rest.
 *
 * The lookup runs inside the processor, so nothing of Tika ships with the runtime library.
 */
internal object MimeTypes {
    /** Types Tika answers differently, or not at all, that resources here still use. */
    private val OVERRIDES: Map<String, String> = mapOf(
        "kt" to "text/x-kotlin",
        "kts" to "text/x-kotlin",
        "jsonl" to "application/x-ndjson",
        "ndjson" to "application/x-ndjson",
        "toml" to "application/toml",
        "mjs" to "text/javascript",
        "md" to "text/markdown",
        "wasm" to "application/wasm",
    )

    const val DEFAULT: String = "application/octet-stream"

    // Tika parses its XML database on first use; one instance serves the whole processor run.
    private val tika: TikaMimeTypes by lazy { TikaMimeTypes.getDefaultMimeTypes() }

    /**
     * The MIME type for [fileName], guessed from its extension.
     *
     * Detection goes through Tika's `Detector` with the file name, not `forName(extension)`: the
     * latter only answers patterns registered verbatim and returns `application/octet-stream` for a
     * bare `png`.
     */
    fun of(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        OVERRIDES[extension]?.let { return it }
        if (extension.isEmpty()) return DEFAULT
        val metadata = Metadata().apply { set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName) }
        val detected = runCatching { tika.detect(null, metadata, ParseContext()) }.getOrNull() ?: return DEFAULT
        // `MediaType.toString()` carries parameters too (`text/plain; charset=UTF-8`); the recorded
        // value is the bare type.
        return detected.toString().substringBefore(';').trim().takeIf { it != DEFAULT } ?: DEFAULT
    }
}
