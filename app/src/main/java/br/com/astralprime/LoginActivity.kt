package br.com.astralprime

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

class LoginActivity : ComponentActivity() {
    private var user by mutableStateOf("")
    private var password by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var catalogProgress by mutableStateOf<Int?>(null)
    private var catalogStage by mutableStateOf("Preparando canais, filmes e séries")
    private var catalogError by mutableStateOf<String?>(null)
    private var expiredAccount = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        val prefs = getSharedPreferences(Api.PREFS, MODE_PRIVATE)
        user = prefs.getString(Api.K_USER, "").orEmpty()
        val legacyPassword = prefs.getString(Api.K_PASS, "").orEmpty()
        prefs.edit().remove(Api.K_PASS).apply()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, surface = Panel, onSurface = Color.White)) {
                val progress = catalogProgress
                if (progress == null) {
                    LoginScreen(user, password, busy, status, { user = it }, { password = it },
                        onLogin = ::login)
                } else {
                    CatalogLoadingScreen(progress, catalogStage, catalogError, onRetry = ::retryCatalog)
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    reportFullyDrawn()
                }
            }
        }
        if (Api.hasSavedLogin()) authenticate(LoginAction.Resume)
        else if (user.isNotEmpty() && legacyPassword.isNotEmpty())
            authenticate(LoginAction.Credentials(user, legacyPassword))
    }

    private fun login() {
        val username = user.trim()
        if (username.isEmpty() || password.isEmpty()) {
            status = "Informe usuário e senha do seu acesso."
            return
        }
        authenticate(LoginAction.Credentials(username, password))
    }

    private fun authenticate(action: LoginAction) {
        if (busy) return
        busy = true
        catalogProgress = null
        catalogError = null
        status = "Confirmando acesso…"
        lifecycleScope.launch {
            try {
                val expired = withContext(Dispatchers.IO) {
                    when (action) {
                        LoginAction.Resume -> Api.resume()
                        is LoginAction.Credentials -> Api.login(action.user, action.password)
                    }
                    val profile = Api.me(false)
                    Api.updateTrial(profile)
                    val expired = profile.optString("status") == "expirado"
                    Api.setCatalogCacheAllowed(!expired)
                    expired
                }
                password = ""
                expiredAccount = expired
                if (expired) enterHome() else loadCatalogThenEnter()
            } catch (error: Api.ApiException) {
                catalogProgress = null
                status = error.message ?: "Não foi possível confirmar o acesso."
            } finally {
                busy = false
            }
        }
    }

    private fun retryCatalog() {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try { loadCatalogThenEnter() } finally { busy = false }
        }
    }

    private suspend fun loadCatalogThenEnter() {
        catalogError = null
        catalogProgress = 0
        catalogStage = "Preparando canais, filmes e séries"
        try {
            prepareCatalog()
            enterHome()
        } catch (error: Api.ApiException) {
            when (error.code) {
                401 -> { catalogProgress = null; status = error.message ?: "Entre novamente para continuar." }
                403 -> {
                    expiredAccount = withContext(Dispatchers.IO) {
                        val updated = Api.me(true)
                        Api.updateTrial(updated)
                        (updated.optString("status") == "expirado").also { Api.setCatalogCacheAllowed(!it) }
                    }
                    if (expiredAccount) enterHome()
                    else catalogError = error.message ?: "Não foi possível carregar o catálogo."
                }
                else -> catalogError = error.message ?: "Não foi possível carregar o catálogo."
            }
        }
    }

    private fun enterHome() {
        startActivity(Intent(this@LoginActivity, HomeActivity::class.java).putExtra("open_account", expiredAccount))
        finish()
    }

    /** Pré-carrega tudo (CatalogPreload) e só chega a 100% quando canais, filmes, séries e Kids estão prontos. */
    private suspend fun prepareCatalog() = coroutineScope {
        var confirmed = 0
        val animation = launch {
            var shown = 0
            while (shown < 100) {
                // Anda suave até a etapa confirmada e "respira" devagar rumo à próxima, sem passar dela.
                val target = if (confirmed >= 100) 100 else minOf(99, confirmed + 6)
                if (shown < target) catalogProgress = ++shown
                delay(if (shown < confirmed) 12L else 260L)
            }
        }
        try {
            runInterruptible(Dispatchers.IO) {
                CatalogPreload.run(applicationContext) { percent, stage ->
                    runOnUiThread {
                        confirmed = maxOf(confirmed, percent)
                        catalogStage = stage
                    }
                }
            }
            confirmed = 100
            animation.join()
        } finally {
            animation.cancel()
        }
    }

    private sealed interface LoginAction {
        data object Resume : LoginAction
        class Credentials(val user: String, val password: String) : LoginAction
    }
}

private val Gold = Color(0xFFF2C35B)
private val Panel = Color(0xFF19152D)
private val Muted = Color(0xFFBAB5D4)

@Composable
private fun CatalogLoadingScreen(progress: Int, stage: String, error: String?, onRetry: () -> Unit) {
    var dots by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(450)
            dots = (dots + 1) % 4
        }
    }
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(error) { if (error != null) retryFocus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0xFF0D0B1A)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 480.dp).fillMaxWidth()
                .background(Panel, RoundedCornerShape(18.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(painterResource(R.drawable.ic_brand), "Astral Prime", Modifier.size(54.dp))
            Text(if (error == null) "Preparando tudo para você" else "O carregamento parou",
                color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("$progress%", color = Gold, fontSize = 20.sp)
            Box(Modifier.fillMaxWidth().heightIn(min = 7.dp)
                .background(Color(0xFF342C51), RoundedCornerShape(6.dp))) {
                if (progress > 0) Box(Modifier.fillMaxWidth(progress / 100f).heightIn(min = 7.dp)
                    .background(if (error == null) Gold else Color(0xFFFFA6B6), RoundedCornerShape(6.dp)))
            }
            if (error == null) {
                Text((if (progress >= 100) "Tudo pronto" else stage) + if (progress < 100) ".".repeat(dots) else "",
                    color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("Canais, filmes, séries e Kids ficam prontos agora; depois tudo abre na hora.",
                    color = Muted.copy(alpha = 0.75f), fontSize = 12.sp, textAlign = TextAlign.Center)
            } else {
                Text(error, color = Color(0xFFFFA6B6), fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Button(onClick = onRetry,
                    colors = ButtonDefaults.colors(containerColor = Gold, contentColor = Color(0xFF211606),
                        focusedContainerColor = Color(0xFFFFDC82), focusedContentColor = Color(0xFF211606)),
                    modifier = Modifier.fillMaxWidth().focusRequester(retryFocus)) {
                    Text("Tentar de novo", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    user: String, password: String, busy: Boolean, status: String,
    onUser: (String) -> Unit, onPassword: (String) -> Unit, onLogin: () -> Unit,
) {
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val loginFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { userFocus.requestFocus() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0D0B1A))) {
        val safeHorizontal = maxWidth * 0.05f
        val safeVertical = maxHeight * 0.05f
        val short = maxHeight < 350.dp
        val showLogo = maxHeight >= 430.dp
        val showTitle = maxHeight >= 270.dp
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = safeHorizontal, vertical = safeVertical)
                .widthIn(max = 520.dp).fillMaxWidth().background(Panel, RoundedCornerShape(18.dp))
                .padding(horizontal = 22.dp, vertical = if (short) 10.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (short) 5.dp else 10.dp),
        ) {
            if (showLogo) {
                Image(painterResource(R.drawable.ic_brand), "Astral Prime", Modifier.size(70.dp))
            }
            if (showTitle) {
                Text("Seu acesso à Astral Prime", color = Color.White, fontSize = if (short) 19.sp else 25.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            LoginField(user, onUser, "Usuário", busy, false, short, {
                passwordFocus.requestFocus()
            }, Modifier.focusRequester(userFocus).focusProperties { down = passwordFocus })
            LoginField(password, onPassword, "Senha", busy, true, short, onLogin,
                Modifier.focusRequester(passwordFocus).focusProperties { up = userFocus; down = loginFocus })
            Button(onClick = onLogin, enabled = !busy,
                colors = ButtonDefaults.colors(containerColor = Gold, contentColor = Color(0xFF211606),
                    focusedContainerColor = Color(0xFFFFDC82), focusedContentColor = Color(0xFF211606)),
                modifier = Modifier.fillMaxWidth().focusRequester(loginFocus)
                    .focusProperties { up = passwordFocus }) {
                Text("Entrar", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Text(status, color = if (busy) Muted else Color(0xFFFFA6B6), fontSize = 13.sp,
                minLines = 1, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LoginField(
    value: String, onChange: (String) -> Unit, label: String, busy: Boolean,
    masked: Boolean, short: Boolean, onIme: () -> Unit, modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(10.dp)
    BasicTextField(value = value, onValueChange = onChange, enabled = !busy, singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
        cursorBrush = SolidColor(Gold),
        visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (masked) KeyboardType.Password else KeyboardType.Text,
            imeAction = if (masked) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { onIme() }, onDone = { keyboard?.hide(); onIme() }),
        modifier = modifier.onFocusChanged { focused = it.isFocused }.fillMaxWidth()
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (!focused || key.keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER) false
                else {
                    if (key.action == android.view.KeyEvent.ACTION_DOWN && key.repeatCount == 0) keyboard?.show()
                    true
                }
            }
            .semantics { contentDescription = label },
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().heightIn(min = if (short) 36.dp else 48.dp)
                .background(Color(0xFF110F22), shape)
                .border(if (focused) 2.dp else 1.dp, if (focused) Gold else Color(0xFF494064), shape)
                .padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(label, color = Muted, fontSize = 16.sp)
                field()
            }
        })
}
