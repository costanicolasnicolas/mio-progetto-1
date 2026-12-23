package it.voxlibro.app.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String?,
    val format: String,
    val cover: String?,
    val addedAt: Long,
    val lastPlayedAt: Long = 0,
    val totalChars: Long = 0,
    val chapterCount: Int = 0,
    val chapter: Int = 0,
    /** Posizione di lettura in caratteri: resta valida anche cambiando voce o divisione dei segmenti. */
    val charPos: Int = 0,
    val offsetMs: Long = 0,
    val readChars: Long = 0,
    val finished: Boolean = false,
    val ready: Boolean = false,
) {
    val progress get() = if (finished) 1f else if (totalChars == 0L) 0f else (readChars.toFloat() / totalChars).coerceIn(0f, 1f)
}

@Entity(tableName = "chapters", primaryKeys = ["bookId", "idx"], foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)])
data class Chapter(val bookId: Long, val idx: Int, val title: String, val chars: Int, val startChars: Long)

@Entity(tableName = "bookmarks", foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)], indices = [Index("bookId")])
data class Bookmark(@PrimaryKey(autoGenerate = true) val id: Long = 0, val bookId: Long, val chapter: Int, val charPos: Int, val snippet: String, val createdAt: Long)

@Entity(tableName = "history", foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)], indices = [Index("bookId")])
data class HistoryItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val bookId: Long, val startedAt: Long, val listenedMs: Long, val chapterTitle: String)

data class HistoryRow(val id: Long, val bookId: Long, val title: String, val startedAt: Long, val listenedMs: Long, val chapterTitle: String)

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE ready = 1 ORDER BY MAX(lastPlayedAt, addedAt) DESC") fun all(): Flow<List<Book>>
    @Query("SELECT * FROM books WHERE ready = 1 ORDER BY MAX(lastPlayedAt, addedAt) DESC") suspend fun allNow(): List<Book>
    @Query("SELECT * FROM books WHERE id = :id") fun watch(id: Long): Flow<Book?>
    @Query("SELECT * FROM books WHERE id = :id") suspend fun get(id: Long): Book?
    @Query("SELECT * FROM books WHERE ready = 0") suspend fun incomplete(): List<Book>
    @Insert suspend fun insert(b: Book): Long
    @Update suspend fun update(b: Book)
    @Query("DELETE FROM books WHERE id = :id") suspend fun delete(id: Long)
    @Query("UPDATE books SET chapter=:chapter, charPos=:charPos, offsetMs=:offsetMs, readChars=:read, lastPlayedAt=:now, finished=:finished WHERE id=:id")
    suspend fun position(id: Long, chapter: Int, charPos: Int, offsetMs: Long, read: Long, now: Long, finished: Boolean)

    @Insert suspend fun insertChapter(c: Chapter)
    @Query("SELECT * FROM chapters WHERE bookId = :id ORDER BY idx") suspend fun chapters(id: Long): List<Chapter>

    @Insert suspend fun addBookmark(b: Bookmark)
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun deleteBookmark(id: Long)
    @Query("SELECT * FROM bookmarks WHERE bookId = :id ORDER BY chapter, charPos") fun bookmarks(id: Long): Flow<List<Bookmark>>

    @Insert suspend fun addHistory(h: HistoryItem): Long
    @Query("UPDATE history SET listenedMs = :ms WHERE id = :id") suspend fun listened(id: Long, ms: Long)
    @Query("SELECT h.id, h.bookId, b.title, h.startedAt, h.listenedMs, h.chapterTitle FROM history h JOIN books b ON b.id = h.bookId WHERE h.listenedMs > 5000 ORDER BY h.startedAt DESC LIMIT 200") fun history(): Flow<List<HistoryRow>>
    @Query("DELETE FROM history") suspend fun clearHistory()
}

@Database(entities = [Book::class, Chapter::class, Bookmark::class, HistoryItem::class], version = 1)
abstract class Db : RoomDatabase() {
    abstract fun books(): BookDao
    companion object {
        fun open(c: Context) = Room.databaseBuilder(c, Db::class.java, "voxlibro.db").build()
    }
}
