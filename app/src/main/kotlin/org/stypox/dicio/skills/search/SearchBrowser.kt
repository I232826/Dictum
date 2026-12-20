package org.stypox.dicio.skills.search

import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import org.stypox.dicio.R
import org.stypox.dicio.util.ConnectionUtils
import org.stypox.dicio.util.ShareUtils
import kotlin.coroutines.resume

private const val LITE_SEARCH_URL = "https://lite.duckduckgo.com/lite/?q="
private const val BROWSER_SEARCH_URL = "https://duckduckgo.com/?q="

/**
 * Fork: a small embedded browser for searches, used when DuckDuckGo refuses the app's own request.
 * It starts on DuckDuckGo's real (lite) page; if that asks for a captcha, the user solves it like
 * in any browser. Results open inside the panel too, and everything can be driven by voice
 * (see [BrowserControlSkill]).
 *
 * There is only one WebView, shared by all conversation bubbles: only the bubble that currently
 * "owns" it ([ownerId]) shows it, older ones show a short note. This keeps the page (and its
 * scroll position and history) alive when a voice command adds a new bubble below, and when the
 * conversation list disposes off-screen bubbles.
 */
object SearchBrowser {
    private var webView: WebView? = null
    private var contextWrapper: MutableContextWrapper? = null
    private var pendingUrl: String? = null
    private var appliedDark: Boolean? = null

    /** the last searched query, used by "open in browser" when no page is shown */
    var lastQuery: String? = null
        private set

    /** id of the bubble that shows the panel; 0 when the panel is closed */
    var ownerId by mutableLongStateOf(0L)
        private set
    private var lastId = 0L

    var loading by mutableStateOf(false)
        private set

    val isOpen: Boolean get() = ownerId != 0L

    @Volatile
    private var currentHost: String? = null

    /** whether the panel shows a DuckDuckGo result list (not a result or another page) */
    val isOnResultsPage: Boolean get() = isOpen && currentHost == "lite.duckduckgo.com"

    /** links of the app's own result list, if that was the last thing shown */
    private var resultUrls: List<String> = emptyList()
    val hasResults: Boolean get() = resultUrls.isNotEmpty()

    /** The app's own search worked: numbers like "open the second" now refer to its results. */
    suspend fun showingResults(query: String, urls: List<String>) {
        close()
        lastQuery = query
        resultUrls = urls
    }

    /** Starts showing search results for [query]; returns the id of the bubble that shows them. */
    suspend fun startSearch(query: String, localeCookie: String?): Long {
        lastQuery = query
        resultUrls = emptyList()
        val url = LITE_SEARCH_URL + ConnectionUtils.urlEncode(query) +
            (localeCookie?.let { "&kl=$it" } ?: "")
        load(url)
        return claim()
    }

    /** Moves the panel to a new bubble (the newest one) and returns that bubble's id. */
    fun claim(): Long {
        lastId += 1
        ownerId = lastId
        return lastId
    }

    suspend fun scroll(down: Boolean, all: Boolean = false): Boolean = onPage {
        if (down) it.pageDown(all) else it.pageUp(all)
        true
    }

    suspend fun back(): Boolean = onPage {
        if (it.canGoBack()) { it.goBack(); true } else false
    }

    suspend fun forward(): Boolean = onPage {
        if (it.canGoForward()) { it.goForward(); true } else false
    }

    suspend fun zoom(zoomIn: Boolean): Boolean = onPage {
        if (zoomIn) it.zoomIn() else it.zoomOut()
    }

    /** Presses DuckDuckGo lite's "Next Page" button. */
    suspend fun nextPage(): Boolean = evaluate(
        """(function() {
            var b = Array.from(document.querySelectorAll('input.navbutton, a.navbutton'))
                .find(function(e) { return /next|weiter|n[äa]chste/i.test(e.value || e.textContent); });
            if (!b) return false;
            b.click();
            return true;
        })()"""
    ) == "true"

    /**
     * Opens the [index]th (1-based) result inside the panel: from the DuckDuckGo page shown in it,
     * or else from the app's own result list. The caller then shows the panel with [claim].
     */
    suspend fun openResult(index: Int): Boolean {
        val onLitePage = withContext(Dispatchers.Main) {
            webView?.takeIf { isOpen }?.url?.toUri()?.host == "lite.duckduckgo.com"
        }
        if (!onLitePage && resultUrls.isNotEmpty()) {
            load(unwrapRedirect(resultUrls.getOrNull(index - 1) ?: return false))
            return true
        }
        val href = evaluate(
            """(function() {
                var links = document.querySelectorAll('a.result-link');
                return $index >= 1 && $index <= links.length ? links[${index - 1}].href : null;
            })()"""
        )?.let { JSONTokener(it).nextValue() as? String } ?: return false
        load(unwrapRedirect(href))
        return true
    }

    private suspend fun load(url: String) = withContext(Dispatchers.Main) {
        val view = webView
        if (view == null) {
            pendingUrl = url // loaded once the panel is shown
        } else {
            view.loadUrl(url)
        }
    }

    /** The page to continue on in the user's browser: the result shown, or the search itself. */
    suspend fun urlForExternalBrowser(): String? = withContext(Dispatchers.Main) {
        val url = webView?.takeIf { isOpen }?.url?.toUri()
        when {
            url == null || url.host == "lite.duckduckgo.com" ->
                // the full DuckDuckGo site works better than lite in a normal browser
                (url?.getQueryParameter("q") ?: lastQuery)
                    ?.let { BROWSER_SEARCH_URL + ConnectionUtils.urlEncode(it) }
            else -> url.toString()
        }
    }

    /**
     * What can be pressed on the page right now, refreshed about every second while the panel is
     * shown (popups appear late), so that skills can match speech against it without waiting.
     */
    val visibleClickables: List<Clickable>
        get() {
            val now = SystemClock.uptimeMillis()
            // what was visible in the last seconds: the page can shift for a moment, e.g. when
            // the keyboard opens or a bubble is added, right when the user speaks
            return snapshots.filter { now - it.first <= CLICKABLES_KEEP_MILLIS }
                .flatMap { it.second }
                .distinctBy { it.text }
        }
    @Volatile
    private var snapshots: List<Pair<Long, List<Clickable>>> = emptyList()

    private fun remember(clickables: List<Clickable>) {
        val now = SystemClock.uptimeMillis()
        snapshots = snapshots.filter { now - it.first <= CLICKABLES_KEEP_MILLIS } +
            Pair(now, clickables)
    }
    private var refreshing = false
    private val refresher = object : Runnable {
        override fun run() {
            val view = webView
            if (view == null || !isOpen || !view.isAttachedToWindow) {
                refreshing = false
                return
            }
            view.evaluateJavascript(PageClickables.SCRIPT) {
                remember(PageClickables.parse(it))
            }
            view.postDelayed(this, CLICKABLES_REFRESH_MILLIS)
        }
    }

    private fun startRefreshing(view: WebView) {
        if (!refreshing) {
            refreshing = true
            view.post(refresher) // runs once the view is attached
        }
    }

    /** Reads the clickable elements now (the cached list may be up to a second old). */
    suspend fun readClickables(): List<Clickable> =
        PageClickables.parse(evaluate(PageClickables.SCRIPT)).also { remember(it) }

    /**
     * Taps the element like a finger would, so it works with any kind of click handler. Returns
     * only after the finger was lifted, since the panel then moves to a new bubble.
     */
    suspend fun tap(target: Clickable): Boolean {
        val downTime = SystemClock.uptimeMillis()
        fun send(view: WebView, action: Int): Boolean {
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action,
                target.x * view.width, target.y * view.height, 0,
            )
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
            return true
        }
        if (!onPage { send(it, MotionEvent.ACTION_DOWN) }) return false
        delay(TAP_MILLIS)
        return onPage { send(it, MotionEvent.ACTION_UP) }
    }

    suspend fun close() = withContext(Dispatchers.Main) {
        snapshots = emptyList()
        currentHost = null
        ownerId = 0L
        webView?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        webView = null
        contextWrapper = null
        appliedDark = null
        loading = false
    }

    private suspend fun onPage(action: (WebView) -> Boolean): Boolean = withContext(Dispatchers.Main) {
        webView?.takeIf { isOpen }?.let(action) ?: false
    }

    /** @return the JSON-encoded result, or null if there is no page */
    private suspend fun evaluate(script: String): String? = withContext(Dispatchers.Main) {
        val view = webView?.takeIf { isOpen } ?: return@withContext null
        suspendCancellableCoroutine { cont ->
            view.evaluateJavascript(script) { cont.resume(it) }
        }
    }

    /** DuckDuckGo wraps result links in a redirect: go to the target directly. */
    private fun unwrapRedirect(url: String): String {
        val uri = url.toUri()
        val host = uri.host ?: return url
        if (host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")) {
            uri.getQueryParameter("uddg")?.let { return it }
        }
        return url
    }

    private fun themed(context: Context, dark: Boolean): Context = ContextThemeWrapper(
        context,
        if (dark) android.R.style.Theme_Material_NoActionBar
        else android.R.style.Theme_Material_Light_NoActionBar,
    )

    /** Called by the bubble that shows the panel. */
    internal fun attach(context: Context, dark: Boolean): WebView {
        val view = webView ?: createWebView(context, dark)
        contextWrapper?.baseContext = themed(context, dark)
        (view.parent as? ViewGroup)?.removeView(view)
        applyDarkMode(view, dark)
        startRefreshing(view)
        pendingUrl?.let {
            view.loadUrl(it)
            pendingUrl = null
        }
        return view
    }

    /** Called when the app theme changes while the panel is shown. */
    internal fun setDark(context: Context, dark: Boolean) {
        val view = webView ?: return
        if (appliedDark != dark) {
            contextWrapper?.baseContext = themed(context, dark)
            applyDarkMode(view, dark)
        }
    }

    /** Called when the bubble showing the panel goes away (e.g. scrolled out of the list). */
    internal fun detach(container: FrameLayout) {
        container.removeAllViews() // does nothing if another bubble took the WebView already
        if (webView?.parent == null) {
            // do not keep a reference to the activity while not shown
            contextWrapper?.baseContext = container.context.applicationContext
        }
    }

    private fun applyDarkMode(view: WebView, dark: Boolean) {
        if (appliedDark == dark) {
            return
        }
        appliedDark = dark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // WebView darkens pages that have no dark theme of their own, but only when the
            // context's theme is dark (see themed()), which is why the context is swapped
            view.settings.isAlgorithmicDarkeningAllowed = dark
        }
        view.setBackgroundColor(if (dark) 0xFF121212.toInt() else 0xFFFFFFFF.toInt())
        if (view.url != null) {
            view.reload()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createWebView(context: Context, dark: Boolean): WebView {
        val wrapper = MutableContextWrapper(themed(context, dark))
        contextWrapper = wrapper
        return WebView(wrapper).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            // needed by DuckDuckGo's captcha and by most result pages
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // the lite page is laid out for desktop widths: zoom it to fit the panel
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val url = request.url.toString()
                    val scheme = request.url.scheme
                    if (scheme in WEBVIEW_SCHEMES) {
                        return false // e.g. a link to #section on a data: page
                    }
                    if (scheme != "http" && scheme != "https") {
                        // mailto:, intent:, app links, ...: leave them to the system
                        ShareUtils.openUrlInBrowser(view.context, url)
                        return true
                    }
                    val target = unwrapRedirect(url)
                    if (target != url) {
                        view.loadUrl(target)
                        return true
                    }
                    return false // stays in the panel
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    loading = true
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    loading = false
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    currentHost = url?.toUri()?.host
                }
            }
            // let the panel scroll instead of the conversation while touching it
            setOnTouchListener { v, _ ->
                v.parent.requestDisallowInterceptTouchEvent(true)
                false
            }
            webView = this
        }
    }
}

private val WEBVIEW_SCHEMES = setOf("about", "data", "blob", "javascript")
private const val CLICKABLES_REFRESH_MILLIS = 1000L
private const val CLICKABLES_KEEP_MILLIS = 3000L
private const val TAP_MILLIS = 60L

/**
 * The embedded browser, shown in the bubble with id [bubbleId] if it is the newest one that
 * uses the panel; older bubbles show a short note instead.
 */
@Composable
fun SearchBrowserPanel(bubbleId: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    when (SearchBrowser.ownerId) {
        bubbleId -> {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            // fork: hands-free use needs the whole panel on screen, so scroll it into view when
            // it moves into this bubble and whenever a page finishes loading
            val bringIntoView = remember { BringIntoViewRequester() }
            LaunchedEffect(bubbleId, SearchBrowser.loading) {
                delay(SCROLL_INTO_VIEW_DELAY_MILLIS) // after the list scrolled to the new question
                bringIntoView.bringIntoView()
            }
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(460.dp)
                    .bringIntoViewRequester(bringIntoView)
                    .clip(MaterialTheme.shapes.medium),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        FrameLayout(ctx).apply { addView(SearchBrowser.attach(ctx, dark)) }
                    },
                    update = { SearchBrowser.setDark(it.context, dark) },
                    onRelease = { SearchBrowser.detach(it) },
                )
                if (SearchBrowser.loading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    )
                }
            }
        }
        else -> Text(
            text = context.getString(
                if (SearchBrowser.isOpen) R.string.skill_browser_note_moved
                else R.string.skill_browser_note_closed
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    }
}

private const val SCROLL_INTO_VIEW_DELAY_MILLIS = 300L
