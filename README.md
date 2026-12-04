# Astral Prime para TV

App nativo para Android TV, Google TV, TV Box Android e Fire TV com Fire OS. Use as setas e o botão OK do controle para navegar pelo catálogo da Astral Prime.

- Início, canais ao vivo, busca, filmes e séries, guia de programação, favoritos locais e retomada do último vídeo.
- Na tela inicial de acesso, o QR Code abre o site no celular. Na tela **Minha conta**, o QR Code abre o plano selecionado no Assine.
- [Releases e APKs](https://github.com/luizflaviodocarmorocha0-ship-it/astral-prime-app/releases).

## Instalação de teste

Baixe `AstralPrime.apk` no release desejado. Abra no Android TV/TV Box ou informe o link do APK no Downloader de um Fire TV com Fire OS. A instalação manual depende da permissão para a fonte usada. Para atualizar uma versão existente, a assinatura deve corresponder.

## Compilar

Requer JDK 17 e Android SDK 34. Execute `./gradlew assembleRelease lintRelease` ou `.\gradlew.bat assembleRelease lintRelease` no Windows. O APK fica em `app/build/outputs/apk/release/app-release.apk`.

A variante de distribuição direta usa a chave local de teste. Não serve como artefato de loja. Consulte [ANDROID.md](ANDROID.md) para detalhes.
