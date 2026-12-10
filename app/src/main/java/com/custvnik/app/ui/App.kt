package com.custvnik.app.ui

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.Continuation
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.custvnik.app.data.*
import com.custvnik.app.R
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.foundation.Image
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString


class JsBridge {
    val pending = ConcurrentHashMap<String, ((Result<String>) -> Unit)>()
    @JavascriptInterface
    fun onOk(id: String, body: String) { pending.remove(id)?.invoke(Result.success(body)) }
    @JavascriptInterface
    fun onErr(id: String, err: String) { pending.remove(id)?.invoke(Result.failure(RuntimeException(err))) }
    @JavascriptInterface
    fun onNet(msg: String) { ApiDebug.log("NET $msg") }
    @JavascriptInterface
    fun onCapture(url: String, body: String) { ApiDebug.putCapture(url, body) }
}

private fun fetchWeatherByIp(): Pair<String, String> {
    fun getText(url: String): String {
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "Custvnik/1.0")
        conn.connect()
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        return stream.bufferedReader().readText()
    }

    data class Geo(val city: String, val country: String, val lat: Double, val lon: Double)
    fun parseIpWho(text: String): Geo? {
        val j = org.json.JSONObject(text)
        if (j.has("success") && !j.optBoolean("success", true)) return null
        val lat = j.optDouble("latitude", Double.NaN)
        val lon = j.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        val city = j.optString("city").ifBlank { j.optString("region") }.ifBlank { "Ваш город" }
        return Geo(city, j.optString("country"), lat, lon)
    }
    fun parseIpApiCo(text: String): Geo? {
        val j = org.json.JSONObject(text)
        val lat = j.optDouble("latitude", Double.NaN)
        val lon = j.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        val city = j.optString("city").ifBlank { j.optString("region") }.ifBlank { "Ваш город" }
        val country = j.optString("country_name").ifBlank { j.optString("country") }
        return Geo(city, country, lat, lon)
    }

    var geo: Geo? = null
    var lastErr: Exception? = null
    for (attempt in listOf(
        { parseIpWho(getText("https://ipwho.is/")) },
        { parseIpApiCo(getText("https://ipapi.co/json/")) }
    )) {
        try { geo = attempt(); if (geo != null) break } catch (e: Exception) { lastErr = e }
    }
    val g = geo ?: throw (lastErr ?: IllegalStateException("Не удалось определить город по IP"))

    val wJson = org.json.JSONObject(getText("https://api.open-meteo.com/v1/forecast?latitude=${g.lat}&longitude=${g.lon}&current=temperature_2m,weather_code,wind_speed_10m&timezone=auto"))
    val cur = wJson.optJSONObject("current") ?: throw IllegalStateException("Нет данных погоды")
    val temp = cur.optDouble("temperature_2m", Double.NaN)
    val wind = cur.optDouble("wind_speed_10m", Double.NaN)
    val codeW = cur.optInt("weather_code", -1)
    val desc = when (codeW) {
        0 -> "Ясно"
        1 -> "Преимущественно ясно"
        2 -> "Переменная облачность"
        3 -> "Пасмурно"
        45, 48 -> "Туман"
        51, 53, 55, 56, 57 -> "Морось"
        61, 63, 65, 66, 67 -> "Дождь"
        71, 73, 75, 77 -> "Снег"
        80, 81, 82 -> "Ливень"
        85, 86 -> "Снегопад"
        95 -> "Гроза"
        96, 99 -> "Гроза с градом"
        else -> "Погода"
    }
    val tempStr = if (!temp.isNaN()) String.format(java.util.Locale.US, "%.1f°C", temp) else "—"
    val windStr = if (!wind.isNaN()) ", ветер ${String.format(java.util.Locale.US, "%.0f", wind)} км/ч" else ""
    val place = if (g.country.isNotBlank()) "${g.city}, ${g.country}" else g.city
    return place to "$desc · $tempStr$windStr"
}

fun applyAppIcon(context: Context, icon: String) {
    try {
        val pm = context.packageManager
        val pkg = context.packageName
        val def = ComponentName(pkg, "$pkg.MainActivityDefault")
        val alt = ComponentName(pkg, "$pkg.MainActivityAlt")
        val defState = if (icon == "alt") PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val altState = if (icon == "alt") PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        pm.setComponentEnabledSetting(def, defState, PackageManager.DONT_KILL_APP)
        pm.setComponentEnabledSetting(alt, altState, PackageManager.DONT_KILL_APP)
    } catch (_: Throwable) { }
}
enum class Tab(val label: String, val icon: ImageVector) {
    Home("Главная", Icons.Rounded.Home),
    Schedule("Расписание", Icons.Rounded.CalendarMonth),
    Homework("Домашка", Icons.Rounded.MenuBook),
    Grades("Оценки", Icons.Rounded.BarChart),
    Rating("Рейтинг", Icons.Rounded.EmojiEvents)
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val scope = rememberCoroutineScope()

    val savedToken by store.token.collectAsState(initial = null)
    val savedCookie by store.cookie.collectAsState(initial = null)
    val savedHost by store.host.collectAsState(initial = null)
    val savedStudentId by store.studentId.collectAsState(initial = "")
    val savedName by store.profileName.collectAsState(initial = "")

    var host by remember { mutableStateOf("https://ms-edu.tatar.ru") }
    var token by remember { mutableStateOf("") }
    var cookie by remember { mutableStateOf("") }
    var loggedIn by remember { mutableStateOf(false) }
    var bootChecked by remember { mutableStateOf(false) }

    LaunchedEffect(savedToken, savedCookie, savedHost) {
        if (bootChecked) return@LaunchedEffect
        val st: String? = savedToken
        val sc: String? = savedCookie
        val sh: String? = savedHost
        if (st == null || sc == null || sh == null) return@LaunchedEffect
        val h = sh.ifBlank { "https://ms-edu.tatar.ru" }
        host = h; token = st; cookie = sc
        if (st.isNotBlank() || sc.isNotBlank()) {
            try {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                sc.split(";").forEach { part ->
                    val trimmed = part.trim()
                    if (trimmed.contains("=")) {
                        cm.setCookie(h, trimmed)
                        cm.setCookie("$h/", trimmed)
                    }
                }
                cm.flush()
            } catch (_: Throwable) {}
            loggedIn = true
        }
        bootChecked = true
    }

    val api = remember(host, token, cookie) {
        Api(
            host = host,
            token = token,
            cookieHeader = cookie,
            cookieProvider = {
                try {
                    val cm = CookieManager.getInstance()
                    listOf(cm.getCookie(host), cm.getCookie("$host/"), cookie).filterNotNull().joinToString("; ")
                } catch (_: Throwable) { cookie }
            }
        )
    }

    if (!loggedIn) {
        LoginScreen(
            initialHost = host,
            onLogin = { newHost, newToken, newCookie ->
                host = newHost; token = newToken; cookie = newCookie
                scope.launch { store.saveAuth(newToken, newCookie, newHost) }
                loggedIn = true
            }
        )
    } else {
        MainShell(
            api = api,
            initialStudentId = savedStudentId,
            initialName = savedName,
            onLogout = {
                scope.launch { store.clear() }
                token = ""; cookie = ""; loggedIn = false
            },
            onStudentRemember = { id, name -> scope.launch { store.saveStudent(id, name) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(initialHost: String, onLogin: (host: String, token: String, cookie: String) -> Unit) {
    var host by remember { mutableStateOf(initialHost) }
    var showWebView by remember { mutableStateOf(false) }
    var webViewMode by remember { mutableStateOf("esia") } // esia or portal
    var manualToken by remember { mutableStateOf("") }
    var manualCookie by remember { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFF7F8FF), C.bg, Color(0xFFF2EEFF))))
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 56.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Box(
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(C.primary, C.primary2))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MenuBook, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text("Custvnik", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = C.primary)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Электронный дневник\nнового уровня",
                    fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = C.text,
                    lineHeight = 38.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Оценки, расписание, домашка и рейтинг из «Моя школа» — в одном красивом приложении.",
                    fontSize = 15.sp, color = C.muted, textAlign = TextAlign.Center, lineHeight = 22.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Spacer(Modifier.height(28.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Вход", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.text)
                        Spacer(Modifier.height(6.dp))
                        Text("Войдите через Госуслуги — как в обычной «Моей школе».", fontSize = 13.sp, color = C.muted)
                        Spacer(Modifier.height(18.dp))

                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("Адрес портала") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = { webViewMode = "esia"; showWebView = true; error = null },
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D4CD3))
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Войти через Госуслуги (ЕСИА)", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = { webViewMode = "sferum"; showWebView = true; error = null },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.Chat, null, tint = C.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Войти через Сферум", color = C.primary, fontWeight = FontWeight.SemiBold)
                        }

                        Spacer(Modifier.height(14.dp))

                        TextButton(onClick = { showManual = !showManual }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(if (showManual) "Скрыть ручной ввод" else "Ввести токен вручную", color = C.muted)
                        }

                        AnimatedVisibility(visible = showManual) {
                            Column {
                                OutlinedTextField(
                                    value = manualToken,
                                    onValueChange = { manualToken = it },
                                    label = { Text("Токен (aupd_token / Bearer)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    minLines = 2
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = manualCookie,
                                    onValueChange = { manualCookie = it },
                                    label = { Text("Cookie (необязательно)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    minLines = 2
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        if (manualToken.isBlank() && manualCookie.isBlank()) {
                                            error = "Вставьте токен или cookie"
                                        } else {
                                            onLogin(host.trim().trimEnd('/'), manualToken.trim(), manualCookie.trim())
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(16.dp)
                                ) { Text("Подключиться", fontWeight = FontWeight.Bold) }
                            }
                        }

                        if (error != null) {
                            Spacer(Modifier.height(12.dp))
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.roseSoft).padding(12.dp)
                            ) { Text(error!!, color = C.rose, fontSize = 13.sp) }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text("Данные авторизации хранятся только на этом устройстве.", fontSize = 12.sp, color = C.muted, textAlign = TextAlign.Center)
            }
        }
    }

    if (showWebView) {
        LoginWebViewSheet(
            host = host.trim().trimEnd('/'),
            mode = webViewMode,
            onClose = { showWebView = false },
            onCaptured = { newToken, newCookie ->
                showWebView = false
                onLogin(host.trim().trimEnd('/'), newToken, newCookie)
            }
        )
    }
}
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginWebViewSheet(
    host: String,
    mode: String,
    onClose: () -> Unit,
    onCaptured: (token: String, cookie: String) -> Unit
) {
    val startUrl = when (mode) {
        "esia" -> "$host/esia/16"
        "sferum" -> "$host/16/"
        else -> "$host/16/"
    }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var loading by remember { mutableStateOf(true) }
    var captured by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(Modifier.fillMaxHeight(0.94f)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
                Column(Modifier.weight(1f)) {
                    Text("Вход через Госуслуги", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.text)
                    Text(
                        currentUrl.take(60),
                        fontSize = 11.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = {
                    val cm = CookieManager.getInstance()
                    val cookies = (cm.getCookie(currentUrl) ?: "") + "; " + (cm.getCookie(host) ?: "")
                    val cookieToken = Regex("aupd_token=([^;\\s]+)").find(cookies)?.groupValues?.get(1) ?: ""
                    onCaptured(cookieToken, cookies)
                }) { Text("Готово") }
                if (loading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.primary)

            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.userAgentString = settings.userAgentString + " CustvnikApp"
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = true
                                    if (url != null) currentUrl = url
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    if (url != null) currentUrl = url
                                    if (captured || view == null) return
                                    val cm = CookieManager.getInstance()
                                    val cookies = cm.getCookie(url) ?: cm.getCookie(host) ?: ""
                                    // try to grab token from localStorage
                                    view.evaluateJavascript(
                                        "(function(){try{return JSON.stringify({aupd:localStorage.getItem('aupd_token')||localStorage.getItem('token')||localStorage.getItem('access_token')||'',auth:localStorage.getItem('auth')||''});}catch(e){return '{}';}})()"
                                    ) { raw ->
                                        if (captured) return@evaluateJavascript
                                        val cleaned = raw?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                                        val tokenValue = Regex("\"aupd\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)?.groupValues?.get(1) ?: ""
                                        val authValue = Regex("\"auth\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)?.groupValues?.get(1) ?: ""
                                        val token = tokenValue.ifBlank { authValue }
                                        val cookieToken = Regex("aupd_token=([^;\\s]+)").find(cookies)?.groupValues?.get(1) ?: ""
                                        val finalToken = token.ifBlank { cookieToken }
                                        val onAuthPage = url?.contains("/sign_in") == true || url?.contains("/login") == true || url?.contains("/esia") == true
                                        val onHost = url?.startsWith(host) == true
                                        val hasSession = finalToken.isNotBlank() || cookies.contains("aupd_token") || cookies.contains("session") || cookies.contains("DNSID") || cookies.contains("PHPSESSID")
                                        if (onHost && !onAuthPage && (hasSession || cookies.length > 30)) {
                                            captured = true
                                            onCaptured(finalToken, cookies)
                                        }
                                    }
                                }
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    return false
                                }
                            }
                            loadUrl(startUrl)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

        }
    }
}

data class UiState(
    val loading: Boolean = false,
    val error: String? = null,
    val sessionExpired: Boolean = false,
    val profile: Profile? = null,
    val students: List<Profile> = emptyList(),
    val selectedStudentId: String = "",
    val selectedDate: LocalDate = LocalDate.now(),
    val schedule: List<Activity> = emptyList(),
    val homework: List<HomeworkItem> = emptyList(),
    val marks: List<MarksSubject> = emptyList(),
    val rating: List<RatingItem> = emptyList(),
    val ratingError: String? = null,
    val savedName: String = "",
    val avatarUrl: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
    api: Api,
    initialStudentId: String,
    initialName: String,
    onLogout: () -> Unit,
    onStudentRemember: (String, String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val savedIcon by store.icon.collectAsState(initial = "default")
    val savedStyle by store.style.collectAsState(initial = "m3")
    val savedProfileName by store.profileName.collectAsState(initial = initialName)
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.Home) }
    var state by remember { mutableStateOf(UiState(selectedStudentId = initialStudentId, savedName = initialName)) }
    LaunchedEffect(savedProfileName) { if (savedProfileName.isNotBlank()) state = state.copy(savedName = savedProfileName) }
    var showSettings by remember { mutableStateOf(false) }
    var showGifts by remember { mutableStateOf(false) }
    var showWeather by remember { mutableStateOf(false) }
    var weatherLoading by remember { mutableStateOf(false) }
    var weatherCity by remember { mutableStateOf("") }
    var weatherLine by remember { mutableStateOf("") }
    var weatherErr by remember { mutableStateOf<String?>(null) }
    var updateAvailableVersion by remember { mutableStateOf<String?>(null) }
    var updateDismissedVersion by remember { mutableStateOf<String?>(null) }
    var updateInstalling by remember { mutableStateOf(false) }
    var updateMsg by remember { mutableStateOf<String?>(null) }

    // Hidden WebView for same-origin API fetches (uses real browser session/cookies)
    val bridge = remember { JsBridge() }
    val hiddenWebView = remember { mutableStateOf<WebView?>(null) }
    val webReady = remember { mutableStateOf(false) }

    fun ensureWebFetch() {
        api.webFetch = { path ->
            val wv = hiddenWebView.value
            if (wv == null || !webReady.value) {
                Result.failure(RuntimeException("webview not ready"))
            } else {
                suspendCancellableCoroutine { cont ->
                    val id = java.util.UUID.randomUUID().toString()
                    val timeout = Handler(Looper.getMainLooper())
                    val runnable = Runnable {
                        bridge.pending.remove(id)?.invoke(Result.failure(RuntimeException("JS fetch timeout")))
                    }
                    bridge.pending[id] = { res -> timeout.removeCallbacks(runnable); if (cont.isActive) cont.resume(res) }
                    timeout.postDelayed(runnable, 20000)
                    val url = if (path.startsWith("http")) path else api.host + path
                    val kotlinToken = api.token.replace("'", "")
                    val kotlinCookie = api.cookieHeader.replace("'", "").replace("\n", " ")
                    val js = "(function(){var id='" + id + "';var url='" + url.replace("'", "%27") + "';var kt='" + kotlinToken + "';var kc='" + kotlinCookie + "';function getCookie(n){var m=document.cookie.match('(^|;)\\s*'+n+'\\s*=\\s*([^;]+)'); return m?m.pop():'';} function fromKc(n){try{var m=kc.match(new RegExp('(?:^|;\\\\s*)'+n+'=([^;]+)')); return m?m[1]:'';}catch(e){return '';}} function tok(){return kt||localStorage.getItem('aupd_token')||localStorage.getItem('token')||localStorage.getItem('access_token')||localStorage.getItem('authToken')||getCookie('aupd_token')||getCookie('AUDB_TOKEN')||getCookie('AupdToken')||fromKc('aupd_token')||fromKc('AUDB_TOKEN')||'';} var t=tok(); var pid=localStorage.getItem('current_profile_id')||localStorage.getItem('profile_id')||''; var tries=[]; function add(h){tries.push(h);} var base={'Accept':'application/json, text/plain, */*','X-Requested-With':'XMLHttpRequest','client-type':'diary-mobile','client-type-version':'1.0.0'}; if(t){add(Object.assign({},base,{'X-Mes-Subsystem':'familyweb','x-mes-subsystem':'familyweb','X-Mes-Role':'1','x-mes-role':'1','Profile-Id':pid,'X-mes-user-id':pid,'Authorization':'Bearer '+t,'Auth-Token':t,'Aupd-Token':t,'aupd-token':t})); add(Object.assign({},base,{'X-Mes-Subsystem':'familyweb','x-mes-subsystem':'familyweb','X-Mes-Role':'1','x-mes-role':'1','Profile-Id':pid,'Auth-Token':t,'Aupd-Token':t})); add(Object.assign({},base,{'X-Mes-Subsystem':'familyweb','x-mes-subsystem':'familyweb','X-Mes-Role':'2','x-mes-role':'2','Profile-Id':pid,'Authorization':'Bearer '+t,'Auth-Token':t,'Aupd-Token':t})); add(Object.assign({},base,{'X-Mes-Subsystem':'familyweb','x-mes-subsystem':'familyweb','X-Mes-Role':'student','x-mes-role':'student','Profile-Id':pid,'Authorization':'Bearer '+t,'Auth-Token':t,'Aupd-Token':t})); add(Object.assign({},base,{'X-Mes-Subsystem':'familymp','x-mes-subsystem':'familymp','X-Mes-Role':'1','x-mes-role':'1','Authorization':'Bearer '+t,'Auth-Token':t,'Aupd-Token':t})); add(Object.assign({},base,{'X-Mes-Subsystem':'studentweb','x-mes-subsystem':'studentweb','X-Mes-Role':'1','x-mes-role':'1','Auth-Token':t,'Aupd-Token':t})); add(Object.assign({},base,{'Auth-Token':t,'Aupd-Token':t,'aupd-token':t})); add(Object.assign({},base,{'Authorization':'Bearer '+t}));} add(Object.assign({},base,{})); (async function(){var last='noToken='+(t?'0':'1')+'; '; for(var i=0;i<tries.length;i++){var h=tries[i]; Object.keys(h).forEach(function(k){if(!h[k]) delete h[k];}); try{var r=await fetch(url,{credentials:'include',headers:h}); var tx=await r.text(); if(r.ok){CustvnikBridge.onOk(id,tx); return;} last='HTTP '+r.status+': '+tx.slice(0,200);}catch(e){last=String(e);} } CustvnikBridge.onErr(id,last||'fetch failed'); })(); })();"
                    Handler(Looper.getMainLooper()).post {
                        try { wv.evaluateJavascript(js, null) } catch (e: Throwable) {
                            bridge.pending.remove(id)?.invoke(Result.failure(e))
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(hiddenWebView.value, webReady.value) { ensureWebFetch() }
    LaunchedEffect(webReady.value) {
        if (webReady.value) {
            kotlinx.coroutines.delay(5000)
            hiddenWebView.value?.loadUrl(api.host + "/diary/homeworks/")
            kotlinx.coroutines.delay(5000)
            hiddenWebView.value?.loadUrl(api.host + "/diary/marks/")
            kotlinx.coroutines.delay(5000)
            hiddenWebView.value?.loadUrl(api.host + "/diary/schedule/")
        }
    }

    fun currentStudent(): Profile? {
        val id = state.selectedStudentId
        return state.students.find { it.bestStudentId() == id }
            ?: state.profile
    }

    fun loadAll(studentId: String = state.selectedStudentId, date: LocalDate = state.selectedDate) {
        val sid = studentId.ifBlank { "0" }
        scope.launch {
            state = state.copy(loading = true, error = null, ratingError = null)
            val from = date.minusDays(14)
            val to = date.plusDays(14)
            val sched = api.getSchedule(sid, date)
            val hw = api.getHomework(sid, from, to)
            val marks = api.getMarks(sid, LocalDate.now().minusMonths(3), LocalDate.now().plusMonths(1))
            val rating = api.getRating(sid)
            val expired = listOf(sched, hw, marks, rating).any { it.exceptionOrNull() is Api.SessionExpiredException }
            val errors = listOfNotNull(
                if (studentId.isBlank()) "ID ученика не найден (профиль не загрузился). Показаны попытки загрузки." else null,
                sched.exceptionOrNull()?.let { "Расписание: ${it.message}" },
                hw.exceptionOrNull()?.let { "Домашка: ${it.message}" },
                marks.exceptionOrNull()?.let { "Оценки: ${it.message}" },
            )
            state = state.copy(
                loading = false,
                sessionExpired = expired,
                schedule = sched.getOrElse { emptyList() },
                homework = hw.getOrElse { emptyList() }.sortedBy { it.dueDate() },
                marks = marks.getOrElse { emptyList() },
                rating = rating.getOrElse { emptyList() },
                ratingError = rating.exceptionOrNull()?.message,
                error = if (errors.isNotEmpty()) errors.joinToString("\n") else null
            )
        }
    }

    fun loadProfile() {
        scope.launch {
            state = state.copy(loading = true, error = null)
            // probe useful endpoints for diagnostics
            api.probeSession()
            val res = api.getProfile()
            res.onSuccess { p ->
                val students = (p.children + p.profiles).ifEmpty { listOf(p) }
                val chosen = initialStudentId.ifBlank { students.firstOrNull()?.bestStudentId() ?: p.bestStudentId() ?: "" }
                val chosenName = students.find { it.bestStudentId() == chosen }?.displayName() ?: p.displayName()
                val avatarId = chosen.ifBlank { p.bestStudentId() ?: "" }
                val avatarUrl = if (avatarId.isNotBlank()) "https://ms-edu.tatar.ru/api/avatar/v1/avatar/$avatarId?size=200" else ""
                state = state.copy(profile = p, students = students, selectedStudentId = chosen, loading = false, savedName = chosenName, avatarUrl = avatarUrl)
                onStudentRemember(chosen, chosenName)
                loadAll(chosen, state.selectedDate)
            }.onFailure { e ->
                val fallback = state.selectedStudentId
                state = state.copy(loading = false, error = "Профиль: ${e.message}")
                loadAll(fallback, state.selectedDate)
            }
        }
    }

    LaunchedEffect(webReady.value) {
        if (webReady.value) {
            ensureWebFetch()
            loadProfile()
        }
    }
    LaunchedEffect(Unit) {
        // fallback if webview doesn't become ready
        kotlinx.coroutines.delay(2500)
        if (!webReady.value && state.profile == null && !state.loading) {
            loadProfile()
        }
    }

    fun installLatestUpdate() {
        if (updateInstalling) return
        updateInstalling = true
        updateMsg = "Скачиваю обновление..."
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val url = "https://github.com/solarsolaroff-creator/Custvnik/releases/download/latest/Custvnik.apk"
                    val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    conn.instanceFollowRedirects = true
                    conn.connectTimeout = 20000
                    conn.readTimeout = 120000
                    conn.connect()
                    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                    val file = File(dir, "Custvnik-latest.apk")
                    conn.inputStream.use { input -> file.outputStream().use { out -> input.copyTo(out) } }
                    file
                }
            }
            res.onSuccess { file ->
                updateMsg = "Открываю установку..."
                runCatching {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.onFailure { updateMsg = "Ошибка установки: ${it.message}" }
            }.onFailure { updateMsg = "Ошибка скачивания: ${it.message}" }
            updateInstalling = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val remote = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = java.net.URL("https://github.com/solarsolaroff-creator/Custvnik/releases/download/latest/version.txt").openConnection() as java.net.HttpURLConnection
                    conn.instanceFollowRedirects = true
                    conn.connectTimeout = 10000
                    conn.readTimeout = 10000
                    conn.connect()
                    if (conn.responseCode != 200) return@runCatching null
                    conn.inputStream.bufferedReader().readText().trim()
                }.getOrNull()
            }
            val remoteName = remote?.substringBefore("(")?.trim()
            val local = com.custvnik.app.BuildConfig.VERSION_NAME
            if (!remoteName.isNullOrBlank() && remoteName != local && remoteName != updateDismissedVersion) {
                updateAvailableVersion = remoteName
            }
            kotlinx.coroutines.delay(15000)
        }
    }

    Scaffold(
        containerColor = C.bg,
        bottomBar = {
            NavigationBar(containerColor = C.surface, tonalElevation = 2.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label, fontSize = 11.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = C.primary,
                            selectedTextColor = C.primary,
                            indicatorColor = C.primarySoft,
                            unselectedIconColor = C.muted,
                            unselectedTextColor = C.muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
        Column(Modifier.fillMaxSize()) {
            // Hidden WebView for same-origin API calls
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        addJavascriptInterface(bridge, "CustvnikBridge")
                        val sniff = "(function(){if(window.__custvnikSniff) return; window.__custvnikSniff=true; function ok(u){return typeof u==='string' && (u.indexOf('/api/')>=0||u.indexOf('/v1/')>=0||u.indexOf('/v2/')>=0||u.indexOf('/v3/')>=0);} function rep(u){try{if(ok(u)||(typeof u==='string'&&(u.indexOf('diary')>=0||u.indexOf('schedule')>=0||u.indexOf('homework')>=0||u.indexOf('mark')>=0))){CustvnikBridge.onNet(String(u).substring(0,300));}}catch(e){}} function interesting(u,b){if(!ok(u)) return false; var s=String(u); if(s.indexOf('schedule')>=0||s.indexOf('homework')>=0||s.indexOf('mark')>=0||s.indexOf('progress')>=0||s.indexOf('grade')>=0||s.indexOf('rating')>=0||s.indexOf('rank')>=0||s.indexOf('avatar')>=0||s.indexOf('lesson')>=0||s.indexOf('diary')>=0||s.indexOf('event')>=0) return true; var bb=String(b||''); return bb.indexOf('homework')>=0||bb.indexOf('lesson')>=0||bb.indexOf('subject_name')>=0; } function cap(u,body,hdrs){try{var b=String(body||''); if(b.length<2||b.length>300000) return; if(interesting(u,b)){var h=hdrs?(' HDR:'+String(hdrs).substring(0,400)) : ''; CustvnikBridge.onCapture(String(u).substring(0,300), b+h);} }catch(e){}} var of=window.fetch; window.fetch=function(){var u=arguments[0]; var url=(typeof u==='string'?u:(u&&u.url)||''); rep(url); var hdr=''; try{var init=arguments[1]||{}; var hh=init.headers|| (u&&u.headers); if(hh){ if(hh.entries){var a=[]; hh.forEach(function(v,k){a.push(k+':'+v);}); hdr=a.join('|'); } else {hdr=JSON.stringify(hh);} } }catch(e){} return of.apply(this,arguments).then(function(r){try{rep(url+' :: '+r.status); var c=r.clone(); c.text().then(function(t){cap(url,t,hdr);}).catch(function(){});}catch(e){} return r;});}; var xo=XMLHttpRequest.prototype.open; XMLHttpRequest.prototype.open=function(m,u){try{this.__u=u; this.__m=m; this.__h=[]; rep(String(u));}catch(e){} return xo.apply(this,arguments);}; var xh=XMLHttpRequest.prototype.setRequestHeader; XMLHttpRequest.prototype.setRequestHeader=function(k,v){try{this.__h=this.__h||[]; this.__h.push(k+':'+v);}catch(e){} return xh.apply(this,arguments);}; var xs=XMLHttpRequest.prototype.send; XMLHttpRequest.prototype.send=function(){try{var self=this; this.addEventListener('loadend', function(){try{rep(String(self.__u||'')+' :: '+self.status); cap(String(self.__u||''), self.responseText, (self.__h||[]).join('|'));}catch(e){} });}catch(e){} return xs.apply(this,arguments);};})();"
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                view?.evaluateJavascript(sniff, null)
                            }
                            override fun onPageFinished(view: WebView?, url: String?) {
                                view?.evaluateJavascript(sniff, null)
                                webReady.value = true
                                fun dumpSpa() {
                                    view?.evaluateJavascript("(function(){try{var r=performance.getEntriesByType('resource').map(function(e){return e.name;}).filter(function(u){return u.indexOf('mc.yandex')<0 && u.indexOf('google')<0 && u.indexOf('favicon')<0 && (u.indexOf('/api/')>=0||u.indexOf('/v1/')>=0||u.indexOf('/v2/')>=0||u.indexOf('/v3/')>=0||u.indexOf('webapi')>=0||u.indexOf('diary')>=0||u.indexOf('schedule')>=0||u.indexOf('homework')>=0||u.indexOf('mark')>=0||u.indexOf('lesson')>=0||u.indexOf('rating')>=0||u.indexOf('person')>=0||u.indexOf('student')>=0||u.indexOf('profile')>=0||u.indexOf('children')>=0);}); return JSON.stringify(r.slice(0,80));}catch(e){return '[]';}})();") { raw ->
                                        val cleaned = raw?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "[]"
                                        ApiDebug.log("SPA_RES $cleaned")
                                    }
                                    view?.evaluateJavascript("(function(){try{var keys=[]; for(var k in window){ if(k.toLowerCase().indexOf('state')>=0||k.toLowerCase().indexOf('initial')>=0||k==='__NEXT_DATA__'||k.toLowerCase().indexOf('profile')>=0||k.toLowerCase().indexOf('user')>=0) keys.push(k); } return JSON.stringify(keys).slice(0,500);}catch(e){return '[]';}})();") { raw ->
                                        val cleaned = raw?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "[]"
                                        ApiDebug.log("SPA_KEYS $cleaned")
                                    }
                                    view?.evaluateJavascript("(function(){try{return location.href;}catch(e){return '';}})();") { raw ->
                                        ApiDebug.log("SPA_URL ${raw ?: ""}")
                                    }
                                    view?.evaluateJavascript("(function(){try{var o={}; for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i); if(!k) continue; var v=localStorage.getItem(k)||''; if(k.toLowerCase().indexOf('token')>=0||k.toLowerCase().indexOf('auth')>=0||k.toLowerCase().indexOf('profile')>=0||k.toLowerCase().indexOf('user')>=0||k.toLowerCase().indexOf('role')>=0){ o[k]=v.length>120?(v.substring(0,120)+'...') : v; } else { o[k]='len='+v.length; } } return JSON.stringify(o).slice(0,1200);}catch(e){return '{}';}})();") { raw ->
                                        val cleaned = raw?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                                        ApiDebug.log("LS ${cleaned}")
                                    }
                                    view?.evaluateJavascript("(function(){try{function findIds(obj,depth){var out={}; if(depth>6||!obj||typeof obj!=='object') return out; var keys=['person_id','personId','student_profile_id','studentProfileId','student_id','studentId','contingent_guid','contingentGuid','contract_id','contractId','profile_id','profileId','user_id','userId','class_unit_id','classUnitId','school_id','schoolId','group_id','groupId','education_id','educationId']; for(var k in obj){try{var v=obj[k]; if(keys.indexOf(k)>=0 && v!==null && v!==undefined && String(v).length<80){out[k]=v;} if(typeof v==='object'&&v!==null){var sub=findIds(v,depth+1); for(var sk in sub){ if(out[sk]===undefined) out[sk]=sub[sk]; }} }catch(e){} } return out;} var res={}; for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i); if(!k) continue; if(k.indexOf('userinfo')>=0||k.indexOf('allGlobal')>=0||k.indexOf('allSubsystem')>=0||k.indexOf('user_data')>=0||k.indexOf('current_role')>=0||k.indexOf('profile')>=0){ try{var v=JSON.parse(localStorage.getItem(k)); var ids=findIds(v,0); if(Object.keys(ids).length) res[k]=ids;}catch(e){} } } return JSON.stringify(res).slice(0,1500);}catch(e){return String(e);}})();") { raw ->
                                        val cleaned = raw?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                                        ApiDebug.log("LS_IDS ${cleaned}")
                                    }
                                }
                                dumpSpa()
                                Handler(Looper.getMainLooper()).postDelayed({ dumpSpa() }, 4000)
                                Handler(Looper.getMainLooper()).postDelayed({ dumpSpa() }, 9000)
                            }
                        }
                        hiddenWebView.value = this
                        loadUrl(api.host + "/diary/schedule")
                    }
                },
                modifier = Modifier.size(1.dp).alpha(0f)
            )
            // Top bar
            Surface(color = C.bg) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tab.label, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = C.text)
                        Text(
                            when (tab) {
                                Tab.Home -> "Обзор на сегодня"
                                Tab.Schedule -> "Уроки по дням"
                                Tab.Homework -> "Что нужно сделать"
                                Tab.Grades -> "Успеваемость"
                                Tab.Rating -> "Лидерборд класса"
                            },
                            fontSize = 13.sp, color = C.muted
                        )
                    }
                    IconButton(
                        onClick = { if (state.selectedStudentId.isNotBlank()) loadAll() else loadProfile() },
                        modifier = Modifier.clip(CircleShape).background(C.surface)
                    ) { Icon(Icons.Rounded.Refresh, "Обновить", tint = C.primary) }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            showWeather = true
                            if (weatherLine.isBlank() && !weatherLoading) {
                                weatherLoading = true
                                weatherErr = null
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { runCatching { fetchWeatherByIp() } }
                                    res.onSuccess { (city, line) -> weatherCity = city; weatherLine = line }
                                        .onFailure { weatherErr = "Не удалось определить погоду: ${it.message}" }
                                    weatherLoading = false
                                }
                            }
                        },
                        modifier = Modifier.clip(CircleShape).background(C.surface)
                    ) { Text("☁️", fontSize = 18.sp) }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = { showGifts = true },
                        modifier = Modifier.clip(CircleShape).background(C.surface)
                    ) { Icon(Icons.Rounded.CardGiftcard, "Подарки", tint = C.primary) }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = { showSettings = true },
                        modifier = Modifier.clip(CircleShape).background(C.surface)
                    ) { Icon(Icons.Rounded.Settings, "Настройки", tint = C.muted) }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(C.primary, C.primary2))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = state.avatarUrl,
                                contentDescription = "Аватар",
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                            )
                        } else {
                            Text(
                                (currentStudent()?.initials() ?: "У"),
                                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            if (state.students.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    items(state.students) { s ->
                        val id = s.bestStudentId() ?: ""
                        val selected = id == state.selectedStudentId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                state = state.copy(selectedStudentId = id)
                                onStudentRemember(id, s.displayName())
                                loadAll(id, state.selectedDate)
                            },
                            label = { Text(s.displayName(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = C.primarySoft,
                                selectedLabelColor = C.primary
                            )
                        )
                    }
                }
            }

        if (state.sessionExpired) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.amberSoft).padding(12.dp)) {
                Column {
                    Text("Сессия истекла. Войдите снова через Госуслуги.", color = C.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onLogout, shape = RoundedCornerShape(10.dp)) { Text("Войти снова") }
                }
            }
        } else if (state.error != null) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.roseSoft).padding(12.dp)) {
                Column {
                    Text(state.error!!, color = C.rose, fontSize = 13.sp)
                }
            }
        }

            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() + slideInVertically { it / 20 } togetherWith fadeOut() + slideOutVertically { -it / 20 } },
                label = "tab"
            ) { t ->
                when (t) {
                    Tab.Home -> HomePage(state, onGo = { tab = it }, onReload = { loadAll() })
                    Tab.Schedule -> SchedulePage(state, onDateChange = { d -> state = state.copy(selectedDate = d); loadAll(state.selectedStudentId, d) })
                    Tab.Homework -> HomeworkPage(state)
                    Tab.Grades -> GradesPage(state)
                    Tab.Rating -> RatingPage(state, currentStudent())
                }
            }


            if (updateAvailableVersion != null && updateAvailableVersion != updateDismissedVersion) {
                AlertDialog(
                    onDismissRequest = { updateDismissedVersion = updateAvailableVersion },
                    title = {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Обновите приложение", modifier = Modifier.weight(1f), fontWeight = FontWeight.ExtraBold)
                            IconButton(onClick = { updateDismissedVersion = updateAvailableVersion }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                            }
                        }
                    },
                    text = {
                        Column {
                            Text("Доступна новая версия $updateAvailableVersion. У вас установлена ${com.custvnik.app.BuildConfig.VERSION_NAME}.")
                            if (updateMsg != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(updateMsg!!, color = C.muted, fontSize = 13.sp)
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = { installLatestUpdate() }, enabled = !updateInstalling, shape = RoundedCornerShape(12.dp)) {
                            Text(if (updateInstalling) "Скачивание..." else "Обновить")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { updateDismissedVersion = updateAvailableVersion }) {
                            Text("Отмена")
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    containerColor = C.surface
                )
            }

            if (showWeather) {
                var wMax by remember { mutableStateOf(false) }
                var wMin by remember { mutableStateOf(false) }
                if (wMin) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Surface(onClick = { wMin = false }, shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp), color = Color(0xFFEDEDED), shadowElevation = 6.dp) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Погода — ${if (weatherCity.isNotBlank()) weatherCity else "город"}", color = Color(0xFF222222), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(10.dp))
                                Text("нажмите, чтобы открыть", color = Color(0xFF666666), fontSize = 11.sp)
                            }
                        }
                    }
                } else {
                    val wMod = if (wMax) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable { /* backdrop */ })
                        Surface(modifier = wMod, shape = if (wMax) RoundedCornerShape(0.dp) else RoundedCornerShape(10.dp), color = C.surface, shadowElevation = 14.dp) {
                            Column {
                                Row(Modifier.fillMaxWidth().background(C.surfaceVariant).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Погода", color = C.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                    WindowCtl("min") { wMin = true }
                                    Spacer(Modifier.width(2.dp))
                                    WindowCtl(if (wMax) "restore" else "max") { wMax = !wMax }
                                    Spacer(Modifier.width(2.dp))
                                    WindowCtl("close") { showWeather = false }
                                }
                                Column(Modifier.padding(16.dp)) {
                                    if (weatherLoading) {
                                        Text("Определяем город и погоду...", color = C.muted)
                                    } else if (weatherErr != null) {
                                        Text(weatherErr!!, color = C.rose, fontSize = 13.sp)
                                        Spacer(Modifier.height(10.dp))
                                        Button(onClick = {
                                            weatherLoading = true; weatherErr = null
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) { runCatching { fetchWeatherByIp() } }
                                                res.onSuccess { (city, line) -> weatherCity = city; weatherLine = line }
                                                    .onFailure { weatherErr = "Не удалось определить погоду: ${it.message}" }
                                                weatherLoading = false
                                            }
                                        }) { Text("Повторить") }
                                    } else {
                                        Text(weatherCity.ifBlank { "Ваш город" }, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.text)
                                        Spacer(Modifier.height(8.dp))
                                        Text(weatherLine.ifBlank { "Нет данных" }, fontSize = 16.sp, color = C.text)
                                        Spacer(Modifier.height(12.dp))
                                        Text("Показываем только город (без точного адреса).", fontSize = 12.sp, color = C.muted)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showGifts) {
                GiftsSheet(userId = state.selectedStudentId, onClose = { showGifts = false })
            }

            if (showSettings) {
                SettingsSheet(
                    currentIcon = savedIcon,
                    currentStyle = savedStyle,
                    onSelectIcon = { icon ->
                        scope.launch { store.saveIcon(icon) }
                        applyAppIcon(context, icon)
                    },
                    onSelectStyle = { st -> scope.launch { store.saveStyle(st) } },
                    onLogout = { showSettings = false; onLogout() },
                    onClose = { showSettings = false }
                )
            }
        }
        if (savedStyle == "winter") SnowOverlay()
        }
    }
}

@Composable
fun HomePage(state: UiState, onGo: (Tab) -> Unit, onReload: () -> Unit) {
    val today = LocalDate.now()
    val fmt = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale("ru"))
    val studentName = state.profile?.displayName()?.takeIf { it.isNotBlank() && it != "Ученик" } ?: state.savedName.takeIf { it.isNotBlank() } ?: "Ученик"
    val classLabel = listOfNotNull(state.profile?.className?.takeIf { it.isNotBlank() }, state.profile?.classUnitName?.takeIf { it.isNotBlank() }, state.profile?.schoolName?.takeIf { it.isNotBlank() }, state.profile?.school?.name?.takeIf { it.isNotBlank() }).distinct().joinToString(" · ")
    val avg = state.marks.mapNotNull { it.avg().replace(',', '.').toDoubleOrNull() }.let { if (it.isEmpty()) null else it.average() }
    val hwCount = state.homework.count { it.isDone != true }
    val lessonsToday = state.schedule.size

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF5B6CFF), Color(0xFF8A66FF))))
                    .padding(22.dp)
            ) {
                Column(Modifier.padding(end = 80.dp)) {
                    Text("Добро пожаловать 👋", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("Привет, ${studentName.split(" ").getOrNull(1) ?: studentName.split(" ").firstOrNull() ?: "ученик"}!", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Вот что у тебя сегодня. Всё под контролем.", color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp)
                    if (classLabel.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(classLabel, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(today.format(fmt).replaceFirstChar { it.uppercase() }, Color.White.copy(alpha = 0.18f), Color.White)
                        Pill(if (state.loading) "Обновляем..." else "Подключено", Color.White.copy(alpha = 0.18f), Color.White)
                    }

                }
                Text("📘", fontSize = 54.sp, modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp))
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Средний балл", if (avg != null) String.format(Locale.US, "%.2f", avg) else "—", Icons.Rounded.TrendingUp, C.blueSoft, C.blue, Modifier.weight(1f))
                StatCard("Домашка", if (state.homework.isEmpty() && state.loading) "—" else hwCount.toString(), Icons.Rounded.AssignmentTurnedIn, C.greenSoft, C.green, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Уроков сегодня", if (state.loading && state.schedule.isEmpty()) "—" else lessonsToday.toString(), Icons.Rounded.CalendarMonth, C.primarySoft, C.primary, Modifier.weight(1f))
                StatCard("Оценок", if (state.marks.isEmpty() && state.loading) "—" else state.marks.sumOf { it.marks.size }.toString(), Icons.Rounded.Star, C.amberSoft, C.amber, Modifier.weight(1f))
            }
        }

        item {
            SectionHeader("Расписание на сегодня", "Все") { onGo(Tab.Schedule) }
            CardBlock {
                if (state.loading && state.schedule.isEmpty()) {
                    Repeat(3) { SkeletonRow() }
                } else if (state.schedule.isEmpty()) {
                    EmptyBox("📅", "На сегодня уроков нет")
                } else {
                    state.schedule.take(5).forEachIndexed { i, a ->
                        LessonRow(a)
                        if (i < minOf(state.schedule.size, 5) - 1) DividerLine()
                    }
                }
            }
        }

        item {
            SectionHeader("Ближайшая домашка", "Все") { onGo(Tab.Homework) }
            CardBlock {
                val items = state.homework.filter { it.isDone != true }.take(4)
                if (state.loading && state.homework.isEmpty()) {
                    Repeat(2) { SkeletonRow() }
                } else if (items.isEmpty()) {
                    EmptyBox("📚", "Домашних заданий нет")
                } else {
                    items.forEachIndexed { i, hw ->
                        HomeworkRow(hw)
                        if (i < items.lastIndex) DividerLine()
                    }
                }
            }
        }

        item {
            SectionHeader("Последние оценки", "Все") { onGo(Tab.Grades) }
            CardBlock {
                val recent = state.marks.flatMap { subj -> subj.marks.map { m -> subj.title() to m } }.take(6)
                if (state.loading && state.marks.isEmpty()) {
                    Repeat(2) { SkeletonRow() }
                } else if (recent.isEmpty()) {
                    EmptyBox("📊", "Оценок пока нет")
                } else {
                    recent.forEachIndexed { i, (subj, mark) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(subj, fontWeight = FontWeight.SemiBold, color = C.text, fontSize = 14.sp)
                                Text(mark.comment ?: "Оценка", color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            MarkChip(mark.display())
                        }
                        if (i < recent.lastIndex) DividerLine()
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
fun SchedulePage(state: UiState, onDateChange: (LocalDate) -> Unit) {
    val date = state.selectedDate
    val fmt = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale("ru"))
    val days = (-2..10).map { LocalDate.now().plusDays(it.toLong()) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            CardBlock {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = { onDateChange(date.minusDays(1)) }) { Icon(Icons.Rounded.ChevronLeft, null) }
                    Text(date.format(fmt).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = C.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onDateChange(date.plusDays(1)) }) { Icon(Icons.Rounded.ChevronRight, null) }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(days) { d ->
                        val selected = d == date
                        val isToday = d == LocalDate.now()
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) C.primary else Color(0xFFF4F5F9))
                                .clickable { onDateChange(d) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(d.format(DateTimeFormatter.ofPattern("EE", Locale("ru"))).uppercase(), fontSize = 10.sp, color = if (selected) Color.White.copy(0.8f) else C.muted, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(d.dayOfMonth.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else C.text)
                            if (isToday && !selected) {
                                Spacer(Modifier.height(2.dp))
                                Box(Modifier.size(4.dp).clip(CircleShape).background(C.primary))
                            }
                        }
                    }
                }
            }
        }

        item {
            CardBlock {
                if (state.loading && state.schedule.isEmpty()) {
                    Repeat(4) { SkeletonRow() }
                } else if (state.schedule.isEmpty()) {
                    EmptyBox("📅", "Нет уроков на этот день")
                } else {
                    state.schedule.forEachIndexed { i, a ->
                        LessonRow(a, showTeacher = true)
                        if (i < state.schedule.lastIndex) DividerLine()
                    }
                }
            }
        }
    }
}

@Composable
fun HomeworkPage(state: UiState) {
    var filter by remember { mutableStateOf("upcoming") }
    val today = LocalDate.now().toString()
    val items = when (filter) {
        "past" -> state.homework.filter { it.dueDate() < today }
        "all" -> state.homework
        else -> state.homework.filter { it.dueDate() >= today || it.dueDate().isBlank() }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SegChip("Предстоящие", filter == "upcoming") { filter = "upcoming" }
                SegChip("Прошедшие", filter == "past") { filter = "past" }
                SegChip("Все", filter == "all") { filter = "all" }
            }
        }
        item {
            CardBlock {
                if (state.loading && state.homework.isEmpty()) {
                    Repeat(4) { SkeletonRow() }
                } else if (items.isEmpty()) {
                    EmptyBox("📚", "Домашних заданий нет")
                } else {
                    items.forEachIndexed { i, hw ->
                        HomeworkRow(hw, expanded = true)
                        if (i < items.lastIndex) DividerLine()
                    }
                }
            }
        }
    }
}

@Composable
fun GradesPage(state: UiState) {
    var tab by remember { mutableStateOf("current") }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SegChip("Текущие", tab == "current") { tab = "current" }
                SegChip("Итоговые", tab == "final") { tab = "final" }
            }
        }
        if (state.loading && state.marks.isEmpty()) {
            item { CardBlock { Repeat(5) { SkeletonRow() } } }
        } else if (state.marks.isEmpty()) {
            item { CardBlock { EmptyBox("📊", "Оценок пока нет") } }
        } else {
            if (tab == "current") {
                items(state.marks) { subj ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(subj.title(), fontWeight = FontWeight.Bold, color = C.text, fontSize = 15.sp)
                                    if (subj.avg().isNotBlank()) Text("Средний балл: ${subj.avg()}", color = C.muted, fontSize = 12.sp)
                                }
                                if (subj.avg().isNotBlank()) {
                                    val v = subj.avg().replace(',', '.').toDoubleOrNull()
                                    val color = when {
                                        v == null -> C.primarySoft
                                        v >= 4.5 -> C.greenSoft
                                        v >= 3.5 -> C.blueSoft
                                        v >= 2.5 -> C.amberSoft
                                        else -> C.roseSoft
                                    }
                                    val tcolor = when {
                                        v == null -> C.primary
                                        v >= 4.5 -> C.green
                                        v >= 3.5 -> C.blue
                                        v >= 2.5 -> C.amber
                                        else -> C.rose
                                    }
                                    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(color).padding(horizontal = 10.dp, vertical = 6.dp)) {
                                        Text(subj.avg(), color = tcolor, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    }
                                }
                            }
                            if (subj.marks.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    subj.marks.take(20).forEach { m -> MarkChip(m.display()) }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    CardBlock {
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text("Предмет", modifier = Modifier.weight(1f), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Итог", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        DividerLine()
                        state.marks.forEachIndexed { i, subj ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(subj.title(), modifier = Modifier.weight(1f), color = C.text, fontSize = 14.sp)
                                val final = subj.finalMark ?: subj.periods.lastOrNull()?.let { it.value ?: it.markValue } ?: "—"
                                MarkChip(final)
                            }
                            if (i < state.marks.lastIndex) DividerLine()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RatingPage(state: UiState, me: Profile?) {
    val myId = me?.studentId ?: me?.id
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            CardBlock {
                Text("Рейтинг класса", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = C.text)
                Spacer(Modifier.height(4.dp))
                Text("Имена участников отображаются полностью.", color = C.muted, fontSize = 13.sp)
            }
        }

        if (state.loading && state.rating.isEmpty()) {
            item { CardBlock { Repeat(5) { SkeletonRow() } } }
        } else if (state.rating.isEmpty()) {
            item {
                CardBlock {
                    EmptyBox("🏆", "Рейтинг пока не загрузился")
                    if (state.ratingError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "API рейтинга на этом портале может отличаться. Ошибка: ${state.ratingError}",
                            color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "При этом имена в данных, которые отдаёт API, нигде не скрываются клиентом.",
                        color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val sorted = state.rating.sortedBy { it.placeValue().takeIf { p -> p > 0 } ?: 9999 }
            // podium top 3
            val top3 = sorted.take(3)
            if (top3.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                        val order = listOf(1, 0, 2) // 2nd, 1st, 3rd
                        order.forEach { idx ->
                            val item = top3.getOrNull(idx)
                            val place = item?.placeValue()?.takeIf { it > 0 } ?: (idx + 1)
                            val height = when (place) { 1 -> 130.dp; 2 -> 105.dp; else -> 92.dp }
                            val color = when (place) { 1 -> Color(0xFFFFF3D6); 2 -> Color(0xFFF2F4F8); else -> Color(0xFFFFEFE6) }
                            val accent = when (place) { 1 -> C.amber; 2 -> Color(0xFF8A90A6); else -> Color(0xFFD88A5A) }
                            Column(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(color).padding(10.dp).height(height),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (place == 1) "👑" else "#$place", fontSize = 18.sp, color = accent, fontWeight = FontWeight.ExtraBold)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        item?.displayName() ?: "—",
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = C.text,
                                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(item?.scoreValue() ?: "—", fontSize = 12.sp, color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(sorted) { _, item ->
                val isMe = myId != null && (item.studentId == myId || item.personId == myId)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isMe) C.primarySoft else Color.White)
                        .border(1.dp, if (isMe) Color(0xFFD7DCFF) else C.line, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (isMe) C.primary else Color(0xFFF3F4F8)),
                        contentAlignment = Alignment.Center
                    ) {
                        val p = item.placeValue()
                        Text(
                            if (p > 0) "$p" else "•",
                            color = if (isMe) Color.White else C.text,
                            fontWeight = FontWeight.ExtraBold, fontSize = 14.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.displayName(),
                            fontWeight = FontWeight.Bold, color = C.text, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(item.className ?: "Ученик", color = C.muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(item.scoreValue(), fontWeight = FontWeight.ExtraBold, color = C.primary, fontSize = 15.sp)
                        Text("балл", color = C.muted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/* ---------- Helpers ---------- */

@Composable
fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = C.text, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action, color = C.primary, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun CardBlock(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun StatCard(label: String, value: String, icon: ImageVector, bg: Color, tint: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(label, fontSize = 12.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = C.text)
            }
        }
    }
}

@Composable
fun LessonRow(a: Activity, showTeacher: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(54.dp), horizontalAlignment = Alignment.Start) {
            Text(a.timeStart().ifBlank { "—" }, fontWeight = FontWeight.Bold, color = C.text, fontSize = 14.sp)
            Text(a.timeEnd(), color = C.muted, fontSize = 11.sp)
        }
        Box(Modifier.padding(top = 4.dp).size(8.dp).clip(CircleShape).background(C.primary))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.lessonNum()?.let { "$it. " } ?: "", color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(a.title(), fontWeight = FontWeight.SemiBold, color = C.text, fontSize = 14.sp)
            }
            val meta = listOfNotNull(a.roomLabel().takeIf { it.isNotBlank() }?.let { "каб. $it" }, a.teacherName().takeIf { showTeacher && it.isNotBlank() }).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            if (!a.homework.isNullOrBlank()) {
                Text("ДЗ: ${a.homework}", color = C.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (a.marks.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { a.marks.forEach { MarkChip(it.display()) } }
        }
    }
}

@Composable
fun HomeworkRow(hw: HomeworkItem, expanded: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 2.dp).size(36.dp).clip(RoundedCornerShape(10.dp)).background(C.primarySoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MenuBook, null, tint = C.primary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(hw.subjectTitle(), fontWeight = FontWeight.SemiBold, color = C.text, fontSize = 14.sp)
            Text(hw.text(), color = C.muted, fontSize = 13.sp, maxLines = if (expanded) 6 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            val due = hw.dueDate().take(10)
            if (due.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Pill("Сдать: $due", C.amberSoft, Color(0xFFB26A00))
            }
        }
    }
}

@Composable
fun MarkChip(value: String) {
    val v = value.replace(',', '.').toDoubleOrNull()
    val bg = when {
        value.isBlank() || value == "—" -> Color(0xFFF3F4F8)
        v == null -> C.primarySoft
        v >= 4.5 -> C.greenSoft
        v >= 3.5 -> C.blueSoft
        v >= 2.5 -> C.amberSoft
        else -> C.roseSoft
    }
    val fg = when {
        value.isBlank() || value == "—" -> C.muted
        v == null -> C.primary
        v >= 4.5 -> C.green
        v >= 3.5 -> C.blue
        v >= 2.5 -> C.amber
        else -> C.rose
    }
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Text(value.ifBlank { "—" }, color = fg, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color) {
    Box(Modifier.clip(RoundedCornerShape(999.dp)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SegChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (selected) C.primary else Color.White)
            .border(1.dp, if (selected) C.primary else C.line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(label, color = if (selected) Color.White else C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun EmptyBox(emoji: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 34.sp)
        Spacer(Modifier.height(10.dp))
        Text(text, color = C.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun SkeletonRow() {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF0F2F7)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFF0F2F7)))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFF5F6FA)))
        }
    }
}

@Composable
fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
}

@Composable
fun Repeat(n: Int, block: @Composable () -> Unit) { repeat(n) { block() } }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PortalWebPage(host: String, cookieHeader: String) {
    var currentUrl by remember { mutableStateOf("$host/webapi/student/diary") }
    var loading by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val store = remember { Store(context) }
    val scope = rememberCoroutineScope()

    // sync cookies into WebView cookie manager
    LaunchedEffect(host, cookieHeader) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cookieHeader.split(";").forEach { part ->
            val trimmed = part.trim()
            if (trimmed.contains("=")) {
                cm.setCookie(host, trimmed)
                cm.setCookie("$host/", trimmed)
            }
        }
        cm.flush()
    }

    Column(Modifier.fillMaxSize()) {
        // quick links
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { SegChip("Главная", currentUrl == "$host/" ) { currentUrl = "$host/" } }
            item { SegChip("Дневник", currentUrl.contains("diary")) { currentUrl = "$host/webapi/student/diary" } }
            item { SegChip("Расписание", currentUrl.contains("schedule")) { currentUrl = "$host/webapi/student/diary/schedule" } }
            item { SegChip("Оценки", currentUrl.contains("marks") || currentUrl.contains("progress")) { currentUrl = "$host/webapi/student/diary/marks" } }
            item { SegChip("Домашка", currentUrl.contains("homework")) { currentUrl = "$host/webapi/student/diary/homeworks" } }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.primary)
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = false
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { loading = true; if (url != null) currentUrl = url }
                        override fun onPageFinished(view: WebView?, url: String?) {
                            loading = false
                            if (url != null) currentUrl = url
                            // save fresh cookies for native API
                            try {
                                val cm = CookieManager.getInstance()
                                val cookies = (cm.getCookie(url) ?: "") + "; " + (cm.getCookie(host) ?: "")
                                val token = Regex("aupd_token=([^;\\s]+)").find(cookies)?.groupValues?.get(1) ?: ""
                                if (cookies.length > 10) {
                                    scope.launch { store.saveAuth(token, cookies, host) }
                                }
                            } catch (_: Throwable) {}
                            // try to extract user name from page
                            try {
                                view?.evaluateJavascript("""(function(){
                                  try{
                                    var keys=['profile','user','userInfo','currentUser','student'];
                                    for(var i=0;i<keys.length;i++){var v=localStorage.getItem(keys[i]); if(v && v.indexOf('name')>-1) return v;}
                                    var t=document.body?document.body.innerText:'';
                                    return t.substring(0,500);
                                  }catch(e){return '';}
                                })()""") { raw ->
                                    try {
                                        val text = raw?.replace("\\n"," ")?.replace("\"","") ?: ""
                                        val m = Regex("last_?name\"?\\s*[:=]\\s*\"?([А-ЯЁA-Za-z-]{2,})").find(text)
                                        val f = Regex("first_?name\"?\\s*[:=]\\s*\"?([А-ЯЁA-Za-z-]{2,})").find(text)
                                        val name = listOfNotNull(m?.groupValues?.get(1), f?.groupValues?.get(1)).joinToString(" ")
                                        if (name.length > 4) {
                                            scope.launch { store.saveName(name) }
                                        }
                                    } catch (_: Throwable) {}
                                }
                            } catch (_: Throwable) {}
                        }
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                    }
                    loadUrl(currentUrl)
                }
            },
            update = { view ->
                if (view.url != currentUrl) view.loadUrl(currentUrl)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    currentIcon: String,
    currentStyle: String,
    onSelectIcon: (String) -> Unit,
    onSelectStyle: (String) -> Unit,
    onLogout: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    var showDiag by remember { mutableStateOf(false) }
    var showEaster by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = C.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Настройки", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = C.text)
            Spacer(Modifier.height(16.dp))


            Text("Стиль", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.text)
            Text("По умолчанию: Material 3", fontSize = 12.sp, color = C.muted)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StyleChoice("M3", currentStyle == "m3" || (currentStyle != "standard" && currentStyle != "winter"), { onSelectStyle("m3") })
                StyleChoice("Стандарт", currentStyle == "standard", { onSelectStyle("standard") })
                StyleChoice("Зимняя ночь", currentStyle == "winter", { onSelectStyle("winter") })
            }

            Spacer(Modifier.height(18.dp))
            Text("Иконка приложения", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.text)
            Text("Выберите иконку (может потребоваться перезапуск лаунчера)", fontSize = 12.sp, color = C.muted)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconChoice(label = "Стандартная", selected = currentIcon != "alt", icon = "📘", onClick = { onSelectIcon("default") })
                IconChoice(label = "Новая", selected = currentIcon == "alt", icon = "🌟", onClick = { onSelectIcon("alt") })
            }

            Spacer(Modifier.height(24.dp))
            DividerLine()
            Spacer(Modifier.height(16.dp))

            Text("Обновление", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.text)
            Text(
                "Версия ${com.custvnik.app.BuildConfig.VERSION_NAME} (${com.custvnik.app.BuildConfig.VERSION_CODE})",
                fontSize = 12.sp,
                color = C.muted,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { showEaster = true },
                        onLongPress = { showDiag = !showDiag }
                    )
                }
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (updating) return@Button
                    updating = true
                    updateStatus = "Скачиваю обновление..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                val url = "https://github.com/solarsolaroff-creator/Custvnik/releases/download/latest/Custvnik.apk"
                                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                                conn.instanceFollowRedirects = true
                                conn.connectTimeout = 20000
                                conn.readTimeout = 60000
                                conn.connect()
                                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                                val file = File(dir, "Custvnik-latest.apk")
                                conn.inputStream.use { input -> file.outputStream().use { out -> input.copyTo(out) } }
                                file
                            }
                        }
                        res.onSuccess { file ->
                            updateStatus = "Скачано. Открываю установку..."
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/vnd.android.package-archive")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.onFailure { updateStatus = "Ошибка запуска установки: ${it.message}" }
                        }.onFailure { updateStatus = "Ошибка скачивания: ${it.message}" }
                        updating = false
                    }
                },
                enabled = !updating,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.primary)
            ) { Text(if (updating) "Скачивание..." else "Скачать и установить обновление", fontWeight = FontWeight.Bold) }
            if (updateStatus != null) {
                Spacer(Modifier.height(8.dp))
                Text(updateStatus!!, fontSize = 12.sp, color = C.muted)
            }
            if (showEaster) {
                var easterMax by remember { mutableStateOf(false) }
                var easterMin by remember { mutableStateOf(false) }
                if (easterMin) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Surface(
                            onClick = { easterMin = false },
                            shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                            color = Color(0xFFEDEDED),
                            shadowElevation = 6.dp
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("🖼️ custvnik.exe", fontSize = 13.sp, color = Color(0xFF222222), fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                } else {
                    androidx.compose.ui.window.Dialog(
                        onDismissRequest = { showEaster = false; easterMin = false; easterMax = false },
                        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = !easterMax)
                    ) {
                        Surface(
                            modifier = if (easterMax) Modifier.fillMaxSize() else Modifier.fillMaxWidth().padding(8.dp),
                            shape = if (easterMax) RoundedCornerShape(0.dp) else RoundedCornerShape(8.dp),
                            color = Color(0xFFF0F0F0),
                            shadowElevation = 12.dp
                        ) {
                            Column {
                                // Windows-like title bar
                                Row(
                                    Modifier.fillMaxWidth().background(Color(0xFFFFFFFF)).padding(start = 10.dp, end = 0.dp, top = 0.dp, bottom = 0.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("custvnik.png", fontSize = 13.sp, color = Color(0xFF111111), modifier = Modifier.weight(1f))
                                    // minimize
                                    Box(
                                        Modifier.size(width = 46.dp, height = 34.dp).clickable { easterMin = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Canvas(Modifier.size(10.dp, 10.dp)) {
                                            drawLine(Color(0xFF111111), start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f), end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f), strokeWidth = 1.5f)
                                        }
                                    }
                                    // maximize/restore
                                    Box(
                                        Modifier.size(width = 46.dp, height = 34.dp).clickable { easterMax = !easterMax },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Canvas(Modifier.size(10.dp, 10.dp)) {
                                            if (easterMax) {
                                                // restore: two overlapping squares
                                                drawRect(Color(0xFF111111), topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.28f, 0f), size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.72f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
                                                drawRect(Color(0xFFFFFFFF), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.28f), size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.72f))
                                                drawRect(Color(0xFF111111), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.28f), size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.72f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
                                            } else {
                                                drawRect(Color(0xFF111111), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
                                            }
                                        }
                                    }
                                    // close
                                    Box(
                                        Modifier.size(width = 46.dp, height = 34.dp).background(Color(0xFFE81123)).clickable { showEaster = false; easterMin = false; easterMax = false },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Canvas(Modifier.size(10.dp, 10.dp)) {
                                            drawLine(Color.White, start = androidx.compose.ui.geometry.Offset(0f, 0f), end = androidx.compose.ui.geometry.Offset(size.width, size.height), strokeWidth = 1.6f)
                                            drawLine(Color.White, start = androidx.compose.ui.geometry.Offset(size.width, 0f), end = androidx.compose.ui.geometry.Offset(0f, size.height), strokeWidth = 1.6f)
                                        }
                                    }
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .then(if (easterMax) Modifier.weight(1f) else Modifier.heightIn(min = 200.dp, max = 520.dp))
                                        .background(Color(0xFFF0F0F0))
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.easter_egg),
                                        contentDescription = "Пасхалка",
                                        modifier = Modifier.fillMaxWidth().then(if (easterMax) Modifier.fillMaxSize() else Modifier),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Fit
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (showDiag) {
                Spacer(Modifier.height(10.dp))
                CardBox {
                    Text("Диагностика (скрытая)", fontWeight = FontWeight.Bold, color = C.text)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val d = ApiDebug.dump()
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("diag", d))
                                updateStatus = "Диагностика скопирована"
                            }) { Text("Копировать") }
                            OutlinedButton(onClick = {
                                val d = ApiDebug.dump()
                                runCatching {
                                    val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                                    if (!dl.exists()) dl.mkdirs()
                                    val pub = java.io.File(dl, "Custvnik-diagnostics.txt")
                                    pub.writeText(d)
                                    runCatching {
                                        val f = java.io.File(context.cacheDir, "custvnik-diag.txt")
                                        f.writeText(d)
                                    }
                                    updateStatus = "Сохранено в Загрузки: ${pub.absolutePath}"
                                }.onFailure { updateStatus = "Ошибка сохранения: ${it.message}" }
                            }) { Text("В файл") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val d = ApiDebug.dump()
                                updateStatus = "Отправляю диагностику..."
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val conn = java.net.URL("https://custvnik-web-production.up.railway.app/diag/upload").openConnection() as java.net.HttpURLConnection
                                            conn.requestMethod = "POST"
                                            conn.setRequestProperty("Content-Type", "application/json")
                                            conn.doOutput = true
                                            conn.connectTimeout = 15000
                                            conn.readTimeout = 20000
                                            val body = org.json.JSONObject().put("app", "android").put("text", d).toString()
                                            conn.outputStream.use { it.write(body.toByteArray()) }
                                            val code = conn.responseCode
                                            val txt = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
                                            if (code !in 200..299) error("HTTP $code: ${txt.take(120)}")
                                            val json = runCatching { org.json.JSONObject(txt) }.getOrNull()
                                                ?: error("Сервер диагностики не обновлён. Нажмите «Копировать» и пришлите лог сюда.")
                                            val id = json.optString("id")
                                            if (id.isBlank()) error("Сервер не вернул id. Нажмите «Копировать» и пришлите лог сюда.")
                                            "https://custvnik-web-production.up.railway.app/diag/$id"
                                        }
                                    }
                                    res.onSuccess { link ->
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("diag", link))
                                        updateStatus = "Ссылка скопирована: $link"
                                    }.onFailure { e ->
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("diag", d))
                                        updateStatus = "Не отправилось: ${e.message}. Диагностика скопирована — вставьте сюда."
                                    }
                                }
                            }) { Text("Отправить мне") }
                            OutlinedButton(onClick = { showDiag = false }) { Text("Скрыть") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF5F6FA)).padding(10.dp).verticalScroll(rememberScrollState())) {
                            Text(ApiDebug.dump().ifBlank { "Пока пусто" }, fontSize = 10.sp, color = C.muted)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.roseSoft, contentColor = C.rose)
            ) {
                Text("Выйти из аккаунта", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun WindowCtl(kind: String, onClick: () -> Unit) {
    val close = kind == "close"
    Box(
        Modifier.size(width = 46.dp, height = 34.dp)
            .background(if (close) Color(0xFFC42B1C) else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        val c = if (close) Color.White else Color(0xFF1A1A1A)
        when (kind) {
            "min" -> Box(Modifier.size(10.dp, 1.dp).background(c))
            "max" -> Box(Modifier.size(9.dp, 9.dp).border(1.dp, c))
            "restore" -> Box(Modifier.size(10.dp, 10.dp)) {
                Box(Modifier.size(7.dp, 7.dp).align(Alignment.TopEnd).border(1.dp, c))
                Box(Modifier.size(7.dp, 7.dp).align(Alignment.BottomStart).background(Color(0xFFE8E8E8)).border(1.dp, c))
            }
            "close" -> Text("✕", color = c, fontSize = 12.sp)
        }
    }
}

@Composable
fun SnowOverlay() {
    val flakes = remember {
        List(70) { i ->
            val rnd = kotlin.random.Random(i * 9973 + 17)
            floatArrayOf(
                rnd.nextFloat(),                 // x
                rnd.nextFloat(),                 // start y
                0.4f + rnd.nextFloat() * 0.8f,   // speed
                1.5f + rnd.nextFloat() * 3.5f,   // radius
                0.25f + rnd.nextFloat() * 0.55f  // alpha
            )
        }
    }
    val t = rememberInfiniteTransition(label = "snow")
    val y = t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 9000, easing = LinearEasing), RepeatMode.Restart),
        label = "snowY"
    )
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        flakes.forEach { f ->
            val x = f[0] * w
            val yy = ((f[1] + y.value * f[2]) % 1f) * h
            drawCircle(
                color = Color.White.copy(alpha = f[4]),
                radius = f[3],
                center = androidx.compose.ui.geometry.Offset(x, yy)
            )
        }
    }
}

@Composable
fun StyleChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) C.primarySoft else C.surface)
            .border(1.5.dp, if (selected) C.primary else C.line, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) C.primary else C.text)
    }
}

@Composable
fun IconChoice(label: String, selected: Boolean, icon: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) C.primarySoft else C.surface)
            .border(2.dp, if (selected) C.primary else C.line, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(C.primary, C.primary2))),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 30.sp) }
        Spacer(Modifier.height(10.dp))
        Text(label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) C.primary else C.text)
    }
}

@Composable
fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.surface).border(1.dp, C.line, RoundedCornerShape(20.dp)).padding(14.dp), content = content)
}

data class GiftItem(val id: String, val title: String, val emoji: String, val price: Int, val rare: String)

private fun giftCatalog() = listOf(
    GiftItem("star", "Звезда", "⭐", 50, "Обычный"),
    GiftItem("fire", "Огонь", "🔥", 75, "Обычный"),
    GiftItem("cake", "Торт", "🎂", 100, "Обычный"),
    GiftItem("game", "Геймпад", "🎮", 150, "Редкий"),
    GiftItem("rocket", "Ракета", "🚀", 200, "Редкий"),
    GiftItem("diamond", "Алмаз", "💎", 350, "Эпик"),
    GiftItem("crown", "Корона", "👑", 500, "Легенда"),
    GiftItem("trophy", "Кубок", "🏆", 700, "Легенда"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GiftsSheet(userId: String = "", onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("custvnik_gifts", Context.MODE_PRIVATE) }
    var balance by remember { mutableStateOf(prefs.getInt("balance", 500)) }
    var owned by remember { mutableStateOf(prefs.getString("owned", "")!!.split(",").filter { it.isNotBlank() }) }
    var showcase by remember { mutableStateOf(prefs.getString("showcase", "")!!.split(",").filter { it.isNotBlank() }) }
    var msg by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<GiftItem?>(null) }
    val catalog = remember { giftCatalog() }
    val scope = rememberCoroutineScope()
    val server = "https://custvnik-web-production.up.railway.app"
    val uid = userId.ifBlank { "guest" }
    var toUser by remember { mutableStateOf("") }

    fun save() {
        prefs.edit().putInt("balance", balance).putString("owned", owned.joinToString(",")).putString("showcase", showcase.joinToString(",")).apply()
    }

    suspend fun serverPost(path: String, body: String): String = withContext(Dispatchers.IO) {
        val conn = java.net.URL(server + path).openConnection() as java.net.HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        stream.bufferedReader().readText()
    }

    fun syncFromServer() {
        scope.launch {
            runCatching {
                val txt = withContext(Dispatchers.IO) {
                    java.net.URL("$server/gifts/me?userId=$uid").openConnection().apply { connectTimeout = 10000; readTimeout = 10000 }.getInputStream().bufferedReader().readText()
                }
                val obj = org.json.JSONObject(txt)
                balance = obj.optInt("balance", balance)
                val arr = obj.optJSONArray("owned")
                if (arr != null) {
                    owned = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("giftId") }.filter { it.isNotBlank() }
                }
                save()
                msg = "Синхронизировано с сервером"
            }.onFailure { msg = "Сервер недоступен, локальный режим" }
        }
    }

    LaunchedEffect(Unit) { syncFromServer() }

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color.White) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Подарки", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = C.text)
                        Text("Отправляй подарки друзьям в Custvnik", fontSize = 13.sp, color = C.muted)
                    }
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(C.primarySoft).padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("$balance каст мани", color = C.primary, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            }

            if (msg != null) {
                item { Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.blueSoft).padding(12.dp)) { Text(msg!!, color = C.blue, fontSize = 13.sp) } }
            }

            item {
                AnimatedVisibility(visible = opened != null) {
                    val g = opened
                    if (g != null) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFFFFF3E0), Color(0xFFEDE7F6)))).padding(20.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(g.emoji, fontSize = 56.sp)
                                Spacer(Modifier.height(8.dp))
                                Text("Вы получили: ${g.title}!", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = C.text)
                                Spacer(Modifier.height(4.dp))
                                Text(g.rare, color = C.muted, fontSize = 13.sp)
                                Spacer(Modifier.height(10.dp))
                                TextButton(onClick = { opened = null }) { Text("Круто!") }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        val cost = 100
                        if (balance < cost) { msg = "Не хватает каст мани (нужно $cost)" ; return@Button }
                        val g = catalog.random()
                        scope.launch {
                            runCatching {
                                val txt = serverPost("/gifts/buy", "{\"userId\":\"$uid\",\"giftId\":\"${g.id}\"}")
                                val obj = org.json.JSONObject(txt)
                                if (obj.has("error")) { msg = obj.optString("error") } else {
                                    balance = obj.optInt("balance", balance - cost)
                                    val arr = obj.optJSONArray("owned")
                                    if (arr != null) owned = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("giftId") }.filter { it.isNotBlank() } else owned = owned + g.id
                                    save(); opened = g; msg = "Случайный подарок куплен за $cost каст мани"
                                }
                            }.onFailure {
                                balance -= cost; owned = owned + g.id; save(); opened = g; msg = "Случайный подарок куплен за $cost каст мани (локально)"
                            }
                        }
                    }, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = C.primary)) {
                        Text("Случайный подарок (100)", fontWeight = FontWeight.Bold)
                    }

                }
            }

            item { Text("Магазин", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.text) }

            items(catalog) { g ->
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(C.primarySoft), contentAlignment = Alignment.Center) {
                            Text(g.emoji, fontSize = 26.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.title, fontWeight = FontWeight.Bold, color = C.text)
                            Text("${g.rare} · ${g.price} каст мани", color = C.muted, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            if (balance < g.price) { msg = "Не хватает каст мани"; return@TextButton }
                            scope.launch {
                                runCatching {
                                    val txt = serverPost("/gifts/buy", "{\"userId\":\"$uid\",\"giftId\":\"${g.id}\"}")
                                    val obj = org.json.JSONObject(txt)
                                    if (obj.has("error")) { msg = obj.optString("error") } else {
                                        balance = obj.optInt("balance", balance - g.price)
                                        val arr = obj.optJSONArray("owned")
                                        if (arr != null) owned = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("giftId") }.filter { it.isNotBlank() } else owned = owned + g.id
                                        save(); msg = "Куплено: ${g.title} ${g.emoji}"
                                    }
                                }.onFailure {
                                    balance -= g.price; owned = owned + g.id; save(); msg = "Куплено локально: ${g.title} ${g.emoji}"
                                }
                            }
                        }) { Text("Купить") }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            runCatching {
                                val txt = withContext(Dispatchers.IO) { java.net.URL("$server/gifts/me?userId=$uid").openConnection().apply { connectTimeout=10000; readTimeout=10000 }.getInputStream().bufferedReader().readText() }
                                val obj = org.json.JSONObject(txt)
                                val inbox = obj.optJSONArray("inbox")
                                if (inbox == null || inbox.length() == 0) { msg = "Нет новых подарков"; return@launch }
                                val g0 = inbox.optJSONObject(0)
                                val ts = g0?.optLong("ts") ?: 0L
                                val giftId = g0?.optString("giftId") ?: ""
                                val from = g0?.optString("from") ?: ""
                                val claimTxt = serverPost("/gifts/claim", "{\"userId\":\"$uid\",\"ts\":$ts}")
                                val claimObj = org.json.JSONObject(claimTxt)
                                if (!claimObj.has("error")) {
                                    val g = catalog.find { it.id == giftId }
                                    owned = owned + giftId
                                    save()
                                    opened = g
                                    msg = "Подарок ${g?.emoji ?: "🎁"} получен от $from"
                                } else msg = claimObj.optString("error")
                            }.onFailure { msg = "Ошибка: ${it.message}" }
                        }
                    }) { Text("Забрать входящие") }
                }
            }
            item { Text("Мои подарки", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.text) }
            if (owned.isEmpty()) {
                item { Text("Пока нет подарков. Купите первый!", color = C.muted, fontSize = 13.sp) }
            } else {
                items(owned.mapIndexed { idx, id -> idx to id }) { (idx, id) ->
                    val g = catalog.find { it.id == id } ?: GiftItem(id, id, "🎁", 0, "Подарок")
                    CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(g.emoji, fontSize = 28.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.title, fontWeight = FontWeight.SemiBold, color = C.text)
                                Text(if (showcase.contains("$idx:$id")) "В витрине" else "В инвентаре", color = C.muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = {
                                val key = "$idx:$id"
                                showcase = if (showcase.contains(key)) showcase - key else showcase + key
                                save(); msg = if (showcase.contains(key)) "Добавлено в витрину" else "Убрано из витрины"
                            }) { Text(if (showcase.contains("$idx:$id")) "Убрать" else "В витрину") }
                        }
                    }
                }
            }

            item {
                CardBox {
                    Text("Отправка другу", fontWeight = FontWeight.Bold, color = C.text)
                    Spacer(Modifier.height(6.dp))
                    Text("Ваш ID: $uid", color = C.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = toUser, onValueChange = { toUser = it }, label = { Text("ID друга в Custvnik") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Выберите подарок для отправки:", color = C.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        catalog.take(4).forEach { g ->
                            OutlinedButton(onClick = {
                                if (toUser.isBlank()) { msg = "Введите ID друга"; return@OutlinedButton }
                                scope.launch {
                                    runCatching {
                                        val txt = serverPost("/gifts/send", "{\"userId\":\"$uid\",\"toUserId\":\"${toUser.trim()}\",\"giftId\":\"${g.id}\"}")
                                        val obj = org.json.JSONObject(txt)
                                        if (obj.has("error")) msg = obj.optString("error") else { balance = obj.optInt("balance", balance); save(); msg = "Отправлено ${g.emoji} пользователю ${toUser.trim()}" }
                                    }.onFailure { msg = "Ошибка отправки: ${it.message}" }
                                }
                            }) { Text(g.emoji) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Отправка работает через сервер Railway (реально между пользователями).", color = C.muted, fontSize = 12.sp)
                }
            }
        }
    }
}
