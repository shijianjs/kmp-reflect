# Resources

`kmp.reflect.resources` inlines files into the generated code. That is a build-time decision with
runtime consequences, so the limits are worth knowing before putting a directory in it.

## What is inlined

Each file becomes a `KmpResource`: the path relative to the configured directory, the MIME type, the
size, and the bytes as a Base64 literal. `KmpResources.all()` returns them; `byPath(path)` looks one up,
`allIn(directory)` groups them, `text(path)` decodes one as UTF-8.

| Property | Value |
| --- | --- |
| `path` | `/`-separated, relative to the directory you listed |
| `fileName` | last segment of the path |
| `directory` | everything before the last `/`, or `""` |
| `mimeType` | from Tika's database, with a small override table; see below |
| `size` | bytes, as decoded — not the Base64 length |
| `bytes` | decoded content; generated resources decode once into a lazy holder |
| `text()` | decoded bytes as UTF-8 |

## What it does not do

- **The original file is not packaged.** There is no asset on disk at runtime; if you also need the
  file for a web server, ship it separately.
- **No directories are described.** An empty directory contributes nothing, and there is no "list the
  children of this path" beyond filtering `all()` by prefix.
- **No lazy loading.** Every resource's bytes are part of the compiled artifact, whether you look them
  up or not. This is the reason to keep the directory small.
- **No re-encoding.** `text()` assumes UTF-8; a file in another encoding comes back as replacement
  characters. There is no option to override it.
- **No runtime additions.** The set is fixed at build time.

## MIME

The type is decided at build time by Tika, the same database a web server answers from, so formats the
hand-written table never had — `docx`, `odt`, `avif` — are covered. A small override table wins where
Tika disagrees or has no answer: `kt`, `mts`, `jsonl`, `toml`, `mjs`, `md`, `wasm`. Anything else falls
back to `application/octet-stream`.

The consequence of "build time" is that the value is a literal in the generated code: changing Tika's
version, or adding a file with the same extension, regenerates it, but nothing recomputes it at runtime.

## Size

A resource is Base64 in a Kotlin source file, which means it is roughly 1.33× the file size in the
artifact, before the compiler's own representation. Inlining a font collection or a video is possible
and usually wrong; a few hundred KB of JSON, icons or small assets is the intended scale.

There is no per-file size limit and no warning — the numbers above are the only signal you get.

## Paths

The directory you configure is the root: `resources.from(layout.projectDirectory.dir("data"))` with
`data/icons/star.svg` gives the path `icons/star.svg`. Listing several directories merges them, and a
duplicate path keeps the first one and warns during the build.
