package ai.racore.biandan.ui
import ai.racore.biandan.auth.LoginIntercept
import ai.racore.biandan.auth.LoginState
import ai.racore.biandan.auth.LoopbackReceiver
import ai.racore.biandan.session.Session
import ai.racore.biandan.theme.*
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HuaweiRed = Color(0xFFCE0E2D)

/** Login page (docs/android/ui-reference/01-login). Three paths feed one controller: in-app WebView, browser + loopback, paste. */
@Composable
fun LoginScreen(session: Session) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var webUrl by remember { mutableStateOf<String?>(null) }
    var pasteOpen by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf("") }
    val loopback = remember { LoopbackReceiver() }
    DisposableEffect(Unit) { onDispose { loopback.close() } }
    val login = session.login
    val busy = login is LoginState.Exchanging

    fun submit(text: String) { scope.launch { session.submitLogin(text) } }

    WarmBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(96.dp))
            Box(Modifier.size(104.dp).clip(RoundedCornerShape(26.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                Box(Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)).background(BiandanAccent), contentAlignment = Alignment.Center) {
                    Text("便", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(32.dp))
            Text("登录便单", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
            Spacer(Modifier.height(12.dp))
            Text("登录华为账号后，待办会和你的鸿蒙手机、平板、Mac 保持同步。当前版本只读取云端数据。", color = InkSecondary, fontSize = 16.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = { webUrl = session.controller.begin() },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = HuaweiRed, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth(0.8f).height(56.dp),
            ) { Text(if (busy) "正在登录…" else "使用华为账号登录", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(8.dp))
            TextButton(enabled = !busy, onClick = {
                val url = session.controller.begin()
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                scope.launch {
                    val cb = withContext(Dispatchers.IO) { loopback.await() }
                    if (cb != null) submit(cb)
                }
            }) { Text("在浏览器中登录", color = InkColor) }
            TextButton(onClick = { pasteOpen = !pasteOpen }) { Text("粘贴回调链接 / 授权码", color = InkColor) }
            if (pasteOpen) {
                OutlinedTextField(
                    value = paste, onValueChange = { paste = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("登录后地址栏里的完整链接，或其中的 code") }, minLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = paste.isNotBlank() && !busy,
                    onClick = { submit(paste); paste = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent),
                ) { Text("提交", color = Color.White) }
            }
            (login as? LoginState.Failed)?.let { Spacer(Modifier.height(12.dp)); Text(it.message, color = DangerRed, fontSize = 14.sp, textAlign = TextAlign.Center) }
            session.banner?.let { Spacer(Modifier.height(12.dp)); Text(it, color = DangerRed, fontSize = 14.sp, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(36.dp))
            Text("使用便单网页版的华为 OAuth 客户端登录，凭据加密保存在本机 Android Keystore。", color = InkSecondary.copy(alpha = 0.8f), fontSize = 13.sp, textAlign = TextAlign.Center)
            if (session.demoAllowed) {
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = { session.startDemo() }) { Text("演示模式（假登录）", color = InkColor) }
                Text("仅调试版：用内置假数据走一遍同步流程，不联网。", color = InkSecondary, fontSize = 12.sp)
            }
            Spacer(Modifier.height(32.dp))
        }
        webUrl?.let { url ->
            BackHandler { webUrl = null; session.controller.cancel() }
            Column(Modifier.fillMaxSize().background(CardColor).systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { webUrl = null; session.controller.cancel() }) { Text("取消", color = InkColor) }
                    Text("华为账号登录", fontWeight = FontWeight.Bold, color = InkColor)
                }
                LoginWebView(url, Modifier.weight(1f).fillMaxWidth()) { callback -> webUrl = null; submit(callback) }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginWebView(url: String, modifier: Modifier, onCallback: (String) -> Unit) {
    val latest by rememberUpdatedState(onCallback)
    var done by remember { mutableStateOf(false) }
    fun hit(u: String?): Boolean {
        val cb = LoginIntercept.callbackOrNull(u) ?: return false
        if (!done) { done = true; latest(cb) }
        return true
    }
    DisposableEffect(Unit) {
        onDispose { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData() }
    }
    AndroidView(modifier = modifier, factory = { c ->
        WebView(c).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                // The redirect is intercepted before the page loads, so the one-time code never reaches the site.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = hit(request.url.toString())
                override fun doUpdateVisitedHistory(view: WebView, u: String?, isReload: Boolean) { hit(u) }
            }
            loadUrl(url)
        }
    })
}
