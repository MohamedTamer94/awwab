package app.awwab.journal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Append-only private journal. Lives in app storage; never backed up or sent anywhere. */
class JournalRepository(private val file: File) {
    private val lock = Mutex()
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    @Volatile private var loaded = false

    suspend fun load() = lock.withLock { loadLocked() }

    private suspend fun loadLocked() {
        if (loaded) return
        _entries.value = withContext(Dispatchers.IO) {
            if (file.exists()) file.readLines().mapNotNull(JournalCodec::decode) else emptyList()
        }
        loaded = true
    }

    suspend fun add(entry: Entry) = lock.withLock {
        loadLocked()
        withContext(Dispatchers.IO) { file.appendText(JournalCodec.encode(entry) + "\n") }
        _entries.value = _entries.value + entry
    }

    /** Replaces the latest entry matching [match] (e.g. finishing an urge started earlier), else adds. */
    suspend fun upsertLast(entry: Entry, match: (Entry) -> Boolean) = lock.withLock {
        loadLocked()
        val list = _entries.value.toMutableList()
        val i = list.indexOfLast(match)
        if (i >= 0) list[i] = entry else list += entry
        withContext(Dispatchers.IO) { file.writeText(list.joinToString("") { JournalCodec.encode(it) + "\n" }) }
        _entries.value = list
    }

    /** Debug builds only. */
    suspend fun clear() = lock.withLock {
        withContext(Dispatchers.IO) { file.delete() }
        _entries.value = emptyList()
        loaded = true
    }
}
