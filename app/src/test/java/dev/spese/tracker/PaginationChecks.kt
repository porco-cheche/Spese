package dev.spese.tracker

fun paginationChecks() {
    val empty = paginate(emptyList<Int>(), requestedPage = 4)
    check(empty.items.isEmpty() && empty.page == 0 && empty.pageCount == 1 && empty.total == 0)

    val items = (1..65).toList()
    val first = paginate(items, requestedPage = 0)
    check(first.items == (1..30).toList() && first.page == 0 && first.pageCount == 3)
    val second = paginate(items, requestedPage = 1)
    check(second.items == (31..60).toList() && second.page == 1 && second.pageCount == 3)
    val last = paginate(items, requestedPage = 2)
    check(last.items == (61..65).toList() && last.page == 2 && last.pageCount == 3)

    // Exact page boundaries do not create a trailing empty page.
    check(paginate((1..30).toList(), 0).pageCount == 1)
    check(paginate((1..31).toList(), 1).items == listOf(31))

    // Out-of-range requests clamp at both ends; this is also the behaviour
    // after deletions shrink the list below the page being viewed.
    check(paginate(items, requestedPage = -2).page == 0)
    val shrunk = paginate((1..30).toList(), requestedPage = 2)
    check(shrunk.page == 0 && shrunk.items == (1..30).toList())

    println("OK: pagination checks (boundaries, clamping, shrinking list)")
}
