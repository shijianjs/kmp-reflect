package io.github.shijianjs.kmp.reflect.demo.page.section.sections

import io.github.shijianjs.ktjs.dom.element.createElement
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementAdapter
import io.github.shijianjs.ktjs.dom.webcomponent.attachStyledShadow
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementReferenceAdapter
import io.github.shijianjs.ktjs.dom.element.invoke
import io.github.shijianjs.kmp.reflect.KmpClass
import io.github.shijianjs.kmp.reflect.KmpClasses
import io.github.shijianjs.kmp.reflect.demo.model.Person
import io.github.shijianjs.kmp.reflect.demo.page.lang.Translation
import io.github.shijianjs.kmp.reflect.demo.page.lang.PageTexts
import io.github.shijianjs.kmp.reflect.demo.page.section.OutputList
import io.github.shijianjs.kmp.reflect.demo.style.RESET
import web.dom.TagName

/**
 * `<kmp-invocation>`: constructs a `Person` and calls its members through the metadata, once.
 *
 * The values are fixed by the time the section is built; only their labels depend on the language, so
 * [applyCopy] rewrites the lines instead of repeating the reflective calls.
 */
internal class InvocationSection : CustomElementAdapter() {

    private val list = OutputList()

    /** `null` when the metadata is not registered, which also means there is nothing to show. */
    private val constructed: String?
    private val greetResult: String?
    private val ageAfterBirthday: String?

    init {
        val shadow = attachStyledShadow(RESET, OutputList.SHEET)
        shadow.appendChild(list.element)

        val personClass: KmpClass? =
            KmpClasses.byNameOrNull("io.github.shijianjs.kmp.reflect.demo.model.Person")
        val person = personClass?.constructor(3)?.new("Ada", 36, "hidden") as? Person
        if (person == null) {
            constructed = null
            greetResult = null
            ageAfterBirthday = null
        } else {
            constructed = "${person.name} (${person.age})"
            greetResult = personClass.function("greet", 1)?.invoke(person, "Hello") as? String
            val birthday = personClass.function("birthday", 0)?.invoke(person)
            // `age` is read back through its getter: the call above went through `birthday`.
            ageAfterBirthday = "${personClass.property("age")?.get(person)} (birthday -> $birthday)"
        }
        PageTexts.translations.bind(this) { applyCopy(it) }
    }

    private fun applyCopy(translation: Translation) {
        list.setLines(
            listOfNotNull(
                constructed?.let { value -> "${translation.constructed}: $value" } ?: translation.detailEmpty,
                greetResult?.let { value -> "${translation.called}: $value" },
                ageAfterBirthday?.let { value -> "${translation.propertyValue} age: $value" },
            ),
        )
    }

    companion object : CustomElementReferenceAdapter<InvocationSection>(InvocationSection::class.js, "kmp-invocation")
}

