package br.com.astralprime

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val Gold = Color(Ui.GOLD)
private val Panel = Color(0xFF19152D)
private val Muted = Color(0xFFB4AFCF)
private val Night = Color(0xFF06050F)
private val Violet = Color(0xFF7C5CFF)
private val Error = Color(0xFFFFA6B6)

/** Cores, letra e tamanho do resto do app. A Manrope é um arquivo variável, que exige Android 8. */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun BrandTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val assets = context.assets
    val family = remember {
        if (Build.VERSION.SDK_INT < 26) FontFamily.Default
        else FontFamily(listOf(500, 600, 700, 800).map { weight ->
            Font("fonts/Manrope.ttf", assets, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
        })
    }
    val density = LocalDensity.current
    val grow = maxOf(1f, Ui.screenScale(context)) // TV Box com densidade de monitor deixaria tudo pequeno
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, surface = Panel),
        typography = MaterialTheme.typography.run { copy(labelLarge = labelLarge.copy(fontFamily = family)) }) {
        CompositionLocalProvider(LocalDensity provides Density(density.density * grow, density.fontScale)) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = family, fontWeight = FontWeight.Medium), content)
        }
    }
}

/** As 6 fases da tela de carregamento, com a faixa de percentual e as frases de cada uma. */
internal object LoadingPhases {
    const val INIT = 0
    const val COUNT = 6

    class Phase(val name: String, val icon: Int, val start: Int, val end: Int, val messages: List<String>)

    val all = listOf(
        Phase("Inicialização", R.drawable.load_star, 0, 6, listOf(
            "Iniciando sua experiência...", "Sincronizando suas informações...",
            "Preparando seu entretenimento...", "Conectando aos servidores...")),
        Phase("Canais ao vivo", R.drawable.rail_live, 6, 36, listOf(
            "Preparando seus canais...", "Carregando as emissoras...", "Organizando as categorias...",
            "Sincronizando os canais regionais...", "Atualizando a programação...",
            "Organizando os canais esportivos...", "Finalizando sua grade de canais...")),
        Phase("Filmes", R.drawable.rail_movie, 36, 60, listOf(
            "Carregando seu catálogo de filmes...", "Organizando os gêneros cinematográficos...",
            "Atualizando os últimos lançamentos...", "Preparando os filmes mais assistidos...")),
        Phase("Séries", R.drawable.rail_series, 60, 82, listOf(
            "Carregando seu catálogo de séries...", "Sincronizando as coleções...",
            "Organizando temporadas e episódios...", "Atualizando os últimos lançamentos...",
            "Preparando as séries mais assistidas...", "Organizando suas categorias...")),
        Phase("Área Kids", R.drawable.rail_kids, 82, 92, listOf(
            "Preparando a diversão da criançada...", "Carregando filmes infantis...",
            "Organizando desenhos e animações...", "Preparando sua área Kids...")),
        Phase("Finalização", R.drawable.load_check, 92, 100, listOf(
            "Otimizando sua experiência...", "Preparando a interface...", "Finalizando os últimos detalhes...")),
    )
    const val DONE = "Tudo pronto! Seu entretenimento começa agora."

    /** Percentual confirmado: fases em ordem; uma fase só conta depois que as anteriores terminaram. */
    fun target(parts: FloatArray): Int {
        var value = 0f
        for (i in all.indices) {
            val p = all[i]
            val f = parts[i].coerceIn(0f, 1f)
            value = p.start + (p.end - p.start) * f
            if (f < 1f) break
        }
        return value.toInt().coerceIn(0, 100)
    }

    fun phaseOf(percent: Int): Int = all.indexOfFirst { percent < it.end }.let { if (it < 0) all.lastIndex else it }

    fun message(percent: Int): String {
        if (percent >= 100) return DONE
        val p = all[phaseOf(percent)]
        val local = (percent - p.start).toFloat() / (p.end - p.start)
        return p.messages[(local * p.messages.size).toInt().coerceIn(0, p.messages.lastIndex)]
    }
}

/** Logo com fundo transparente (brand_clear.png, gerado do ic_brand sem o quadrado escuro). */
@Composable
private fun BrandLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.brand_clear), "Astral Prime", modifier.size(size))
}

@Composable
internal fun CatalogLoadingScreen(progress: Int, error: String?, onRetry: () -> Unit) {
    val phase = LoadingPhases.phaseOf(progress)
    val retryFocus = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Night)) {
        val glow = Brush.radialGradient(listOf(Color(0xFF231654), Color(0xFF120C2E), Night),
            center = Offset(constraints.maxWidth / 2f, constraints.maxHeight * 0.42f),
            radius = constraints.maxWidth * 0.42f)
        Box(Modifier.fillMaxSize().background(glow))
        val short = maxHeight < 420.dp
        val narrow = maxWidth < 500.dp // celular em pé: a frase pode ocupar duas linhas
        Column(Modifier.align(Alignment.Center).padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            BrandLogo(if (short) 150.dp else 210.dp)
            Row(Modifier.padding(top = if (short) 12.dp else 26.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LoadingPhases.all.forEachIndexed { i, p ->
                    PhaseDot(p.icon, done = i < phase || progress >= 100, active = i == phase && progress < 100)
                }
            }
            val message = if (error != null) error else LoadingPhases.message(progress)
            AnimatedContent(targetState = message, label = "mensagem",
                transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                modifier = Modifier.padding(start = 24.dp, top = 26.dp, end = 24.dp).heightIn(min = if (narrow) 62.dp else 34.dp)) { text ->
                Text(text, color = when {
                    error != null -> Error
                    progress >= 100 -> Gold
                    else -> Color.White.copy(alpha = 0.88f)
                }, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 640.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (error != null) {
                LaunchedEffect(Unit) { retryFocus.requestFocus() } // aqui dentro: fora, o botão pode ainda não existir
                Button(onClick = onRetry,
                    colors = ButtonDefaults.colors(containerColor = Gold, contentColor = Color(0xFF211606),
                        focusedContainerColor = Color(0xFFFFDC82), focusedContentColor = Color(0xFF211606)),
                    modifier = Modifier.padding(top = 18.dp).focusRequester(retryFocus)) {
                    Text("Tentar de novo", fontWeight = FontWeight.Bold)
                }
            }
        }
        // Rodapé: fase à esquerda, percentual à direita e a barra de ponta a ponta.
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 48.dp, end = 44.dp, bottom = 22.dp),
            verticalAlignment = Alignment.Bottom) {
            val p = LoadingPhases.all[phase]
            Text("FASE ${phase + 1} DE ${LoadingPhases.COUNT} · ${p.name.uppercase()}",
                color = Color(0xFF8E8AA6), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.6.sp,
                modifier = Modifier.weight(1f).padding(bottom = 6.dp))
            Text("$progress%", color = Gold, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x1FFFFFFF))) {
            if (progress > 0) Box(Modifier.fillMaxWidth(progress / 100f).fillMaxHeight().background(
                Brush.horizontalGradient(listOf(Violet, Color(0xFFD9C2FF), Gold)), RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun PhaseDot(icon: Int, done: Boolean, active: Boolean) {
    val size by animateDpAsState(if (active) 56.dp else 46.dp, tween(260), label = "fase")
    val fill = if (active) Gold else Color(0x0DFFFFFF)
    val ring = when { active -> Gold; done -> Gold.copy(alpha = 0.85f); else -> Color(0x2EFFFFFF) }
    val tint = when { active -> Color(Ui.INK); done -> Gold; else -> Color(0x8CFFFFFF) }
    Box(Modifier.size(size).background(fill, CircleShape).border(1.5.dp, ring, CircleShape),
        contentAlignment = Alignment.Center) {
        Image(painterResource(icon), null, Modifier.size(size * 0.44f), colorFilter = ColorFilter.tint(tint))
    }
}

/** Fundo do login: céu estrelado, órbitas finas e um ponto dourado girando devagar. */
@Composable
private fun StarField(modifier: Modifier) {
    val stars = remember {
        val r = Random(7)
        List(110) { Triple(r.nextFloat(), r.nextFloat(), 0.25f + r.nextFloat() * 0.6f) }
    }
    val turn by rememberInfiniteTransition(label = "órbita").animateFloat(0f, 360f,
        infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "ângulo")
    Canvas(modifier) {
        drawRect(Brush.radialGradient(listOf(Color(0xFF231A5A), Color(0xFF110C2E), Night),
            center = Offset(size.width / 2f, size.height * 0.55f), radius = size.width * 0.55f))
        for ((x, y, a) in stars) drawCircle(Color.White.copy(alpha = a * 0.7f), radius = 1.1f + a,
            center = Offset(x * size.width, y * size.height))
        val c = Offset(size.width / 2f, size.height * 0.55f)
        for (k in 1..3) drawCircle(Color.White.copy(alpha = 0.06f), radius = size.height * (0.26f + 0.2f * k),
            center = c, style = Stroke(1.2f))
        val radius = size.height * 0.66f
        val rad = Math.toRadians(turn.toDouble() - 100.0)
        val dot = Offset(c.x + (radius * cos(rad)).toFloat(), c.y + (radius * sin(rad)).toFloat())
        drawCircle(Gold.copy(alpha = 0.25f), radius = 9f, center = dot)
        drawCircle(Gold, radius = 3.6f, center = dot)
    }
}

@Composable
internal fun LoginScreen(
    user: String, password: String, busy: Boolean, status: String,
    onUser: (String) -> Unit, onPassword: (String) -> Unit, onLogin: () -> Unit,
    onSite: (() -> Unit)?, // só no celular: na TV não há navegador
) {
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val revealFocus = remember { FocusRequester() }
    val loginFocus = remember { FocusRequester() }
    var reveal by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(60); userFocus.requestFocus() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Night)) {
        StarField(Modifier.fillMaxSize())
        val short = maxHeight < 470.dp
        val gap = if (short) 6.dp else 9.dp
        Column(
            Modifier.align(Alignment.Center).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 430.dp).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF241D4E), Color(0xFF181339))), RoundedCornerShape(24.dp))
                .border(1.dp, Color(0x2BFFFFFF), RoundedCornerShape(24.dp))
                .padding(horizontal = if (maxWidth < 400.dp) 20.dp else 30.dp, vertical = if (short) 16.dp else 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandLogo(if (short) 54.dp else 74.dp)
            Text("Bem-vindo de volta", color = Color.White, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.4).sp,
                fontSize = if (short) 22.sp else 26.sp, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
            Text("Entre com o usuário e a senha do seu acesso", color = Muted, fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = if (short) 8.dp else 16.dp))
            FieldLabel("USUÁRIO")
            LoginField(user, onUser, "Seu usuário", busy, masked = false, short = short, onIme = {
                passwordFocus.requestFocus()
            }, modifier = Modifier.focusRequester(userFocus).focusProperties { down = passwordFocus })
            Box(Modifier.height(gap))
            FieldLabel("SENHA")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                LoginField(password, onPassword, "Sua senha", busy, masked = !reveal, short = short, onIme = onLogin,
                    endPadding = 92.dp,
                    modifier = Modifier.focusRequester(passwordFocus)
                        .focusProperties { up = userFocus; down = loginFocus; right = revealFocus })
                Button(onClick = { reveal = !reveal }, enabled = !busy,
                    colors = ButtonDefaults.colors(containerColor = Color(0xFF2A2440), contentColor = Gold,
                        focusedContainerColor = Gold, focusedContentColor = Color(0xFF211606)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.padding(end = 8.dp).height(32.dp).focusRequester(revealFocus)
                        .focusProperties { left = passwordFocus; down = loginFocus; up = userFocus }) {
                    Text(if (reveal) "Ocultar" else "Mostrar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.height(if (short) 12.dp else 20.dp))
            var loginFocused by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth().height(if (short) 44.dp else 50.dp)
                .focusRequester(loginFocus)
                .focusProperties { up = passwordFocus }
                .onFocusChanged { loginFocused = it.isFocused }
                .graphicsLayer { val s = if (loginFocused) 1.03f else 1f; scaleX = s; scaleY = s }
                .background(Brush.horizontalGradient(
                    if (loginFocused) listOf(Color(0xFFFFE7A6), Color(0xFFF0BF55)) else listOf(Color(0xFFF6D98E), Color(0xFFCF9A3C))),
                    RoundedCornerShape(13.dp))
                .border(if (loginFocused) 2.dp else 0.dp, if (loginFocused) Color.White else Color.Transparent, RoundedCornerShape(13.dp))
                .clickable(enabled = !busy, indication = null, interactionSource = remember { MutableInteractionSource() },
                    onClick = onLogin),
                contentAlignment = Alignment.Center) {
                Text(if (busy) "Entrando..." else "Entrar", color = Color(0xFF241806), fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            if (status.isNotEmpty()) {
                Text(status, color = Error, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
            Text(buildAnnotatedString {
                append("Ainda não tem acesso? Teste grátis em ")
                withStyle(SpanStyle(color = Gold, fontWeight = FontWeight.Bold)) { append("astralprime.com.br") }
            }, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = if (short) 4.dp else 10.dp).then(if (onSite == null) Modifier else Modifier.clickable(onClick = onSite)).padding(vertical = 6.dp))
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = Color(0xFFC9C3E6), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, bottom = 6.dp))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LoginField(
    value: String, onChange: (String) -> Unit, label: String, busy: Boolean,
    masked: Boolean, short: Boolean, onIme: () -> Unit, modifier: Modifier, endPadding: Dp = 14.dp,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(value = value, onValueChange = onChange, enabled = !busy, singleLine = true,
        textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 16.sp),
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
            Box(Modifier.fillMaxWidth().heightIn(min = if (short) 42.dp else 48.dp)
                .background(Color(0xFF0E0B20), shape)
                .border(if (focused) 2.dp else 1.dp, if (focused) Gold else Color(0xFF3A3358), shape)
                .padding(start = 14.dp, end = endPadding), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(label, color = Color(0xFF7D7898), fontSize = 16.sp)
                field()
            }
        })
}
