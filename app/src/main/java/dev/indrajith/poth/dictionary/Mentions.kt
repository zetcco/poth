package dev.indrajith.poth.dictionary

import dev.indrajith.poth.data.Entry
import dev.indrajith.poth.data.Scope

/** How often entries are named in the books, as their underlines would show. */
object Mentions {
    /** For each of [entries] that a book with [bookId] sees (its own and its shelf's), how often [texts], the book's, name it. */
    fun count(entries: List<Entry>, bookId: String, texts: Sequence<CharSequence>): Map<Long, Int> {
        val seen = entries.filter { it.scope != Scope.BOOK || it.scopeId == bookId }
        val matcher = Matcher(seen.flatMap { entry -> entry.terms.map { it to entry.id } })
        val counts = HashMap<Long, Int>()
        for (text in texts) {
            for (match in matcher.find(text)) {
                for (id in match.entries) counts[id] = (counts[id] ?: 0) + 1
            }
        }
        return counts
    }
}
