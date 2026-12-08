package app.sonvra.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.GoogleSignInLaunch
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.account.google.YouTubeWebSessionStore
import app.sonvra.core.domain.YouTubeAccountState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Thin account surface for Settings; the repository owns all token handling. */
@HiltViewModel
class YouTubeAccountViewModel @Inject constructor(
    private val accounts: YouTubeAccountRepository,
    private val webSessions: YouTubeWebSessionStore,
) : ViewModel() {

    val state: StateFlow<YouTubeAccountState> = accounts.state

    private val _webSignedIn = MutableStateFlow(webSessions.isSignedIn())
    val webSignedIn: StateFlow<Boolean> = _webSignedIn.asStateFlow()

    fun refresh() {
        viewModelScope.launch { accounts.refreshChannel() }
        _webSignedIn.value = webSessions.isSignedIn()
    }

    fun signInIntent(): Intent? = (accounts.signInIntent() as? GoogleSignInLaunch.Ready)?.intent

    fun cancelSignIn() {
        accounts.cancelSignIn()
    }

    fun signOut() {
        viewModelScope.launch { accounts.signOut() }
    }

    fun signOutWeb() {
        webSessions.clear()
        _webSignedIn.value = false
    }
}
