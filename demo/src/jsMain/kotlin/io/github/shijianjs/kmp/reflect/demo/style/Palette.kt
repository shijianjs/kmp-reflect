package io.github.shijianjs.kmp.reflect.demo.style

import io.github.shijianjs.ktjs.vaadin.lumostyles.LumoCustomProperties
import web.cssom.Color
import web.cssom.functions.`var`
import web.cssom.functions.rgb

/**
 * The demo's palette, as Lumo tokens with a light fallback.
 *
 * The sections used to hard-code a dark page: their own colours, their own background. Inside the
 * shared shell they follow the theme switch instead, so every value is a Lumo custom property —
 * Lumo defines them on `:root` and flips them under `html[theme~="dark"]`, and custom properties are
 * inherited into shadow trees, which is how one switch repaints the sections without any of them
 * carrying a `[data-theme]` selector.
 *
 * The names say what the colour is *for*, not which token it happens to be: a section asks for
 * `hairline`, not for `--lumo-contrast-20pct`.
 */
internal val pageBackground: Color = `var`(LumoCustomProperties.BASE_COLOR, rgb(255, 255, 255))

internal val panel: Color = `var`(LumoCustomProperties.CONTRAST_5PCT, rgb(246, 247, 251))

internal val panelStrong: Color = `var`(LumoCustomProperties.CONTRAST_10PCT, rgb(236, 239, 244))

internal val bodyText: Color = `var`(LumoCustomProperties.BODY_TEXT_COLOR, rgb(35, 39, 45))

internal val mutedText: Color = `var`(LumoCustomProperties.SECONDARY_TEXT_COLOR, rgb(87, 98, 110))

internal val accent: Color = `var`(LumoCustomProperties.PRIMARY_TEXT_COLOR, rgb(0, 92, 207))

internal val okText: Color = `var`(LumoCustomProperties.SUCCESS_TEXT_COLOR, rgb(0, 116, 60))

internal val hairline: Color = `var`(LumoCustomProperties.CONTRAST_20PCT, rgb(223, 228, 234))

internal val selectedFill: Color = `var`(LumoCustomProperties.PRIMARY_COLOR_10PCT, rgb(236, 243, 255))

internal val okFill: Color = `var`(LumoCustomProperties.SUCCESS_COLOR_10PCT, rgb(232, 245, 233))

internal val mutedFill: Color = `var`(LumoCustomProperties.CONTRAST_10PCT, rgb(236, 239, 244))
