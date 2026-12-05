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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : ComponentActivity() {
    private var user by mutableStateOf("")
    private var password by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        val prefs = getSharedPreferences(Api.PREFS, MODE_PRIVATE)
        user = prefs.getString(Api.K_USER, "").orEmpty()
        val legacyPassword = prefs.getString(Api.K_PASS, "").orEmpty()
        prefs.edit().remove(Api.K_PASS).apply()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, surface = Panel, onSurface = Color.White)) {
                LoginScreen(user, password, busy, status, { user = it }, { password = it },
                    onLogin = ::login, onTrial = { authenticate(LoginAction.Trial) })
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
        status = "Confirmando acesso…"
        lifecycleScope.launch {
            try {
                val expired = withContext(Dispatchers.IO) {
                    when (action) {
                        LoginAction.Resume -> Api.resume()
                        LoginAction.Trial -> Api.startDeviceTrial(applicationContext)
                        is LoginAction.Credentials -> Api.login(action.user, action.password)
                    }
                    val profile = Api.me(false)
                    Api.updateTrial(profile)
                    val expired = profile.optString("status") == "expirado"
                    Api.setCatalogCacheAllowed(!expired)
                    expired
                }
                password = ""
                startActivity(Intent(this@LoginActivity, HomeActivity::class.java).putExtra("open_account", expired))
                finish()
            } catch (error: Api.ApiException) {
                status = error.message ?: "Não foi possível confirmar o acesso."
            } finally {
                busy = false
            }
        }
    }

    private sealed interface LoginAction {
        data object Resume : LoginAction
        data object Trial : LoginAction
        class Credentials(val user: String, val password: String) : LoginAction
    }
}

private val Gold = Color(0xFFF2C35B)
private val Panel = Color(0xFF19152D)
private val Muted = Color(0xFFBAB5D4)

@Composable
private fun LoginScreen(
    user: String, password: String, busy: Boolean, status: String,
    onUser: (String) -> Unit, onPassword: (String) -> Unit, onLogin: () -> Unit, onTrial: () -> Unit,
) {
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val loginFocus = remember { FocusRequester() }
    val trialFocus = remember { FocusRequester() }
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
                Image(painterResource(R.drawable.astral_mark), "Astral Prime", Modifier.size(70.dp))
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
                    .focusProperties { up = passwordFocus; down = trialFocus }) {
                Text("Entrar com usuário e senha", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Button(onClick = onTrial, enabled = !busy,
                colors = ButtonDefaults.colors(containerColor = Color(0xFF33294C), contentColor = Color.White,
                    focusedContainerColor = Color(0xFFEBDAB5), focusedContentColor = Color(0xFF211606)),
                modifier = Modifier.fillMaxWidth().focusRequester(trialFocus).focusProperties { up = loginFocus }) {
                Text("Testar 2 horas grátis", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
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
