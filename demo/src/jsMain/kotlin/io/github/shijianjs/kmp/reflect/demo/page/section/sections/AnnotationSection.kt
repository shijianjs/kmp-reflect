package io.github.shijianjs.kmp.reflect.demo.page.section.sections

import io.github.shijianjs.ktjs.dom.element.createElement
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementAdapter
import io.github.shijianjs.ktjs.dom.webcomponent.attachStyledShadow
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementReferenceAdapter
import io.github.shijianjs.ktjs.dom.element.invoke
import io.github.shijianjs.kmp.reflect.KmpClasses
import io.github.shijianjs.kmp.reflect.demo.page.lang.Translation
import io.github.shijianjs.kmp.reflect.demo.page.lang.PageTexts
import io.github.shijianjs.kmp.reflect.demo.page.section.OutputList
import io.github.shijianjs.kmp.reflect.demo.style.RESET
import web.dom.TagName

/**
 * `<kmp-annotations>`: classes carrying `@KmpRecord`, with the annotation's arguments from metadata.
 *
 * Matching happens by qualified name, so this section also demonstrates that annotation scanning
 * needs no runtime reflection at all.
 */
internal class AnnotationSection : CustomElementAdapter() {

    private val list = OutputList()

    private val lines: List<String>

    init {
        val shadow = attachStyledShadow(RESET, OutputList.SHEET)
        shadow.appendChild(list.element)

        val qualifiedName = "io.github.shijianjs.kmp.reflect.demo.model.KmpRecord"
        lines = KmpClasses.annotatedWith(qualifiedName).map { kmpClass ->
            val arguments = kmpClass.annotation(qualifiedName)?.arguments
                ?.entries
                ?.joinToString { (name, value) -> "$name=$value" }
                .orEmpty()
            "${kmpClass.simpleName}: $arguments"
        }
        PageTexts.translations.bind(this) { applyCopy(it) }
    }

    private fun applyCopy(translation: Translation) {
        list.setLines(lines.ifEmpty { listOf(translation.noAnnotation) })
    }

    companion object : CustomElementReferenceAdapter<AnnotationSection>(AnnotationSection::class.js, "kmp-annotations")
}

