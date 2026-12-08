package app.sonvra.ui.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import app.sonvra.R
import app.sonvra.account.google.YouTubeWebAuth
import app.sonvra.account.google.YouTubeWebSessionStore
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Google's own sign-in page in a hardened WebView, then the resulting cookie
 * session into the Keystore store.
 *
 * There is no JavaScript bridge, no form-field reading and no file access. The
 * activity never touches the password: it only waits until YouTube reports a
 * finished page and the cookie jar holds the two session cookies.
 */
@AndroidEntryPoint
class YouTubeLoginActivity : ComponentActivity() {

    @Inject
    lateinit var sessions: YouTubeWebSessionStore

    @Inject
    lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SonvraTheme(
                darkTheme = isSystemInDarkTheme(),
                dynamicColor = true,
                amoled = false,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    var noticeSeen by remember { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(Unit) {
                        noticeSeen = settings.settings.first().youtubeWebNoticeSeen
                    }
                    when (noticeSeen) {
                        null -> Unit
                        false -> ConsentDialog(
                            onAccept = {
                                lifecycleScope.launch { settings.setYoutubeWebNoticeSeen() }
                                noticeSeen = true
                            },
                            onDismiss = { finishWithCleanup(null) },
                        )
                        true -> YouTubeLoginScreen(
                            onBack = { finishWithCleanup(null) },
                            onLoaded = { webView, url ->
                                if (url != null && YouTubeWebAuth.hasSession(readCookies())) {
                                    complete(webView)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun readCookies(): String? {
        val manager = CookieManager.getInstance()
        manager.flush()
        val merged = buildMap {
            listOf(
                "https://accounts.google.com",
                "https://www.youtube.com",
                "https://music.youtube.com",
            ).forEach { url ->
                putAll(YouTubeWebAuth.parseCookies(manager.getCookie(url)))
            }
        }
        if (merged.isEmpty()) return null
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun complete(webView: WebView) {
        val cookies = readCookies()
        if (!YouTubeWebAuth.hasSession(cookies)) return
        sessions.save(cookies!!)
        setResult(RESULT_OK)
        finishWithCleanup(webView)
    }

    private fun finishWithCleanup(webView: WebView?) {
        webView?.apply {
            loadUrl("about:blank")
            clearHistory()
            clearCache(true)
            clearFormData()
        }
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
        WebViewDatabase.getInstance(this).clearFormData()
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        finish()
    }
}

@Composable
private fun ConsentDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.youtube_web_consent_title)) },
        text = { Text(stringResource(R.string.youtube_web_consent_body)) },
        confirmButton = {
            TextButton(onClick = onAccept) {
                Text(stringResource(R.string.youtube_web_consent_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeLoginScreen(
    onBack: () -> Unit,
    onLoaded: (WebView, String?) -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    val back = {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }
    BackHandler(onBack = back)
    Column(modifier = Modifier.safeDrawingPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SonvraSpacing.Small, vertical = SonvraSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            IconButton(onClick = back) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Text(
                text = stringResource(R.string.youtube_web_login_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
            )
        }
        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            factory = { context ->
                WebView(context).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setGeolocationEnabled(false)
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.saveFormData = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: android.webkit.WebResourceRequest,
                        ): Boolean {
                            val url = request.url.toString()
                            // Anything outside the sign-in hosts, or any non-HTTPS
                            // scheme, is dropped without handing it to an intent.
                            return !YouTubeWebAuth.urlAllowed(url)
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            onLoaded(view, url)
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube")
                }
            },
        )
    }
}
