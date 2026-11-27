package io.github.shijianjs.kmp.reflect.demo

import io.github.shijianjs.ktjs.demo.nav.DemoMenu
import io.github.shijianjs.ktjs.demo.nav.Entry
import io.github.shijianjs.ktjs.demo.nav.Group
import io.github.shijianjs.ktjs.dom.element.createElement
import io.github.shijianjs.ktjs.dom.element.invoke
import io.github.shijianjs.kmp.reflect.demo.page.AnnotationsPage
import io.github.shijianjs.kmp.reflect.demo.page.ClassesPage
import io.github.shijianjs.kmp.reflect.demo.page.EnumsPage
import io.github.shijianjs.kmp.reflect.demo.page.InvocationPage
import io.github.shijianjs.kmp.reflect.demo.page.LimitsPage
import io.github.shijianjs.kmp.reflect.demo.page.NestedPage
import io.github.shijianjs.kmp.reflect.demo.page.ProxyPage
import io.github.shijianjs.kmp.reflect.demo.page.ResourcesPage

/**
 * The demo's pages — two groups, eight routes, one per capability — and where the site is published.
 *
 * The route ids double as the keys of `SiteTexts.pageTitles`, so a page's menu label and its heading
 * come from one place. Icons are Iconify names drawn in the sidebar; the sections themselves add no
 * icon, which keeps the navigation the only source of them.
 */
internal object SiteMenu {

    /** Shown next to the title in the navbar. */
    const val VERSION: String = "Kotlin 2.4.21"

    const val DOCS_URL: String = "https://shijianjs.github.io/kmp-reflect/"

    const val API_URL: String = "https://shijianjs.github.io/kmp-reflect/api/"

    const val SOURCE_URL: String = "https://github.com/shijianjs/kmp-reflect"

    /** The drawer's groups; ids are also the keys of `SiteTexts.groupTitles`. */
    object Groups {
        const val REFLECTION: String = "reflection"
        const val COMPILER: String = "compiler"
    }

    /** The routes; ids are also the keys of `SiteTexts.pageTitles`. */
    object Pages {
        const val CLASSES: String = "classes"
        const val INVOCATION: String = "invocation"
        const val PROXY: String = "proxy"
        const val RESOURCES: String = "resources"
        const val ANNOTATIONS: String = "annotations"
        const val ENUMS: String = "enums"
        const val NESTED: String = "nested"
        const val LIMITS: String = "limits"
    }

    /**
     * One `Group` instance per group, shared by every entry in it.
     *
     * `DemoMenu.groups` groups entries by the identity of their `Group`, so two equal-looking instances
     * would show up as two sections of the drawer.
     */
    private val reflection: Group = Group(Groups.REFLECTION, "lucide:boxes")

    private val compiler: Group = Group(Groups.COMPILER, "lucide:file-code")

    /** The demo's navigation, in the order the pages are shown. */
    val menu: DemoMenu = DemoMenu(
        listOf(
            Entry(Pages.CLASSES, reflection, "lucide:table") { ClassesPage.NAME() },
            Entry(Pages.INVOCATION, reflection, "lucide:play") { InvocationPage.NAME() },
            Entry(Pages.PROXY, reflection, "lucide:waypoints") { ProxyPage.NAME() },
            Entry(Pages.RESOURCES, compiler, "lucide:package") { ResourcesPage.NAME() },
            Entry(Pages.ANNOTATIONS, compiler, "lucide:tag") { AnnotationsPage.NAME() },
            Entry(Pages.ENUMS, compiler, "lucide:list") { EnumsPage.NAME() },
            Entry(Pages.NESTED, compiler, "lucide:folder-tree") { NestedPage.NAME() },
            Entry(Pages.LIMITS, compiler, "lucide:triangle-alert") { LimitsPage.NAME() },
        ),
    )
}
