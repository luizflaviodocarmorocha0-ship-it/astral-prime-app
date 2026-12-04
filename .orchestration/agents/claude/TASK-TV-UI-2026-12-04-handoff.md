# Handoff — TASK-TV-UI (redesenho do app de TV conforme mockups 03–08)

> Escrito por `claude` em 2026-12-04, seguindo o modelo §6 do protocolo
> `ORQUESTRACAO_CODEX_CLAUDE_ASTRAL_PRIME.md`. A estrutura `.orchestration/` ainda **não** foi instalada
> (cabe ao Codex a primeira versão, §2.3); este arquivo é só o checkpoint do Claude na branch própria e
> deve ser movido/adaptado quando o bootstrap canônico existir.

- **De / para:** claude → codex (revisão) / usuário (decisão da colisão)
- **Data e estado da tarefa:** 2026-12-04 · `PAUSADA` — decisão do usuário (2026-12-04): **esperar o Codex** resolver a colisão e instalar o bootstrap do protocolo. Claude não edita o app nem cria `.orchestration/` canônica até nova atribuição.
- **Repo / branch / commit-base:** `astral-prime-app` (remoto `github.com/luizflaviodocarmorocha0-ship-it/astral-prime-app`) · `claude/tv-redesign` · base `733d477` (= `codex/android-source`)
- **SHA do último checkpoint de código / publicação:** nenhum commit; tudo **local e não commitado** na worktree `C:\Users\luizf\Documents\REA\astral-prime-app-tv` (41 entradas no `git status`). Nada publicado, nada enviado ao GitHub.
- **PR/issue:** nenhum.
- **Objetivo e critérios de aceite:** app nativo de TV (Android TV, TV Box, Fire OS ≥ API 22) fiel aos mockups 03 Canais (guia com régua e linha "agora"), 04 barra do ao vivo (AO VIVO, qualidade, A SEGUIR, faixa de canais), 05 Filmes (chips de plataforma, hero, EM ALTA), 06 detalhe de filme, 07 detalhe de série (temporadas + cartões de episódio com estado/progresso), 08 Minha conta (plano, dias restantes, planos de renovação, QR "pague pelo celular", atualização automática). Tudo navegável por D-pad.
- **Escopo reservado (Claude):** `app/src/main/java/br/com/astralprime/*` exceto `LoginActivity.java` e `ImageLoader.java`; `app/src/main/res/values/colors.xml`, `themes.xml`, `res/drawable/ic_*.xml`; `app/build.gradle` (zxing core 3.5.3; versionCode 4 / 3.0).
- **O que já funciona (evidência):**
  - `./gradlew assembleDebug` → OK (APK debug 5,5 MB) — VERIFICADO 2026-12-04 15:47.
  - `./gradlew assembleRelease lintRelease` → OK, APK release R8 1,5 MB, lint **0 erros** (avisos: ícones de launcher, versões de dependência, `NotifyDataSetChanged`) — VERIFICADO 2026-12-04 15:50.
  - **Não testado** em emulador (sem aceleração de hipervisor nesta máquina) nem em aparelho (nenhum dispositivo adb conectado). Nenhuma tela foi vista rodando.
- **O que foi alterado (arquivos e símbolos):**
  - Novos: `Ui` (paleta/helpers), `Screen` (interface de seção), `Rows` (prateleiras com foco), `Hero`, `Nav`, `BrowseScreen` (Início/Filmes/Séries), `GuideScreen` + `GuideViews` (guia EPG: `Ruler`, `NowLine`, `ProgramRow`), `LiveOverlay` (barra do ao vivo + faixa), `AccountScreen` (plano, renovação, QR zxing, polling `/api/me?refresh=1` 20 s), `SearchScreen`, `Catalog` (cache por tipo, filtros, qualidade/irmãos, plataformas), `Epg` (cache LRU 10 min, pool LIFO 3), `Store` (favoritos, progresso, continuar assistindo).
  - Reescritos: `HomeActivity` (menu lateral que expande), `DetailActivity` (filme/série em código), `VideoActivity` (overlay ao vivo, zapping com debounce, `trySibling`, retomada/salvamento de progresso).
  - Alterados: `Api` (`me(refresh)`, `renewalOptions()`, URL de play absoluta, mais campos), `Item`, `PlayQueue.Entry`, `TvRecyclerView.setAllowVerticalExit`.
  - Removidos (git rm): `AspectImageView`, layouts `activity_home/detail`, `item_*`, drawables `card_focus/cat_item_bg/chip_bg/nav_item_bg`.
- **Decisões técnicas / restrições:** UI montada em código (sem XML) para controle fino de foco; QR gerado localmente apontando para `https://assine.astralprime.com.br/?plano=<id>` (sem credencial na URL); PIN adulto 0000 só na sessão; nenhuma chamada ao Flow/Stripe a partir do app (só rotas do site).
- **Testes executados / não executados:** build e lint acima. Não executados: emulador, aparelho real, reprodução de vídeo, EPG com dados reais, polling de pagamento.
- **Problemas conhecidos e dependências:**
  - **COLISÃO:** o Codex implementou o mesmo pedido em `codex/android-tv` (`cdc52b4`, 2026-12-04 15:43, "Preparar Astral Prime 2.1 para TV e Fire OS") sobre a mesma base, tocando `HomeActivity`, `DetailActivity`, `VideoActivity`, `Api`, `LoginActivity`, `ImageLoader`, `item_episode.xml`, `activity_home.xml`, `nav_item_bg.xml` (estes três últimos foram removidos aqui). Itens do Codex que esta versão **não** tem: `SessionVault` (sessão no Keystore), `StartActivity` (QR antes do login), `PlaybackMemory` separada por acesso, ◀▶ ±10 s com controles ocultos. Itens desta versão que o Codex não tem: guia em grade com régua/linha agora, barra AO VIVO + faixa de canais, hero + chips de plataforma, detalhe de série com cartões de episódio, conta com polling e QR por plano, busca.
  - Depende do contrato atual de `/api/me`, `/api/account/renewal-options`, `/api/info` (epg_listings base64) e `/api/play` em `origin/main` do REA (`7cf0819`).
- **Mudanças locais não publicadas:** toda a worktree acima (sem segredos; `local.properties` só tem `sdk.dir`).
- **Próxima ação exata e como validar:** após decisão do usuário — opção recomendada: Claude cria `claude/tv-redesign-merge` a partir de `cdc52b4`, porta a UI desta worktree por cima preservando `SessionVault`, `StartActivity`, `PlaybackMemory` (por acesso) e ±10 s do Codex; validar com `assembleRelease lintRelease` e, quando houver aparelho, roteiro D-pad: login → Início → Canais (guia) → canal ao vivo (▲▼, OK faixa) → Filmes → detalhe → play/retomar → Série → episódio → Minha conta (QR). Codex revisa.
- **Reversão ou precauções:** nada foi commitado; descartar = remover a worktree `astral-prime-app-tv` e a branch `claude/tv-redesign` (somente com autorização). Não mexer na worktree principal `astral-prime-app` (branch `codex/android-tv`, do Codex).

## Rodada 2 — 2026-12-04 (pedido do usuário: "recriar uma atualização desse aplicativo", sem commit)

- **Estado:** `EM_ANDAMENTO` por pedido direto do usuário enquanto o Codex publica outras coisas; ainda sem commit, tudo local na worktree.
- **Canais reorganizados** (`Channels.java`, `ChannelsScreen.java`, `ChannelCard.java`, `ChannelDialogs.java`, `NumberZap.java`, `Logos.java`):
  um cartão por canal (SD/HD/FHD/4K e afiliadas regionais agrupadas), assuntos montados das categorias do servidor
  (categorias originais viram filtros), região como filtro (afiliada da cidade), número fixo por faixa
  (Abertos 101, Notícias 201, Filmes 301, Infantil 401, Documentários 501, Esportes 601, Variedades 701,
  Reality/24h 801, Outros 901, Adulto 1001 com PIN), Favoritos/Recentes no topo, "Versões do canal"
  (segurar OK), "Organizar canais" (região, qualidade padrão, agrupar, adultos, abrir no último, ordem das
  categorias), troca por número (0–9) no menu e no player, fallback de qualidade dentro do canal agrupado.
  Guia em grade antigo continua acessível pelo botão "Guia".
- **Logos:** 98 logos de canais e 7 de plataformas copiados de `REA/vla-player/public/{logos,platforms}`
  (origem nos README copiados), reduzidos (~0,9 MB) em `app/src/main/assets/`.
- **Filmes/Séries:** chips, prateleiras, destaque e detalhe com logo da plataforma; selo no pôster; Top 10 por seção.
- **Início:** Continuar assistindo, Top 10 filmes, Top 10 séries (cartão com número grande), Canais abertos da região,
  Seus canais, Esportes ao vivo, Minha lista e uma prateleira por plataforma.
  Top 10 = ranking pelo catálogo (categorias de lançamento/em alta + ano + nota); o servidor não envia audiência de VOD.
- **Minha conta:** QR agora leva `?plano=<id>&usuario=<usuário da TV>`. A senha não vai na URL (regra do projeto).
  **Dependência do site (Codex):** `assine.js` só lê `plano`; precisa preencher `flow_user` a partir de `usuario`.
  Para dispensar também a senha, proposta: código de uso único gerado pelo servidor para a sessão da TV.
- **Verificação:** `assembleRelease lintRelease` OK (lint 0 erros), APK assinado com a chave debug da série
  (`AstralPrime-TV-3.1-teste.apk`, 2,5 MB, versionCode 5 / 3.1). Teste JVM da lógica de agrupamento com 69 nomes
  típicos → 54 cartões, regiões e números conferidos. **Não testado em aparelho nem com o catálogo real.**

## Rodada 3 (04/12/2026) — plataformas imersivas, Kids e nova Minha conta — APK 3.2 entregue, SEM commit

- Chips de Filmes/Séries: sem "Kids"; logo Star+ (`assets/platforms/star-plus.png`, wordmark simples desenhado aqui — não é o logo oficial).
- `PlatformTheme.java` (novo): visual por plataforma (Netflix preto/vermelho com Top 10 de números grandes; HBO Max roxo com pôsteres maiores; Globoplay escuro/vermelho; Prime, Disney+, Apple TV+, Paramount+, Star+). `Rows.setTheme`/`Hero.setTheme` aplicam; `BrowseScreen.showImmersive` monta Top 10 da plataforma, Novidades (por ano), categorias da origem sem o nome da plataforma e prateleiras por gênero (`Catalog.byGenre`: Séries de drama, Filmes de terror, Novelas...). Gêneros só aparecem se a origem enviar o campo `genre` (séries costumam ter; filmes muitas vezes não).
- `KidsScreen.java` (novo) + item "Kids" no menu (`ic_kids`): céu roxo estrelado, abas Início/Desenhos/Filmes/Canais/(Músicas se houver), "Seus amigos", "Desenhos favoritos", canais da faixa Infantil, temas com contagem real por palavra-chave. Faixa etária NÃO implementada (catálogo não tem idade).
- `AccountScreen.java` reescrita: avatar, anel de dias, selo VENCE EM BREVE (≤7 dias), Renovar agora/Trocar plano, QR do Assine (com `usuario`, sem senha), aparelho atual + telas do plano (não há lista de aparelhos na API), atalhos Dados de acesso (senha mascarada, revelar local), Controle parental, Qualidade, Áudio e legendas (`PlayerPrefs.java`, aplicado no `VideoActivity`), Histórico (`Store.history`), Suporte (QR wa.me Vendas 1 do site). "Cliente desde" omitido: API não informa.
- Build: versionCode 6 / 3.2; assembleRelease + lintRelease 0 erros; `AstralPrime-TV-3.2-teste.apk` assinado com chave debug. Sem teste em aparelho/emulador.
- Pendente: commit/publicação só após confirmação explícita do usuário; site precisa ler `usuario` no assine.js (Codex).
