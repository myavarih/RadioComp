package com.luc4n3x.levyra.ui.settings

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luc4n3x.levyra.data.mornye.MornyeBridge
import com.luc4n3x.levyra.data.mornye.MornyeVerificationRequest
import com.luc4n3x.levyra.ui.theme.LevyraCyan
import com.luc4n3x.levyra.ui.theme.LevyraMuted
import com.luc4n3x.levyra.ui.theme.LevyraOnAccent
import com.luc4n3x.levyra.ui.theme.LevyraPanel
import com.luc4n3x.levyra.ui.theme.LevyraText

private class MornyeVerifyJsBridge(
    private val request: MornyeVerificationRequest
) {
    @JavascriptInterface
    fun onGrantLinkFound(link: String) {
        if (link.isNotBlank()) {
            MornyeBridge.tryCompleteVerificationFromUrl(request, link)
        }
    }
}

private const val GRANT_SCANNER_JS = """
(function() {
  if (window.__levyraGrantWatcher) return;
  window.__levyraGrantWatcher = true;
  function scan() {
    try {
      var links = document.querySelectorAll('a[href]');
      for (var i = 0; i < links.length; i++) {
        var h = links[i].getAttribute('href') || '';
        if (h.indexOf('grant=') !== -1 || h.indexOf('code=') !== -1) {
          window.LevyraMornyeVerify.onGrantLinkFound(h);
          return true;
        }
      }
      var inputs = document.querySelectorAll('input, textarea, code, pre');
      for (var j = 0; j < inputs.length; j++) {
        var v = inputs[j].value || inputs[j].textContent || '';
        if (v.indexOf('grant=') !== -1 && v.indexOf('state=') !== -1) {
          window.LevyraMornyeVerify.onGrantLinkFound(v.trim());
          return true;
        }
      }
      var body = (document.body && document.body.innerText) || '';
      var m = body.match(/(?:mornye|spotiflac|https?):\/\/[^\s"'<>]+(?:grant|code)=[^\s"'<>]+/i);
      if (m && m[0]) {
        window.LevyraMornyeVerify.onGrantLinkFound(m[0]);
        return true;
      }
    } catch (e) {}
    return false;
  }
  if (!scan()) {
    var obs = new MutationObserver(function() {
      if (scan()) obs.disconnect();
    });
    if (document.body) {
      obs.observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true });
    }
    setInterval(scan, 800);
  }
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MornyeVerificationDialogHost() {
    val request by MornyeBridge.pendingVerification.collectAsState()
    val active = request ?: return
    var manualLink by remember(active) { mutableStateOf("") }
    var manualError by remember(active) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { MornyeBridge.cancelVerification(active) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .clip(RoundedCornerShape(20.dp)),
            color = LevyraPanel
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LevyraPanel)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Verify ${active.extensionId}",
                            color = LevyraText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Complete verification — it will auto-capture, or paste the link below.",
                            color = LevyraMuted,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = { MornyeBridge.cancelVerification(active) }) {
                        Text("Skip")
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            addJavascriptInterface(MornyeVerifyJsBridge(active), "LevyraMornyeVerify")
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    req: WebResourceRequest?
                                ): Boolean {
                                    val url = req?.url?.toString() ?: return false
                                    if (tryHandleCallback(url)) return true
                                    val scheme = req.url?.scheme?.lowercase()
                                    if (scheme != "http" && scheme != "https") {
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    if (url != null) tryHandleCallback(url)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (url != null) tryHandleCallback(url)
                                    view?.evaluateJavascript(GRANT_SCANNER_JS, null)
                                }

                                private fun tryHandleCallback(url: String): Boolean {
                                    if (MornyeBridge.tryCompleteVerificationFromUrl(active, url)) {
                                        return true
                                    }
                                    val nested = runCatching { Uri.parse(url).getQueryParameter("cb") }.getOrNull()
                                    if (!nested.isNullOrBlank() && MornyeBridge.tryCompleteVerificationFromUrl(active, nested)) {
                                        return true
                                    }
                                    return false
                                }
                            }
                            loadUrl(active.authUrl)
                        }
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualLink,
                        onValueChange = {
                            manualLink = it
                            manualError = null
                        },
                        label = { Text("Paste link (if not auto-captured)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = manualLink.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LevyraCyan,
                            contentColor = LevyraOnAccent
                        ),
                        onClick = {
                            if (!MornyeBridge.tryCompleteVerificationFromUrl(active, manualLink.trim())) {
                                manualError = "Could not find grant/state in that link."
                            }
                        }
                    ) {
                        Text("Apply")
                    }
                }

                manualError?.let { err ->
                    Text(
                        text = err,
                        color = androidx.compose.ui.graphics.Color(0xFFFF6B6B),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
