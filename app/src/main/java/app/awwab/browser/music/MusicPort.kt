package app.awwab.browser.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.mozilla.geckoview.WebExtension
import java.util.Base64

/**
 * One page frame's connection (music.js → browser.runtime.connectNative). Messages in:
 *  sb {id, mime}            a new audio SourceBuffer
 *  ap {id, b}               appended bytes (base64)
 *  ab {id} / ct {id, mime} / to {id, v}   abort, changeType, timestampOffset
 *  gone {id}                the SourceBuffer's MediaSource is gone
 *  ph {ids, time, playing, seeked}        the playhead of the video those buffers feed
 * Out: ready {id}, win {id, s, pcm}, err {id, why}.
 */
class MusicPort(private val context: Context, private val port: WebExtension.Port) : WebExtension.PortDelegate {
    private val main = Handler(Looper.getMainLooper())
    private val streams = HashMap<String, MusicStream>()
    @Volatile private var open = true

    init { port.setDelegate(this); Music.log("port connected") }

    private fun send(m: JSONObject) { main.post { if (open) port.postMessage(m) } }

    override fun onPortMessage(message: Any, port: WebExtension.Port) {
        val m = message as? JSONObject ?: return
        val id = m.optString("id")
        when (m.optString("t")) {
            "sb" -> {
                streams.remove(id)?.close()
                val engine = Music.engine(context) ?: run { send(JSONObject().put("t", "err").put("id", id).put("why", "model")); return }
                val s = MusicStream(id, m.optString("mime"), engine, ::send)
                streams[id] = s
                if (engine.readyWorkers > 0) s.engineReady()
                engine.failed?.let { s.engineFailed() }
            }
            "ap" -> streams[id]?.append(Base64.getDecoder().decode(m.optString("b")))
            "ab" -> streams[id]?.abort()
            "ct" -> streams[id]?.changeType(m.optString("mime"))
            "to" -> streams[id]?.timestampOffset(m.optDouble("v", 0.0))
            "gone" -> streams.remove(id)?.close()
            "log" -> Music.log("page " + m.optString("msg").take(300))
            "ph" -> {
                val ids = m.optJSONArray("ids") ?: return
                val time = m.optDouble("time", 0.0)
                val playing = m.optBoolean("playing")
                val seeked = m.optBoolean("seeked")
                for (i in 0 until ids.length()) streams[ids.optString(i)]?.playhead(time, playing, seeked)
            }
        }
    }

    override fun onDisconnect(port: WebExtension.Port) {
        open = false
        Music.log("port disconnected")
        streams.values.forEach { it.close() }
        streams.clear()
    }
}
