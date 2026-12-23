package br.com.astralprime

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Login e carregamento premium. Ao tocar em Entrar, a tela de carregamento assume já na
 * Inicialização (confirmação do acesso) e segue pelas fases Canais, Filmes, Séries, Kids e
 * Finalização. O percentual acompanha o andamento real (CatalogPreload) e só chega a 100%
 * com tudo pronto; se a senha estiver errada, volta ao login com o aviso.
 */
class LoginActivity : ComponentActivity() {
    private var user by mutableStateOf("")
    private var password by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var loading by mutableStateOf(false)
    private var shown by mutableStateOf(0)
    private var catalogError by mutableStateOf<String?>(null)
    private var expiredAccount = false

    /** Andamento real por fase: [inicialização, canais, filmes, séries, Kids, finalização]. */
    private val parts = FloatArray(LoadingPhases.COUNT)
    private var animation: Job? = null
    private var loadStart = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = ExitDialog.confirm(this@LoginActivity)
        })
        val prefs = getSharedPreferences(Api.PREFS, MODE_PRIVATE)
        user = prefs.getString(Api.K_USER, "").orEmpty()
        val legacyPassword = prefs.getString(Api.K_PASS, "").orEmpty()
        prefs.edit().remove(Api.K_PASS).apply()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, surface = Panel)) {
                if (loading) {
                    CatalogLoadingScreen(shown, catalogError, onRetry = ::retryCatalog)
                } else {
                    LoginScreen(user, password, busy, status, { user = it }, { password = it }, onLogin = ::login)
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
        status = ""
        startLoading()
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
                parts[LoadingPhases.INIT] = 1f
                if (expired) enterHome() else loadCatalogThenEnter()
            } catch (error: Api.ApiException) {
                stopLoading()
                status = error.message ?: "Não foi possível confirmar o acesso."
            } finally {
                busy = false
            }
        }
    }

    private fun retryCatalog() {
        if (busy) return
        busy = true
        catalogError = null
        lifecycleScope.launch {
            try { loadCatalogThenEnter() } finally { busy = false }
        }
    }

    private suspend fun loadCatalogThenEnter() {
        catalogError = null
        try {
            runInterruptible(Dispatchers.IO) {
                CatalogPreload.run(applicationContext) { snapshot ->
                    runOnUiThread { for (i in snapshot.indices) parts[i + 1] = maxOf(parts[i + 1], snapshot[i]) }
                }
            }
            parts.fill(1f)
            getSharedPreferences("catalog_sizes", MODE_PRIVATE).edit()
                .putLong(LAST_LOAD_MS, android.os.SystemClock.elapsedRealtime() - loadStart).apply()
            // Termina a contagem até 100% e deixa "Tudo pronto!" visível por um instante.
            while (shown < 100) delay(16)
            delay(750)
            enterHome()
        } catch (error: Api.ApiException) {
            when (error.code) {
                401 -> { stopLoading(); status = error.message ?: "Entre novamente para continuar." }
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

    /**
     * Percentual na tela: anda sempre, sem parar e sem saltos. O ritmo vem do tempo que o
     * carregamento levou da última vez neste aparelho (estimativa de 18 s na primeira): até esse
     * tempo o número vai a 90%; se demorar mais, segue cada vez mais devagar rumo a 98%. Se o
     * andamento real estiver à frente, o número acelera um pouco para alcançá-lo; quando tudo
     * termina, completa até 100% em cerca de 1,5 s.
     */
    private fun startLoading() {
        animation?.cancel()
        parts.fill(0f)
        shown = 0
        catalogError = null
        loading = true
        loadStart = android.os.SystemClock.elapsedRealtime()
        val expected = getSharedPreferences("catalog_sizes", MODE_PRIVATE)
            .getLong(LAST_LOAD_MS, 18_000L).coerceIn(4_000L, 90_000L).toFloat()
        animation = lifecycleScope.launch {
            var value = 0f
            var last = android.os.SystemClock.elapsedRealtime()
            var paused = 0L
            while (isActive && shown < 100) {
                delay(40)
                val now = android.os.SystemClock.elapsedRealtime()
                val step = (now - last) / 1000f
                last = now
                if (catalogError != null) { paused += (step * 1000).toLong(); continue }
                val real = LoadingPhases.target(parts).toFloat()
                val done = real >= 100f
                val f = (now - loadStart - paused) / expected
                val paced = if (f < 1f) 90f * f else 90f + 8f * (1f - kotlin.math.exp(-(f - 1f) * 1.5f))
                val goal = if (done) 100f else maxOf(paced, minOf(real, 98f))
                val gap = goal - value
                // Velocidade suave: alcança o alvo aos poucos (máx. 18%/s; 40%/s só no fim).
                val perSecond = if (gap > 0f) (gap * 1.6f).coerceIn(1.2f, if (done) 40f else 18f) else 0.4f
                value = minOf(if (done) 100f else 98f, value + perSecond * step)
                val whole = value.toInt()
                if (whole != shown) shown = whole
            }
        }
    }

    private fun stopLoading() {
        animation?.cancel()
        loading = false
        shown = 0
    }

    private fun enterHome() {
        startActivity(Intent(this@LoginActivity, HomeActivity::class.java).putExtra("open_account", expiredAccount))
        finish()
    }

    private companion object { const val LAST_LOAD_MS = "last_load_ms" }

    private sealed interface LoginAction {
        data object Resume : LoginAction
        class Credentials(val user: String, val password: String) : LoginAction
    }
}
