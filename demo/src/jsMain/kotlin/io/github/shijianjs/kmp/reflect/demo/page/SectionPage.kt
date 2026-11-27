package io.github.shijianjs.kmp.reflect.demo.page

import io.github.shijianjs.ktjs.demo.page.DemoPage
import io.github.shijianjs.kmp.reflect.demo.page.lang.PageTexts
import io.github.shijianjs.kmp.reflect.demo.page.lang.Translation
import web.html.HTMLElement

/**
 * Base of the eight one-section pages: the frame's title and summary for the route, then the block
 * that demonstrates it.
 *
 * The eight sections used to share one long page, each carrying its own heading. They are one page
 * each now, so the heading lives in the page header — a subclass hands in its strings and its block
 * from `init`. The frame's two strings are registered on the page itself, so a language switch
 * rewrites them in place; the block does the same for the nodes it owns.
 *
 * The block is built once, when the route is first shown; the shell caches the page, so a trip to
 * another route and back finds the same component with its state (a selected row, an opened detail)
 * intact.
 */
internal open class SectionPage : DemoPage() {

    /** Hands the page its content: one block, plus the two strings the header reads. */
    protected fun show(
        block: HTMLElement,
        heading: (Translation) -> String,
        hint: (Translation) -> String,
    ) {
        PageTexts.translations.bind(this) { copy ->
            setTitle(heading(copy))
            setSummary(hint(copy))
        }
        body.append(block)
    }
}
