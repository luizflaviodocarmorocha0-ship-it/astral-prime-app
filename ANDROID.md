# Astral Prime — app Android (APK) para TV Box / Fire Stick

App **nativo** (sem WebView) feito para controle remoto. O conteúdo vem do próprio site
**astralprime.com.br** pelas mesmas rotas públicas que o player web usa — o site não é alterado,
publicado nem executado por este projeto.

## Fluxo
1. **Login nativo** (usuário + senha) → `POST /api/login` com o header `Origin` do domínio (exigência de
   CSRF do servidor); o cookie `vla_session` fica em memória. Credenciais salvas em `SharedPreferences`
   privado → **auto-login** nas próximas aberturas; se a sessão (6h) expira, o app re-loga sozinho.
2. **Home**: menu (Canais, Filmes, Séries, Buscar, Sair) | categorias | grade de conteúdo.
   Catálogo: `/api/catalog?tipo=…` (+ `&sub=categorias`), lido em streaming. Categorias adultas vão por último
   e ficam fora de "Todos".
3. **Detalhe** (filme/série): `/api/info`. Série: abas de temporada + lista de episódios.
4. **Player nativo** (Media3/ExoPlayer): `/api/play` → toca pela rota do proxy `/media` do site (com o cookie
   só para o próprio domínio) e cai para a URL direta se falhar. HLS, MPEG-TS ao vivo e MP4/MKV.

## Controle remoto
- Setas navegam; OK abre; Voltar sobe um nível (grade → categorias → menu → "voltar de novo para sair").
- Ao voltar para uma lista, o foco retorna ao último item; o foco não "escapa" no fim das listas.
- Canal ao vivo: **▲/▼** (ou CH+/CH-) troca de canal; OK mostra o nome.
- Filme/série: **◀/▶** ±10 s; OK pausa; ▲/▼ mostra os controles; série toca o próximo episódio sozinha.
- Botão Menu/Buscar do controle abre a busca.

## Compilar
Pré-requisitos: JDK 17 e Android SDK (platform android-34 + build-tools 34.0.0); `sdk.dir` em `local.properties`.

```
cd android-app
./gradlew assembleRelease
```

APK em `app/build/outputs/apk/release/app-release.apk` (cópia: `AstralPrime-v2.0.apk`, ~1,4 MB).
O release é otimizado (R8) e assinado com a chave debug local — por isso instala **por cima** das versões
anteriores. Para a Play Store seria necessária uma chave de release própria (fora do escopo).

## Distribuição
Repo público `luizflaviodocarmorocha0-ship-it/astral-prime-app` (só o APK). Link permanente da última versão:
`https://github.com/luizflaviodocarmorocha0-ship-it/astral-prime-app/releases/latest/download/AstralPrime.apk`
Para atualizar: nova Release com o asset sempre chamado `AstralPrime.apk`.

## Estrutura
- `Api.java` — cliente da API do site, re-login, parser em streaming.
- `LoginActivity` · `HomeActivity` · `DetailActivity` · `VideoActivity` — telas.
- `TvRecyclerView` — lista/grade com memória de foco para D-pad. `ImageLoader` — imagens com cache e redução.
- `PlayQueue` — fila do player (zapping de canais / próximo episódio).
- Dependências: `androidx.media3` (exoplayer, hls, ui) 1.4.1 e `androidx.recyclerview` 1.3.2.

## Limitações conhecidas
- Testado em celular Android 14 com teclas D-pad simuladas; falta o teste em Fire Stick/TV Box real.
- Áudio AC3/EAC3 depende do aparelho (Fire TV costuma suportar; alguns celulares não).
- Android 5.1 (Fire OS 5) é suportado pelo `minSdk 22`, mas não foi testado.

## Build local de 04/12/2026

- Fonte recuperada da pasta `REA/android-app`. O Git remoto continha apenas o README, com APKs disponíveis nas Releases v1.1 e v2.0.
- `assembleRelease lintRelease` concluído com zero erros e 81 avisos de lint. Pacote `br.com.astralprime`, versão 2.0 (código 3), Android mínimo 5.1. Entradas de celular e TV confirmadas no APK.
- Assinatura debug verificada e igual à do APK v2.0 local anterior. O emulador x86_64 não iniciou porque o driver de aceleração não está instalado. Instalação, login Flow, reprodução e navegação em aparelhos reais ainda precisam de homologação.
- Antes de distribuir, validar canal, filme e episódio com uma conta de espectador, navegação D-pad no Fire Stick e toque no celular. Revisar o armazenamento da senha e a assinatura de distribuição.
