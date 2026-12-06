package app.sonvra.core.data.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Pause and Cancel from the download notification. `goAsync` keeps the process
 * alive until the repository writes finish, so tapping Cancel immediately after
 * the system tried to kill the app still lands.
 */
@AndroidEntryPoint
class DownloadActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var queue: DownloadQueue

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_PAUSE -> queue.pauseAll()
                    ACTION_CANCEL -> queue.cancelAll()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "app.sonvra.action.DOWNLOAD_PAUSE"
        const val ACTION_CANCEL = "app.sonvra.action.DOWNLOAD_CANCEL"
    }
}
