package app.sonvra.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.account.google.GoogleSignInLaunch
import app.sonvra.account.google.YouTubeAccountRepository
import app.sonvra.core.domain.YouTubeAccountState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Thin account surface for Settings; the repository owns all token handling. */
@HiltViewModel
class YouTubeAccountViewModel @Inject constructor(
    private val accounts: YouTubeAccountRepository,
) : ViewModel() {

    val state: StateFlow<YouTubeAccountState> = accounts.state

    fun refresh() {
        viewModelScope.launch { accounts.refreshChannel() }
    }

    fun signInIntent(): Intent? = (accounts.signInIntent() as? GoogleSignInLaunch.Ready)?.intent

    fun cancelSignIn() {
        accounts.cancelSignIn()
    }

    fun signOut() {
        viewModelScope.launch { accounts.signOut() }
    }
}
