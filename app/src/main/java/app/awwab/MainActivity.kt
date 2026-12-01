package app.awwab

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import app.awwab.ui.AwwabRoot

class MainActivity : ComponentActivity() {
    /** A screen another component asked us to open (e.g. the guard → protection setup). */
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) pendingRoute.value = intent.getStringExtra(EXTRA_ROUTE)
        val app = application as AwwabApp
        setContent {
            AwwabRoot(
                repository = app.settingsRepository,
                protection = app.protectionRepository,
                progress = app.progressRepository,
                pendingRoute = pendingRoute.value,
                onRouteHandled = { pendingRoute.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object {
        private const val EXTRA_ROUTE = "awwab.route"
        const val ROUTE_PROTECTION = "protection"
        const val ROUTE_URGE = "urge"

        /** «لحظة» with what started it already known (a [app.awwab.journal.Trigger] name), so the person need not say it. */
        fun urgeRoute(trigger: app.awwab.journal.Trigger): String = "$ROUTE_URGE?trigger=${trigger.name}"
        const val ROUTE_DISABLE = "disable"

        fun intent(context: Context, route: String? = null): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_ROUTE, route)
    }
}
