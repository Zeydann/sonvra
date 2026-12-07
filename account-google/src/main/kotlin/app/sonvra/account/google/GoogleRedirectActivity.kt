package app.sonvra.account.google

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * The OAuth redirect target. A custom scheme can only be delivered to an
 * exported component, so this looks reachable from any app; the repository
 * still requires the exact scheme, path, state and (when echoed) nonce before
 * it exchanges anything. Nothing is rendered: the activity finishes as soon as
 * the code has been handed to the repository.
 */
@AndroidEntryPoint
class GoogleRedirectActivity : ComponentActivity() {

    @Inject
    lateinit var accounts: YouTubeAccountRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            accounts.completeAuthorization(intent?.dataString)
            finish()
        }
    }
}
