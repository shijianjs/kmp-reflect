package io.github.shijianjs.kmp.reflect.demo.page.section.sections

import io.github.shijianjs.ktjs.dom.css.cssSheet
import io.github.shijianjs.ktjs.dom.css.dsl.invoke
import io.github.shijianjs.ktjs.dom.element.createElement
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementAdapter
import io.github.shijianjs.ktjs.dom.webcomponent.CustomElementReferenceAdapter
import io.github.shijianjs.ktjs.dom.webcomponent.attachStyledShadow
import io.github.shijianjs.ktjs.vaadin.VaadinTagName
import io.github.shijianjs.ktjs.vaadin.grid.GridColumnElement
import io.github.shijianjs.ktjs.vaadin.grid.GridElement
import io.github.shijianjs.ktjs.vaadin.grid.GridEvents
import io.github.shijianjs.kmp.reflect.KmpClass
import io.github.shijianjs.kmp.reflect.KmpClasses
import io.github.shijianjs.kmp.reflect.demo.page.lang.PageTexts
import io.github.shijianjs.kmp.reflect.demo.page.lang.Translation
import io.github.shijianjs.kmp.reflect.demo.style.CODE_CLASS
import io.github.shijianjs.kmp.reflect.demo.style.DETAIL_HINT_CLASS
import io.github.shijianjs.kmp.reflect.demo.style.HINT_CLASS
import io.github.shijianjs.kmp.reflect.demo.style.RESET
import io.github.shijianjs.kmp.reflect.demo.style.hairline
import io.github.shijianjs.kmp.reflect.demo.style.mutedFill
import io.github.shijianjs.kmp.reflect.demo.style.mutedText
import io.github.shijianjs.kmp.reflect.demo.style.okFill
import io.github.shijianjs.kmp.reflect.demo.style.okText
import io.github.shijianjs.kmp.reflect.demo.style.panel
import kotlin.js.JsAny
import kotlin.js.unsafeCast
import web.cssom.Border
import web.cssom.CSSStyleSheet
import web.cssom.ClassName
import web.cssom.FontFamily
import web.cssom.LineStyle
import web.cssom.Margin
import web.cssom.Padding
import web.cssom.integer
import web.cssom.monospace
import web.cssom.pct
import web.cssom.px
import web.cssom.solid
import web.events.addEventHandler
import web.html.HTMLDivElement
import web.html.HTMLHeadingElement
import web.html.HTMLElement
import web.html.HtmlTagName

/**
 * `<kmp-classes>`: the class grid and the member panel under it.
 *
 * The table is a `<vaadin-grid>`: headers, rows, selection highlight and Lumo theming come from the
 * component. The grid holds the qualified names as items and looks the metadata up in each cell
 * renderer, so a language switch only updates the column headers, clears the cell cache and redraws
 * the detail panel — the items, and therefore the selected row, stay where they are.
 */
internal class ClassBrowser : CustomElementAdapter() {

    private var translation: Translation = PageTexts.translations.current

    private val classesByName: Map<String, KmpClass> =
        KmpClasses.all().associateBy { kmpClass -> kmpClass.qualifiedName }

    private val classItems: Array<JsAny> =
        classesByName.keys.map { name -> name.unsafeCast<JsAny>() }.toTypedArray()

    private val nameColumn: GridColumnElement = VaadinTagName.gridColumn.createElement {
        flexGrow = 3.0
        renderer = { root, _, model -> root.textContent = model.item?.unsafeCast<String>().orEmpty() }
    }

    private val kindColumn: GridColumnElement = VaadinTagName.gridColumn.createElement {
        flexGrow = 0.8
        renderer = { root, _, model ->
            root.textContent = classOf(model.item)?.kind?.name?.lowercase().orEmpty()
        }
    }

    private val membersColumn: GridColumnElement = VaadinTagName.gridColumn.createElement {
        flexGrow = 1.2
        renderer = { root, _, model ->
            val kmpClass = classOf(model.item)
            if (kmpClass != null) {
                root.textContent = translation.membersSummary(
                    kmpClass.constructors.size,
                    kmpClass.functions.size,
                    kmpClass.properties.size,
                )
            }
        }
    }

    private val annotationsColumn: GridColumnElement = VaadinTagName.gridColumn.createElement {
        flexGrow = 1.0
        renderer = { root, _, model ->
            val kmpClass = classOf(model.item)
            if (kmpClass != null) {
                root.textContent = kmpClass.annotations
                    .joinToString { annotation -> annotation.type.simpleName }
                    .ifEmpty { translation.noAnnotation }
            }
        }
    }

    private var selected: String? = null

    private val grid: GridElement = VaadinTagName.grid.createElement {
        allRowsVisible = true
        appendChild(nameColumn)
        appendChild(kindColumn)
        appendChild(membersColumn)
        appendChild(annotationsColumn)
        items = classItems
        addEventHandler(GridEvents.activeItemChanged) { event ->
            select(event.detail.value?.unsafeCast<String>())
        }
    }

    private val heading: HTMLHeadingElement = HtmlTagName.h3.createElement {
        classList.add(DETAIL_HEADING_CLASS)
    }

    private val detailBody: HTMLDivElement = HtmlTagName.div.createElement()

    private val detailPanel: HTMLDivElement = HtmlTagName.div.createElement {
        classList.add(DETAIL_CLASS)
        appendChild(heading)
        appendChild(detailBody)
    }

    init {
        val shadow = attachStyledShadow(RESET, BROWSER_SHEET)
        shadow.appendChild(grid)
        shadow.appendChild(detailPanel)
        PageTexts.translations.bind(this) { applyCopy(it) }
    }

    /** Column labels and the detail panel's copy; the grid re-renders its cells on the next pass. */
    private fun applyCopy(translation: Translation) {
        this.translation = translation
        nameColumn.header = translation.columnName
        kindColumn.header = translation.columnKind
        membersColumn.header = translation.columnMembers
        annotationsColumn.header = translation.columnAnnotations
        grid.clearCache()
        rebuildDetail()
    }

    private fun classOf(item: JsAny?): KmpClass? =
        item?.let { name -> classesByName[name.unsafeCast<String>()] }

    private fun select(qualifiedName: String?) {
        selected = qualifiedName
        grid.selectedItems =
            if (qualifiedName == null) {
                emptyArray()
            } else {
                arrayOf(qualifiedName.unsafeCast<JsAny>())
            }
        rebuildDetail()
    }

    /** Local collection rebuild: the panel is one node, and the selection is what changes it. */
    private fun rebuildDetail() {
        heading.textContent = translation.detailHeading
        val kmpClass = selected?.let { name -> classesByName[name] }
        if (kmpClass == null) {
            detailBody.replaceChildren(
                HtmlTagName.p.createElement {
                    classList.add(HINT_CLASS)
                    classList.add(DETAIL_HINT_CLASS)
                    textContent = translation.detailEmpty
                },
            )
            return
        }

        val list = HtmlTagName.ul.createElement {
            classList.add(MEMBER_LIST_CLASS)
        }
        kmpClass.functions.forEach { function ->
            list.appendChild(
                memberLine(
                    "fun ${function.name}(${function.parameters.joinToString { parameter -> "${parameter.name}: ${parameter.type.simpleName}" }}): ${function.returnType.simpleName}",
                    function.isInvokable,
                ),
            )
        }
        kmpClass.properties.forEach { property ->
            list.appendChild(
                memberLine(
                    "${if (property.isMutable) "var" else "val"} ${property.name}: ${property.type.simpleName}",
                    property.isReadable,
                ),
            )
        }
        kmpClass.constructors.forEach { constructor ->
            list.appendChild(
                memberLine(
                    "constructor(${constructor.parameters.joinToString { parameter -> "${parameter.name}: ${parameter.type.simpleName}" }})",
                    constructor.isInvokable,
                ),
            )
        }
        detailBody.replaceChildren(list)
    }

    private fun memberLine(label: String, invokable: Boolean): HTMLElement =
        HtmlTagName.li.createElement {
            classList.add(MEMBER_CLASS)
            classList.add(CODE_CLASS)
            textContent = label
            appendChild(
                HtmlTagName.span.createElement {
                    classList.add(BADGE_CLASS)
                    // Two states, two classes: the colour is static, so nothing here is inline.
                    classList.add(if (invokable) BADGE_OK_CLASS else BADGE_MUTED_CLASS)
                    textContent = if (invokable) translation.invokable else translation.notInvokable
                },
            )
        }

    companion object : CustomElementReferenceAdapter<ClassBrowser>(ClassBrowser::class.js, "kmp-classes") {

        /**
         * The browser's own rules for the detail panel and its member lines; the table itself is a
         * `<vaadin-grid>` and keeps its Lumo appearance.
         */
        private val BROWSER_SHEET: CSSStyleSheet = cssSheet {
            // The page body is a start-aligned vertical layout, so an auto-width host would shrink to
            // the grid's minimum content width; the browser fills the row it sits in.
            ":host" {
                width = 100.pct
            }

            // `all-rows-visible` makes the grid a start-aligned flex item as well; keep it full width.
            VaadinTagName.grid {
                width = 100.pct
            }

            CODE_CLASS {
                fontFamily = FontFamily.monospace
            }

            DETAIL_CLASS {
                marginTop = 14.px
                padding = Padding(14.px, 16.px)
                backgroundColor = panel
                border = Border(1.px, LineStyle.solid, hairline)
                borderRadius = 10.px
            }

            DETAIL_HEADING_CLASS {
                margin = Margin(0.px, 0.px, 8.px)
                fontSize = 15.px
                fontWeight = integer(600)
                color = mutedText
            }

            MEMBER_LIST_CLASS {
                margin = Margin(0.px, 0.px)
                paddingLeft = 18.px
                fontSize = 13.px
            }

            MEMBER_CLASS {
                marginBottom = 2.px
            }

            BADGE_CLASS {
                marginLeft = 8.px
                padding = Padding(1.px, 7.px)
                borderRadius = 999.px
                fontSize = 11.px
            }

            BADGE_OK_CLASS {
                backgroundColor = okFill
                color = okText
            }

            BADGE_MUTED_CLASS {
                backgroundColor = mutedFill
                color = mutedText
            }
        }

        /**
         * The browser's own class names: the member panel and its lines are selected only in this
         * file. `CODE_CLASS`, `HINT_CLASS` and `DETAIL_HINT_CLASS` are shared with the resources
         * section and the section shell, so they stay in `theme/Classes.kt`.
         */
        private val DETAIL_CLASS: ClassName = ClassName("detail")
        private val DETAIL_HEADING_CLASS: ClassName = ClassName("detail-heading")
        private val MEMBER_CLASS: ClassName = ClassName("member")
        private val MEMBER_LIST_CLASS: ClassName = ClassName("member-list")
        private val BADGE_CLASS: ClassName = ClassName("badge")
        private val BADGE_OK_CLASS: ClassName = ClassName("badge-ok")
        private val BADGE_MUTED_CLASS: ClassName = ClassName("badge-muted")
    }
}
