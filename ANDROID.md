# Astral Prime para Android — arquitetura

Aplicativo nativo (sem WebView) para celular, tablet, Android TV, TV Box, Fire Stick e Mi Stick. É um pacote só:
`br.com.astralprime`, Android 5.1 ou mais novo. Tudo vem de `https://astralprime.com.br`, pelas mesmas rotas do site.

## Caminho do cliente

1. **Entrada** (`LoginActivity`, `LoginScreens`): usuário e senha, `POST /api/login`. O aparelho guarda só um
   código de retorno cifrado (`SessionVault`), nunca a senha, e a próxima abertura entra direto. A tela de carregamento
   acompanha o andamento real (`CatalogPreload`).
2. **Início** (`HomeActivity`): menu no alto (`TopMenu`), relógio do teste grátis (`TrialClock`) e uma tela por seção:
   `BrowseScreen` (Início, Filmes e Séries), `ChannelsScreen`, `KidsScreen`, `SearchScreen` e `AccountScreen` (Perfil).
3. **Ficha** (`DetailActivity`): sinopse, elenco, classificação e logo oficiais, versões, temporadas (`EpisodeStrip`) e coletâneas.
4. **Player** (`VideoActivity`, Media3): `VodControls` e `SeekLine` para filmes e episódios, `LiveOverlay` para canais,
   `NumberZap` para digitar o número, `StandbyView` depois de 10 minutos em pausa.

## Regras iguais em todos os aparelhos

- **Canais** (nomes, categorias, regiões, qualidades): `Channels`, `Logos` e `CategoryNames` seguem `public/shared/channels.js`.
- **Catálogo** (fileiras, Infantil, coletâneas, versões): `Catalog`, `Shelves` e `Franchises` seguem `public/shared/catalog.js`.
- **Onde parou, Minha lista e canais recentes**: `Store` guarda no aparelho e `LibrarySync` troca com `/api/library`.

Mudou uma regra no site, muda aqui também. Os dois arquivos compartilhados ficam no repositório do servidor.

## Controle remoto e toque

- `TvRecyclerView` é a base das listas: lembra o último item, não deixa o foco escapar e mantém visível o item em foco.
- `Rows` são as fileiras de cartões; `Hero` é o destaque que acompanha o cartão em foco.
- `Ui.touch` diz se o aparelho é de toque; `Ui.tap` aumenta os alvos no celular; `StageActivity` cuida da tela cheia,
  do toque ao lado do botão e do teclado. No celular o pagamento abre no navegador; na TV aparece o QR Code.
- `DevicePerformance`: aparelho com pouca memória usa reservas menores e, na qualidade automática, canal em 4K só toca em
  aparelho com tela 4K e decodificador próprio.

## Compilar

JDK 17, Android SDK 34 e `sdk.dir` em `local.properties`:

```powershell
.\gradlew.bat assembleRelease
```

O APK sai em `app/build/outputs/apk/release/app-release.apk`, otimizado (R8) e assinado com a chave debug deste computador.
**É a mesma chave desde a primeira versão: com outra, ninguém consegue atualizar por cima.** Guarde uma cópia de
`%USERPROFILE%\.android\debug.keystore`.

Teste com um servidor local: `-PapSite=http://10.0.2.2:4199`. Esse APK aceita conexão sem HTTPS e nunca deve ser publicado.

## Publicar

1. Aumente `versionCode` (e `versionName`) em `app/build.gradle` e gere o APK.
2. Copie para `vla-player/downloads/astral-prime-tv.apk`, no repositório do servidor, e publique o servidor.
3. O endereço é sempre `https://astralprime.com.br/baixar/astral-prime-tv.apk`. Limpe a CDN e confira o SHA-256.

## Limites conhecidos

- Som AC3/EAC3 depende do aparelho; em TV de duas caixas o app mistura os canais para a fala não sumir.
- A homologação em aparelhos reais segue a lista de [HOMOLOGACAO-TV.md](HOMOLOGACAO-TV.md).
