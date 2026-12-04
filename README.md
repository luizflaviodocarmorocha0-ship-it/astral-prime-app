# Astral Prime para Android

Aplicativo nativo para celular Android, Android TV, TV Box e Fire Stick. Usa a API do player da Astral Prime para login, catálogo e reprodução. Na TV, a navegação usa o controle remoto.

## Gerar o APK

Com JDK 17 e Android SDK 34 instalados, configure o SDK pelo Android Studio ou pelo arquivo local `local.properties`. No Windows, execute:

```powershell
.\gradlew.bat assembleRelease lintRelease
```

O APK fica em `app/build/outputs/apk/release/app-release.apk`. Essa variante é otimizada e assinada com a chave debug local para testes. Atualizar uma instalação existente exige uma assinatura compatível com a versão instalada.

Veja [ANDROID.md](ANDROID.md) para conhecer a arquitetura, a navegação e as limitações do aplicativo.
