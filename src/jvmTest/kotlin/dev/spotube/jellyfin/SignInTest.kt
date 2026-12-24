package dev.spotube.jellyfin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.spotube.plugin_interfaces.host_apis.Cookie
import org.spotube.plugin_interfaces.host_apis.WebViewAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Behaves like Spotube's window, including refusing to open a second page over the first. */
private class Window : WebViewAPI {
    var open = false
    var opened = 0
    val messages = MutableSharedFlow<String>()
    val scripts = mutableListOf<String>()

    override fun navigateTo(url: String) = error("unused")
    override fun navigateToHTML(html: String) {
        check(!open) { "WebView is already open" }
        open = true
        opened++
    }
    override suspend fun getCookies(url: String) = emptyList<Cookie>()
    override suspend fun evaluateJavaScript(script: String): String? {
        if (!open) return null
        scripts += script
        return "1"
    }
    override fun urlChangeFlow(): Flow<String> = emptyFlow()
    override fun webviewCreatedFlow(): Flow<Unit> = emptyFlow()
    override fun postMessagesFlow(): Flow<String> = messages
    override fun exitWebView() { open = false }
}

class SignInTest {
    @Test
    fun `a mistake is shown on the open page and closing it gives up`() = runBlocking {
        val window = Window()
        val core = JellyfinCore(JellyfinClient(Http(), Storage(), "test"), window, false)
        val signingIn = launch { core.login() }
        while (window.messages.subscriptionCount.value == 0) yield()
        // Nothing listens on port 1.
        window.messages.emit("""{"server":"127.0.0.1:1","user":"a","password":"b"}""")
        while (window.scripts.none { "textContent" in it }) yield()
        assertEquals(1, window.opened)
        window.open = false
        signingIn.join()
        assertFalse(core.loggedInFlow.value)
    }

    @Test
    fun `starting again works after a page was left open`() = runBlocking {
        val window = Window().apply { open = true }
        val core = JellyfinCore(JellyfinClient(Http(), Storage(), "test"), window, false)
        val signingIn = launch { core.login() }
        while (window.opened == 0) yield()
        assertTrue(window.open)
        window.open = false
        signingIn.join()
    }
}
