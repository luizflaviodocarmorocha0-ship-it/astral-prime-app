# Astral Prime TV — arquitetura e homologação

## Plataforma

O app tem um único pacote Android. Kotlin e Compose for TV são a direção das telas para Android TV, Google TV, TV Box Android e Fire TV com Fire OS compatível. Media3 ExoPlayer continua responsável pelo vídeo, pelo áudio e pelas legendas. A tela de acesso é a primeira tela em Compose. A evolução de catálogo, detalhes, conta e controles do player acontece no mesmo app, módulo por módulo, com validação de foco e regressão de desempenho em cada etapa.

A tela de acesso usa área segura de 5%, foco explícito e ajuste de altura. O perfil autenticado define se o app abre o catálogo ou a conta vencida. A entrada abre o app após validar o perfil. Após a autenticação, Filmes, Séries e Canais são preparados antes do Início. Login, sessão e teste continuam usando a API canônica.

Filmes e Séries têm uma única barra de plataformas. Em Todos, o usuário percorre as prateleiras de gêneros pelo controle. Power Rangers, audiobooks, cursos, novelas SBT Internacional e categorias gerais de legendados ficam após os gêneros. No Início, Coletâneas de filmes reúne títulos do catálogo por coleção de origem ou franquia identificada, a partir de dois títulos. O perfil econômico limita o tamanho decodificado das imagens e o buffer máximo. A escolha inicial usa a sinalização de baixa RAM e os limites de memória do Android. CPU, GPU, codecs e medições físicas entram na calibração posterior.

O player usa HTTPS nas rotas de reprodução e bloqueia redirecionamentos entre protocolos. Mede o primeiro quadro, envia atividade e falhas terminais pelo contrato existente e limita a fila de telemetria. Um erro na janela ao vivo permite nova tentativa antes da sequência de rotas alternativas e reconexão. Os dados vão para o backend como eventos autenticados. O campo de tempo inicial já aceito pelo painel é usado para canais ao vivo. Ainda é necessário validar o fluxo no painel com uma sessão de teste autorizada.

## Inicialização e Kids na versão 4.0.1

Após validar a sessão, o aplicativo espera até cinco segundos pela pré-carga de catálogos. Se a rede demorar ou falhar transitoriamente, abre o Início e carrega as prateleiras conforme cada origem responde. A animação só chega a 100% quando as três etapas foram confirmadas. O acesso vencido abre Planos.

O perfil econômico carrega um catálogo por vez e antecipa até 13 imagens, e o perfil comum carrega até dois em paralelo e antecipa até 21 imagens. As demais capas carregam sob demanda. Testar o comportamento em Android TV, TV Box e Fire TV com Wi-Fi normal, lento e após desconectar e reconectar a rede durante a preparação.

Em Canais, verificar com controle físico o PIN ao escolher Adulto pela segunda vez, o foco na lista após confirmar, a volta a uma categoria comum, os filtros de Esportes e a arte de uma afiliada da Globo sem imagem na origem.

No Kids, conferir a prateleira de canais infantis no mesmo painel dos temas, navegação com D-pad, reprodução ao vivo e retorno de filmes ou desenhos sem perder o foco.

## Metas propostas

| Indicador | Meta |
| --- | --- |
| Inicialização | ≤ 3 s |
| Primeiro quadro | ≤ 3 s |
| Resposta visual ao controle | ≤ 100 ms |
| Fluidez da interface | 30 a 60 FPS |
| Troca de canal | ≤ 2 s |
| Sessões sem crash | ≥ 99,9% |

Medir por modelo, versão do sistema, resolução, rede, tipo de conteúdo, codec e acesso ao cache. Separar partida a frio, a quente, primeiro quadro e troca de canal. Registrar amostra, mediana e P95 para tempos. A meta de sessões sem crash exige volume e período de observação registrados.

## Evidência e aprovação

Cada linha deve registrar aparelho físico, versão do APK, versão do sistema, cenário, resultado, data e evidência. Instrumentação automatizada e emulador ajudam na triagem. A aprovação exige evidência física. Fazer testes de continuidade e instabilidade com conteúdo de teste autorizado.

### Compatibilidade

1. [ ] TVs Android antigas e recentes, Google TV e Fire TV compatíveis
2. [ ] TV Boxes de 1 GB e 2 GB
3. [ ] HD, Full HD e 4K, com inspeção de margem e corte
4. [ ] Versões representativas de Android TV e Fire OS
5. [ ] Controles diferentes, incluindo teclas de mídia, numéricas e de retorno

### Desempenho

6. [ ] Inicialização a frio e a quente, com rastros de inicialização
7. [ ] Navegação rápida, tempo de resposta ao controle e FPS
8. [ ] Catálogo com mais de 100 mil itens
9. [ ] CPU, GPU e memória em uso normal e sob carga
10. [ ] Reprodução contínua por 24 horas
11. [ ] Vazamentos após repetir navegação e descarte do player
12. [ ] Centenas de trocas consecutivas de canais, medindo P50 e P95

### Conexão e reprodução

13. [ ] Internet lenta e instável
14. [ ] Perda total de conexão
15. [ ] Reconexão, adaptação, fallback autorizado e falha terminal
16. [ ] Áudio e legendas em títulos com múltiplas faixas
17. [ ] Codecs, formatos, resoluções e DRM previstos pela licença e pelo aparelho
18. [ ] Qualidade automática e alternância manual

### Funcionalidade e segurança

19. [ ] Autenticação, renovação de sessão e QR de checkout
20. [ ] Expiração de assinatura e retomada após renovação
21. [ ] Limite de sessões simultâneas validado pelo backend
22. [ ] Retorno após suspensão e encerramento da atividade
23. [ ] Restauração de foco e ausência de focos presos
24. [ ] Controle parental
25. [ ] Acessibilidade e legibilidade a distância
26. [ ] HTTPS, revogação, credenciais, proteção contra força bruta, rate limiting e validação contra injeção
27. [ ] Certificação, chave de assinatura própria e verificação nas lojas oficiais

## Itens de backend e operação

- Confirmar os contratos de validade e revogação, a proteção de dados e a trilha de auditoria. Implementar ou comprovar a autorização de dispositivos e a aquisição e liberação atômica de vagas de reprodução simultânea. Validar que a falha de infraestrutura não concede acesso.
- Definir expiração e assinatura das URLs de reprodução quando aplicável. Gestão de chaves fica no backend. Verificar DRM apenas com fontes de teste e licenças autorizadas. R8 contribui para ofuscação, com segredos administrativos fora do APK.
- Expandir o painel para inicialização, primeiro quadro, buffering, falhas, RAM, crash e congelamento, latência, filas de reprodução, modelo, versão, qualidade e disponibilidade. Separar eventos de aplicativo de indicadores de origem. Agregar por modelo e versão e aplicar política de retenção.
- Medir catálogos de grande volume antes de decidir a paginação e o cache. Calibrar os perfis econômico, equilibrado e avançado com memória, versão do sistema, codecs e medições físicas.
