package dev.spotube.jellyfin

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import net.swiftzer.semver.SemVer
import org.spotube.plugin_interfaces.host_apis.WebViewAPI
import org.spotube.plugin_interfaces.plugin_apis.core.CoreAPI
import org.spotube.plugin_interfaces.plugin_apis.core.PluginUpdateInfo

class JellyfinCore(
    private val client: JellyfinClient,
    private val webView: WebViewAPI,
    signedIn: Boolean,
) : CoreAPI {
    private val state = MutableStateFlow(signedIn)
    override val loggedInFlow: StateFlow<Boolean> = state.asStateFlow()
    override val requiresAuthentication = true

    override suspend fun checkPluginUpdates(currentVersion: SemVer): PluginUpdateInfo? = null

    override fun supportMarkdownText(currentVersion: SemVer): String =
        "Jellyfin is free software made by volunteers. [Support the project](https://jellyfin.org/contribute)."

    override suspend fun login() {
        // Spotube crashes if a page is opened while one is still open, so close any first
        // and from then on change the page in place.
        webView.exitWebView()
        var page: String? = signInPage()
        while (true) {
            val form = ask(page) ?: break
            page = null
            try {
                client.signIn(form.server, form.user, form.password)
                state.value = true
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = (e as? JellyfinException)?.message
                    ?: "Couldn't reach the server. Check the address, and that this device is on the same network."
                runCatching { webView.evaluateJavaScript(showError(why)) }
            }
        }
        webView.exitWebView()
    }

    /**
     * Waits for the form to be sent, first opening [page] if there is one. Null when the window
     * was closed instead.
     */
    private suspend fun ask(page: String?): SignInForm? = coroutineScope {
        val sent = async(start = CoroutineStart.UNDISPATCHED) { webView.postMessagesFlow().first() }
        if (page != null) webView.navigateToHTML(page)
        val closed = async { waitUntilClosed() }
        val message = select<String?> {
            sent.onAwait { it }
            closed.onAwait { null }
        }
        sent.cancel()
        closed.cancel()
        message?.let { runCatching { json.decodeFromString(SignInForm.serializer(), it) }.getOrNull() }
    }

    /**
     * Older Spotube versions don't say when the window is closed, so look for the page every
     * so often. Without this, closing it would leave "signing in" stuck.
     */
    private suspend fun waitUntilClosed() {
        withTimeoutOrNull(10 * 60_000L) {
            var seen = false
            var missed = 0
            var waited = 0
            while (missed < 3) {
                delay(1_000)
                waited++
                val there = runCatching { webView.evaluateJavaScript("document.getElementById('form') ? 1 : 0") }
                    .getOrNull() != null
                if (there) {
                    seen = true
                    missed = 0
                } else if (seen || waited > 20) {
                    missed++
                }
            }
        }
    }

    override suspend fun logout() {
        client.signOut()
        state.value = false
    }
}
