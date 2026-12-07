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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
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
     * Percentual na tela: corre até onde o andamento real confirma e, enquanto espera a rede,
     * avança devagar dentro da fase atual — nunca passa dela antes de ela terminar.
     */
    private fun startLoading() {
        animation?.cancel()
        parts.fill(0f)
        shown = 0
        catalogError = null
        loading = true
        animation = lifecycleScope.launch {
            while (isActive && shown < 100) {
                val target = LoadingPhases.target(parts)
                val cap = LoadingPhases.creepCap(parts)
                when {
                    // Sobe em passos de 1% num ritmo constante: mesmo quando várias partes terminam
                    // juntas, cada fase aparece em sequência, sem saltos.
                    shown < target -> { shown++; delay(38) }
                    // Esperando a rede: avança cada vez mais devagar dentro da fase em andamento.
                    catalogError == null && shown < cap -> { shown++; delay(320L + 90L * (shown - target)) }
                    else -> delay(60)
                }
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

    private sealed interface LoginAction {
        data object Resume : LoginAction
        class Credentials(val user: String, val password: String) : LoginAction
    }
}
