package com.labteto.dshmobile.core.pocket

/** Wire-only client guidance. It never changes the user's local draft, attachments or command routes. */
object PocketPromptPolicy {
    private const val MARKER = "\n\n<pocket-client-v1>\n"
    private const val END = "\n</pocket-client-v1>"
    private const val LOCALE = "Default response locale: "
    private val languageTag = Regex("[A-Za-z0-9-]{2,45}")

    fun enrich(text: String, locale: String, phoneRuntime: Boolean): String {
        if (text.trimStart().startsWith('/')) return text
        val language = locale.takeIf(languageTag::matches)?.takeUnless { it.equals("und", true) } ?: "en"
        return buildString {
            append(text)
            append(MARKER)
            appendLine(LOCALE + language)
            appendLine("For user-facing replies, file prose and questions use this locale unless the user requests another language. Preserve original spellings of professional terms, product names, acronyms, code, identifiers, commands and paths. Keep progress out of the final reply.")
            if (phoneRuntime) {
                appendLine("For a requested presentation, Word document, PDF report, or Excel spreadsheet, prefer the built-in offline renderer if the requested format is supported. Run: node /opt/pocket-documents/create.mjs --help to see the schema. Write a small JSON spec matching the help, then render the requested file in the current project. Follow normal tool approval; never bypass a denied operation.")
            }
            append("When creating a file, produce the real requested format, verify it exists and is not empty, and report only the deliverable (no source XML, temp files or folder links). If the present tool is available, present each verified file through it. Otherwise after verifying a terminal-created deliverable, emit one stdout line POCKET_ARTIFACT: <project-relative path> per final file, not in the reply. Never report a file that was not successfully built.")
            append(END)
        }
    }

    /** Old/other clients can still read the original prompt + preference if they show raw events. */
    fun displayed(text: String): String {
        if (!text.endsWith(END)) return text
        val start = text.lastIndexOf(MARKER)
        if (start < 0 || !text.startsWith(LOCALE, start + MARKER.length)) return text
        return text.substring(0, start)
    }
}
