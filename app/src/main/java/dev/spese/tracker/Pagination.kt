package dev.spese.tracker

/** Transactions shown on each page of the Transactions tab. */
internal const val TRANSACTIONS_PER_PAGE = 30

internal data class PageSlice<T>(
    val items: List<T>,
    /** Zero-based page actually shown, after clamping. */
    val page: Int,
    val pageCount: Int,
    val total: Int
)

/**
 * Returns one bounded page from an already filtered and ordered list.
 *
 * The Transactions tab already loads the active-currency ledger for totals,
 * duplicate detection, statistics and projections. Slicing that list keeps
 * this release away from a second DAO query whose ordering and filtering would
 * have to be kept in sync, while still bounding what the list composes.
 * A requested page outside the available range is clamped, so deleting the
 * last item on the final page moves back instead of showing an empty page.
 */
internal fun <T> paginate(items: List<T>, requestedPage: Int, pageSize: Int = TRANSACTIONS_PER_PAGE): PageSlice<T> {
    require(pageSize > 0)
    val pageCount = maxOf(1, (items.size + pageSize - 1) / pageSize)
    val page = requestedPage.coerceIn(0, pageCount - 1)
    val from = page * pageSize
    val to = minOf(items.size, from + pageSize)
    return PageSlice(items.subList(from, to), page, pageCount, items.size)
}
