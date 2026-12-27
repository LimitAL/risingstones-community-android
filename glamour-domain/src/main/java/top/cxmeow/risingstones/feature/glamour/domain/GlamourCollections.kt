package top.cxmeow.risingstones.feature.glamour.domain

import java.text.BreakIterator
import java.util.Locale

const val GlamourFolderNameMaximumLength = 20

/** Counts user-perceived grapheme clusters (`BreakIterator.getCharacterInstance`), matching Swift `String.count`. */
fun glamourGraphemeLength(text: String): Int {
    if (text.isEmpty()) return 0
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    var count = 0
    while (iterator.next() != BreakIterator.DONE) {
        count += 1
    }
    return count
}

/** Optional collection management extension; existing GlamourService implementations remain valid. */
interface GlamourCollectionService : GlamourService {
    suspend fun updateFavoriteFolder(id: Int, name: String, isPublic: Boolean)
    suspend fun favoriteInFolder(id: Int, folderId: Int)
}
