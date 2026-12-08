package dev.mizarc.waystonewarps.domain.skins

/** What a button in a Bedrock skin/pack form does. */
enum class FormButtonKind { BACK, SEARCH, PREV, NEXT, ENTRY }

/** One button of a form page. [entryIndex] is the index into the full entry list for [FormButtonKind.ENTRY]. */
data class FormSlot(val kind: FormButtonKind, val entryIndex: Int? = null)

/**
 * Button order of the Bedrock pack and skin forms. A form cannot grey a button out, so previous/next only appear
 * when there is somewhere to go. Order of a page:
 * back, search (when [layout] is asked to reserve it), previous, next, the entries, previous, next.
 * The previous/next pair is repeated after the entries so a long page needs no scrolling back up.
 * Entries are cut into pages of [PAGE_SIZE], which keeps a page well inside what a form can show.
 */
object SkinFormLayout {
    const val PAGE_SIZE = 21

    fun pageCount(entries: Int, pageSize: Int = PAGE_SIZE): Int =
        if (entries <= 0) 1 else (entries + pageSize - 1) / pageSize

    fun layout(entries: Int, page: Int, pageSize: Int = PAGE_SIZE, searchSlot: Boolean = false): List<FormSlot> {
        val pages = pageCount(entries, pageSize)
        val current = page.coerceIn(0, pages - 1)
        val nav = buildList {
            if (current > 0) add(FormSlot(FormButtonKind.PREV))
            if (current < pages - 1) add(FormSlot(FormButtonKind.NEXT))
        }
        val first = current * pageSize
        val last = minOf(entries, first + pageSize)
        return buildList {
            add(FormSlot(FormButtonKind.BACK))
            if (searchSlot) add(FormSlot(FormButtonKind.SEARCH))
            addAll(nav)
            for (index in first until last) add(FormSlot(FormButtonKind.ENTRY, index))
            addAll(nav)
        }
    }
}
