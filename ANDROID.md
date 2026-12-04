# Astral Prime TV · versão 2.1 de teste

## Telas e controle remoto

- Acesso com usuário e senha Flow. O botão **Abrir no celular por QR Code** abre o site para obter um acesso. Depois, digite usuário e senha na TV.
- O Início apresenta Canais, Filmes, Séries, Minha conta e, quando há progresso salvo, Continue assistindo.
- Em Canais, Filmes e Séries, use as setas para navegar e OK para abrir. Pressione OK por mais tempo para adicionar ou remover da Minha lista ou abrir o guia de um canal.
- Durante um canal ao vivo, ▲/▼ troca de canal e OK abre o guia. O player tenta variantes inferiores quando identifica outra qualidade do mesmo canal no catálogo. A grade de programação depende do Flow.
- Em filmes e episódios, ◀/▶ volta ou avança 10 segundos quando os controles estão ocultos. Séries exibem temporadas e a arte e sinopse de cada episódio quando fornecidas pelo catálogo. A retomada e os favoritos ficam no aparelho, separados por acesso.
- Minha conta consulta o vencimento e abre o Assine no celular com o plano escolhido. Após o pagamento, use **Atualizar acesso** na TV.

## Implementação

A versão usa Media3 e a API HTTPS da Astral Prime. O aplicativo mantém a sessão no Keystore em Android 6 ou superior e usa sessão em memória em versões anteriores. O QR Code contém somente uma URL comercial pública. O pareamento automático por código e o pagamento dentro do app exigem outro fluxo. Os preços exibidos na TV refletem o catálogo comercial desta versão e o checkout no site confirma a oferta vigente.

Testar cada modelo físico antes da distribuição ampla. O APK é destinado a Android TV/Google TV, TV Box Android e Fire OS a partir da API 22. Aparelhos com Vega OS, como o Fire TV Stick 4K Select, exigem outro aplicativo. [Fire OS](https://developer.amazon.com/docs/fire-tv/fire-os-overview) · [Fire TV Stick 4K Select](https://developer.amazon.com/docs/device-specs/device-specifications-fire-tv-streaming-media-player?v=ftvstick4kselect).

Para distribuição direta compatível com instalações anteriores, mantenha a chave usada nesta série de builds. Nunca versionar chaves ou senhas de assinatura. Lojas exigem assinatura própria, cadastro do app e validações.
