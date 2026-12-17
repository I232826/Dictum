package org.stypox.dicio.skills.search

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.stypox.dicio.util.ConnectionUtils
import org.stypox.dicio.util.ShareUtils

private const val LITE_SEARCH_URL = "https://lite.duckduckgo.com/lite/?q="

/**
 * Fork: when DuckDuckGo refuses the app's own request, show its real (lite) page
 * in a small embedded browser. This is just DuckDuckGo's website shown to the user: if it asks for
 * a captcha there, the user solves it like in any browser. Pages on duckduckgo.com (next page,
 * captcha) stay in the panel; tapping a result opens it in the user's browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DuckDuckGoWebPanel(query: String, localeCookie: String?, modifier: Modifier = Modifier) {
    var loading by remember { mutableStateOf(true) }
    val url = LITE_SEARCH_URL + ConnectionUtils.urlEncode(query) +
        (localeCookie?.let { "&kl=$it" } ?: "")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(460.dp)
            .clip(MaterialTheme.shapes.medium),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    // DuckDuckGo's captcha needs JavaScript; only duckduckgo.com pages load here
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    // the lite page is laid out for desktop widths: zoom it to fit the panel
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            val host = request.url.host ?: return true
                            if (host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")) {
                                // DuckDuckGo wraps result links in a redirect: open the target
                                val target = request.url.getQueryParameter("uddg")
                                if (target == null) {
                                    return false // next page, captcha, ...: stay in the panel
                                }
                                ShareUtils.openUrlInBrowser(view.context, target)
                                return true
                            }
                            ShareUtils.openUrlInBrowser(view.context, request.url.toString())
                            return true
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                        }
                    }
                    // let the panel scroll instead of the conversation while touching it
                    setOnTouchListener { v, _ ->
                        v.parent.requestDisallowInterceptTouchEvent(true)
                        false
                    }
                    loadUrl(url)
                }
            },
            onRelease = { it.destroy() },
        )
        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            )
        }
    }
}
