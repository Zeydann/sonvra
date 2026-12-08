package app.sonvra.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.GoogleSignInLaunch
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.core.domain.YouTubeAccountState
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Thin account surface for Settings; the repositories own all token and cookie handling. */
@HiltViewModel
class YouTubeAccountViewModel @Inject constructor(
    private val accounts: YouTubeAccountRepository,
    webSessionController: Optional<YouTubeWebSessionController>,
) : ViewModel() {

    private val webSessions: YouTubeWebSessionController? = webSessionController.orElse(null)

    val state: StateFlow<YouTubeAccountState> = accounts.state

    val webSessionState: StateFlow<YouTubeWebSessionState> =
        webSessions?.state ?: MutableStateFlow(YouTubeWebSessionState.SignedOut)

    fun onShown() {
        viewModelScope.launch { webSessions?.validate(force = false) }
    }

    fun refresh() {
        viewModelScope.launch { accounts.refreshChannel() }
        viewModelScope.launch { webSessions?.validate(force = true) }
    }

    fun onWebSignedIn() {
        viewModelScope.launch { webSessions?.onSignedIn() }
    }

    fun signInIntent(): Intent? = (accounts.signInIntent() as? GoogleSignInLaunch.Ready)?.intent

    fun cancelSignIn() {
        accounts.cancelSignIn()
    }

    fun signOut() {
        viewModelScope.launch { accounts.signOut() }
    }

    fun signOutWeb() {
        viewModelScope.launch { webSessions?.signOut() }
    }
}
