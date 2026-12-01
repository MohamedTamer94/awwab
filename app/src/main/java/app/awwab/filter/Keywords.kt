package app.awwab.filter

import android.content.Context

/** Loads the bundled keyword lists once per process. */
object Keywords {
    @Volatile private var matcher: KeywordMatcher? = null

    fun get(context: Context): KeywordMatcher = matcher ?: synchronized(this) {
        matcher ?: load(context).also { matcher = it }
    }

    private fun load(context: Context): KeywordMatcher {
        val a = context.applicationContext.assets
        fun list(name: String) = KeywordMatcher.parseList(a.open("keywords/$name").bufferedReader().readText())
        return KeywordMatcher(list("strong.txt"), list("words.txt"), list("phrases.txt"), list("help.txt"))
    }
}
