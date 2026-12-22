package com.boox.day.vault

/**
 * The CSS snippet that hides BooxDay's ids in Obsidian's editor (Dec 2026): the `%%booxday…%%` and
 * `<!-- booxday:… -->` comments are out of sight except on the line being edited, so they can't be
 * deleted unseen. Reading view hides comments anyway. Written into the vault when missing only, so
 * the user's own changes stay and no settings file is rewritten for the vault's sync to carry
 * (LiveSync then asks Obsidian to restart). The user turns it on in Obsidian.
 */
object HiddenIdsSnippet {
    val PATH = listOf(".obsidian", "snippets", "booxday-hidden-config.css")

    const val CSS =
        "/* BooxDay's hidden ids: out of sight except on the line being edited */\n" +
            ".markdown-source-view.mod-cm6 .cm-line:not(.cm-active) .cm-comment {\n" +
            "  display: none;\n" +
            "}\n"
}
