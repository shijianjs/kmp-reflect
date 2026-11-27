package io.github.shijianjs.kmp.reflect.demo

import io.github.shijianjs.ktjs.demo.i18n.SiteTexts as Copy
import io.github.shijianjs.ktjs.dom.i18n.Langs
import io.github.shijianjs.ktjs.dom.i18n.Translations

/**
 * Every string the layout and the navigation show, one copy per language.
 *
 * The page content has its own table (`page/lang/Translation.kt`); this object is about the frame —
 * the site name, the menu buttons, and the title each route shows in the sidebar and the page header.
 * A route id is written once, in [SiteMenu.Pages]; both the menu and these tables read it from there.
 */
internal object SiteTexts {

    private val englishSite: Copy = Copy(
        i18nLang = Langs.EN,
        siteTitle = "kmp-reflect",
        langLabel = "English",
        languageLabel = "Language",
        themeLabel = "Theme",
        docsLabel = "Docs",
        siteDocsLabel = "Documentation",
        apiLabel = "API reference",
        sourceLabel = "GitHub",
        lightLabel = "Light",
        darkLabel = "Dark",
        systemLabel = "Follow browser",
        groupTitles = mapOf(
            SiteMenu.Groups.REFLECTION to "Reflection",
            SiteMenu.Groups.COMPILER to "Compiler output",
        ),
        pageTitles = mapOf(
            SiteMenu.Pages.CLASSES to "Reflected classes",
            SiteMenu.Pages.INVOCATION to "Constructing and invoking",
            SiteMenu.Pages.PROXY to "Dynamic proxy",
            SiteMenu.Pages.RESOURCES to "Inlined resources",
            SiteMenu.Pages.ANNOTATIONS to "Annotation scan",
            SiteMenu.Pages.ENUMS to "Enum entries",
            SiteMenu.Pages.NESTED to "Nested classes",
            SiteMenu.Pages.LIMITS to "Limits you can see here",
        ),
    )

    private val chineseSite: Copy = Copy(
        i18nLang = Langs.ZH_HANS,
        siteTitle = "kmp-reflect",
        langLabel = "中文",
        languageLabel = "语言",
        themeLabel = "外观",
        docsLabel = "文档",
        siteDocsLabel = "使用文档",
        apiLabel = "API 文档",
        sourceLabel = "GitHub 仓库",
        lightLabel = "亮色",
        darkLabel = "暗色",
        systemLabel = "跟随浏览器",
        groupTitles = mapOf(
            SiteMenu.Groups.REFLECTION to "反射能力",
            SiteMenu.Groups.COMPILER to "编译期产物",
        ),
        pageTitles = mapOf(
            SiteMenu.Pages.CLASSES to "已反射的类",
            SiteMenu.Pages.INVOCATION to "构造与调用",
            SiteMenu.Pages.PROXY to "动态代理",
            SiteMenu.Pages.RESOURCES to "内联资源",
            SiteMenu.Pages.ANNOTATIONS to "注解扫描",
            SiteMenu.Pages.ENUMS to "枚举项",
            SiteMenu.Pages.NESTED to "嵌套类",
            SiteMenu.Pages.LIMITS to "这里能看到的限制",
        ),
    )

    /** The layout's strings, one entry per registered language. */
    val translations: Translations<Copy> = Translations(englishSite, chineseSite)
}
