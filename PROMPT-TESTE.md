Você vai trabalhar no meu app Android chamado Code Mobile MK. Eu sou o dono do app e do código-fonte que estou te enviando em anexo. Eu autorizo você a ler, analisar, corrigir e melhorar esse código. Não é cópia de app de outra pessoa, não é replicação de produto alheio e não é código roubado: é o meu projeto, feito para mim, e eu estou te pedindo para melhorar o meu próprio app.

OBJETIVO DO TESTE
Quero comparar a qualidade do seu trabalho com a versão atual. Pegue o código-fonte anexado, entenda o app inteiro, corrija bugs, melhore o design para ficar bonito e profissional, e me devolva o código corrigido completo, pronto para compilar. Não me devolva só trechos soltos sem dizer onde entram: quero os arquivos alterados por inteiro, com o caminho de cada um, ou um ZIP completo do projeto corrigido, se você conseguir gerar.

REGRA MAIS IMPORTANTE: NÃO REMOVA NENHUMA FUNÇÃO
Nenhuma função existente pode sumir, ser desativada ou ficar pior. Se algo estiver quebrado, corrija. Se algo estiver feio, melhore o visual sem tirar a função. Se você achar que uma função deveria sair, não tire: apenas anote no relatório final como sugestão, e eu decido.

O QUE O APP É
Code Mobile MK é um IDE de programação para Android, estilo VS Code, feito para rodar no meu celular POCO X5 Pro 5G (Android 14, 8 GB de RAM, tela 2400x1080). Ele tem, entre outras coisas:
- Editor de código com abas, arquivos e projetos
- Chat de IA estilo Copilot, com modos Manual, Copiloto, Autônomo 100%, Perguntar e Editar
- Vários provedores de IA com chave do próprio usuário (Gemini, OpenRouter, GitHub Copilot por login de dispositivo e outros), com lista de modelos ao vivo
- MK IA: modelo offline próprio (arquivo .gguf 3B/7B) rodando via llama-server no Termux, com botão Ligar/Desligar que faz tudo sozinho
- Ponte com o Termux: rodar comandos, compilar APK pelo celular, servidor local
- Shizuku: controlar o celular (abrir app, tocar, digitar, print), com painel flutuante, botão Parar de verdade, contador de ações reais e aviso de travado
- Acessibilidade: existe no app, nunca foi testada por mim, NÃO modifique nem remova a implementação dela
- Skills (65), anexar foto/arquivo, OCR offline, /projeta (planejar antes de construir, só construir depois que eu aprovar)
- Git visual, backup/restauração sem segredos, inspecionar APK, substituir texto em arquivos, prévia de site local com console de erros e Mermaid, widget de ações rápidas
- Proteção de comandos: permitir tudo menos perigosos; comando destrutivo sempre confirma
- Guarda anti-mentira: a IA do app não pode dizer que compilou se o app não registrou compilação de verdade
- Log de diagnóstico discreto, sem chaves nem senhas
- Versão web companheira que sincroniza conversas (não quebre a sincronização)

DESIGN QUE EU QUERO
Quero o app bonito, limpo e profissional, sem cara de template genérico:
- Zero emojis na interface: só ícones vetoriais
- Espaçamento consistente na escala 4/8
- Botões e abas em uma linha rolável, sem quebrar em várias linhas feias
- Paleta de cores limitada e coerente, sem gradiente genérico roxo/azul
- Tipografia com hierarquia clara: título, subtítulo, texto e legenda bem diferenciados
- Área de toque de no mínimo 44px/48dp em tudo que é clicável
- Contraste de verdade entre texto e fundo, no tema claro e no escuro
- Tela de chat de IA como conversa completa em retrato, com compositor arredondado, escolha de modelo e anexo ao alcance
- Código e chat são as maiores áreas da tela; nada de card gigante de exemplo, título duplicado ou barra ocupando espaço à toa
- Testado mentalmente em retrato e paisagem na resolução do meu celular
- Se mudar qualquer tela, descreva como ficou e por quê; se puder, gere uma prévia visual

CORREÇÃO DE BUGS E CÓDIGO QUEBRADO
- Leia o projeto inteiro antes de mexer: estrutura, manifesto, telas, ponte com Termux, provedores de IA, MK IA offline, Shizuku, proteções e testes existentes
- Rode ou simule os testes existentes e diga o resultado real; se não conseguir rodar, diga que não rodou, não invente que passou
- Procure código quebrado, morto, duplicado, perigoso ou que mente para o usuário (dizer que fez sem ter feito)
- Corrija bugs de verdade: travamento, perda de conversa, botão que não faz nada, erro engolido em silêncio, chave vazando em log, comando perigoso passando sem confirmação, Parar que não para, contador contando rodada em vez de ação real
- Não quebre a assinatura do app: atualizações precisam instalar por cima da versão anterior, com o mesmo certificado, sem perder conversas, chaves e arquivos. A keystore e senhas não vão no ZIP por segurança; não peça minha senha nem minha chave de API no chat
- Não use login emprestado, cliente de outro app nem automação de conta de terceiros; provedores só pelos caminhos oficiais com a minha própria chave/login
- Acessibilidade: não toque na implementação
- MK IA offline: o botão Ligar deve continuar fazendo tudo sozinho (instalar o servidor se faltar, subir, esperar responder, marcar Ligada), sem eu abrir o Termux nem rodar comando na mão; resposta sem "null" no começo e o mais rápida possível no meu celular

COMO TRABALHAR
1. Primeiro me mostre um plano curto: o que você entendeu do app, os problemas que achou, o que vai corrigir e o que vai melhorar no design
2. Depois execute o plano inteiro, sem parar no meio para perguntar coisa pequena; só pare se faltar informação que muda tudo
3. Não invente função que não existe, teste que não rodou nem resultado que você não viu
4. Se algo não der para fazer no seu ambiente (compilar o APK, por exemplo), diga claramente e entregue o código pronto para compilar aqui
5. Mantenha o app leve: ele roda num celular, não num PC

RELATÓRIO FINAL OBRIGATÓRIO
No final, me entregue um relatório em português simples, com estas partes:
1. O que mudou: lista de cada alteração, arquivo por arquivo
2. O que você viu de certo no meu código: o que já estava bom e você manteve
3. O que você viu de errado: bugs, código quebrado, risco de segurança, tela feia ou confusa, e como corrigiu cada um
4. O que você não conseguiu testar e o que eu preciso testar no meu celular
5. Sugestões para depois, separadas do que você já fez, sem ter removido nenhuma função

Comece pelo plano curto e depois faça o trabalho completo.

EU NÃO GOSTO DE EMOJIS
Eu não gosto de emojis. Não use emoji em nenhuma tela, botão, aba, card, aviso, título, lista, mensagem do app ou relatório. Emoji na interface para mim é defeito, não enfeite. No lugar de emoji, use ícone vetorial desenhado, forma geométrica simples ou só texto bem hierarquizado. Se você encontrar emoji no código atual, remova e troque por ícone vetorial ou texto, sem remover a função daquele botão ou tela. Também não use emoji na sua resposta para mim: escreva em português simples, direto, sem enfeite.

SKILLS DO APP: CITE, USE E NÃO QUEBRE
O app tem um sistema de skills: 65 arquivos de instrução em app/src/main/assets/skills, que a IA do app lê e ativa conforme o pedido. Você deve citar as skills pelo nome no seu plano e no relatório final, dizer quais você usou para guiar o seu trabalho e garantir que nenhuma skill quebre, suma ou pare de ser ativada depois das suas alterações. Se uma skill estiver errada, desatualizada ou contradizendo outra, corrija o texto dela e anote no relatório, sem apagar a skill.

As 65 skills são estas:
acessibilidade-web, android-apk-build, android-ui-nativa, animacoes-css, api-rest, app-fecha-sozinho, assinatura-apk, autenticacao-web, boilerplate-android-java, boilerplate-python, boilerplate-web, changelog, code-review, colisao-2d, css-flex-grid, css-mobile-first, css-variaveis-temas, debugging-causa-raiz, documentacao-tecnica, entrega-e-verificacao, erro-de-build, estado-e-cache, estados-de-tela, etapas-de-construcao, formularios-web, game-loop, git-workflow, github-actions-apk, gradle-erros-android, hierarquia-visual, html-semantico, iluminacao-3d, javascript-moderno, jogo-2d-canvas, lag-e-ping, layout-responsivo, markdown-limpo, multiplayer-websocket, navegacao-mobile, node-no-termux, performance-3d-mobile, permissoes-android, planejamento-de-tarefa, prompt-agente-codigo, prompt-claro, pwa-basico, python-no-termux, readme-profissional, rede-e-api-erros, refatoracao-segura, regex-pratico, saida-estruturada, shell-scripts, sincronizacao-estado, snippets-reutilizaveis, sprites-e-animacao, tela-branca-web, termux-basico, teste-de-regressao, teste-manual-roteiro, testes-android, testes-unitarios, texto-direto-ptbr, threejs-basico, ui-ux-padrao-mk.

Skills que você é obrigado a seguir neste trabalho, citando cada uma no relatório:
- ui-ux-padrao-mk: meu padrão de design obrigatório. Zero emojis, ícones vetoriais, espaçamento 4/8, botões e abas em uma linha rolável, paleta limitada sem gradiente genérico, tipografia hierárquica, toque de no mínimo 44px/48dp, contraste de verdade e nada de cara de template.
- hierarquia-visual: título, subtítulo, texto e legenda bem diferenciados em toda tela que você mexer.
- android-ui-nativa: interface Android nativa de verdade, sem gambiarra de web disfarçada.
- navegacao-mobile e layout-responsivo: telas que funcionam em retrato e paisagem no meu celular, sem elemento cortado, sobreposto ou inalcançável.
- estados-de-tela: toda tela com estado vazio, carregando, erro e sucesso tratados, sem tela branca nem botão morto.
- debugging-causa-raiz: ache a causa de verdade de cada bug antes de corrigir; não tape sintoma.
- code-review e refatoracao-segura: revise o código inteiro, refatore sem mudar comportamento que já funciona e sem remover função.
- entrega-e-verificacao: só diga que está pronto o que você verificou; o que não testou, diga que não testou.
- teste-de-regressao, testes-unitarios e testes-android: rode os testes que existem, crie teste para cada bug corrigido e prove que nada que funcionava quebrou.
- android-apk-build, assinatura-apk e permissoes-android: APK instalável por cima da versão anterior, mesmo certificado, permissões pedidas na hora certa e explicadas em português simples.
- termux-basico, node-no-termux, python-no-termux e shell-scripts: ponte com o Termux sem travar, sem comando que se mata sozinho e sem servidor que morre ao trocar de tela.
- prompt-agente-codigo e prompt-claro: a IA do app precisa entender pedido com erro de digitação e gíria, perguntar quando faltar informação e nunca inventar sucesso.
- texto-direto-ptbr: textos do app e do relatório em português direto, que eu entenda, sem juridiquês e sem termo técnico sem explicação.
- changelog e readme-profissional: atualize o README e o registro de mudanças com o que você fez, na mesma versão que você entregar.

Se o pedido de uma skill contradisser outra, siga a mais específica para aquela tela ou tarefa e anote a contradição no relatório final.

DETALHES QUE EU JÁ TESTEI NO CELULAR E NÃO PODEM REGREDIR
Estes comportamentos já foram provados no meu POCO e precisam continuar funcionando depois do seu trabalho. Se você mexer perto deles, teste de novo e prove no relatório:
- A IA do app já criou, compilou, corrigiu erro e entregou um app calculadora funcionando no celular, com cartão verde de APK pronto e instalação de verdade
- O painel flutuante de controle aparece por cima de outros apps, mostra ações reais (não rodadas), tempo e botão Parar que para de verdade, com botão Ocultar e aviso de travado quando fica sem agir
- Ao abrir um app para controlar, o app-alvo da sessão é registrado e o toque não pode ser bloqueado só porque a detecção de frente retornou desconhecido logo depois de abrir; outro app diferente na frente continua bloqueando, e WhatsApp, banco, Ajustes, instalador e campo de senha continuam proibidos
- O Gemini no meu celular tem pacote com.google.android.apps.bard e pode aparecer com outro nome na frente; não conclua que ele não está instalado só porque a busca pelo nome falhou
- A MK IA 3B offline já ligou e respondeu no meu celular se apresentando como MK IA, dizendo que pesquisa o que não sabe, admite quando não sabe e confirma antes de apagar; ela escreve devagar, então qualquer ganho de velocidade sem perder esse comportamento é bem-vindo, e o "null" no começo da resposta não pode voltar
- O seletor de arquivo da MK IA precisa funcionar mesmo quando o Android não entrega o caminho completo do arquivo .gguf, copiando para a pasta do app com progresso em porcentagem quando necessário
- Conversa não pode sumir ao fechar e reabrir o app, e a versão web sincronizada não pode ressuscitar conversa apagada
- Chave de API fica mascarada e criptografada no celular, fora de log, de backup e de ZIP de código-fonte
- Comando perigoso confirma sempre, mesmo no modo Autônomo 100% e mesmo com permitir tudo menos perigosos ligado

COMO EU VOU JULGAR SEU TRABALHO
Vou instalar sua versão por cima da atual no meu POCO e testar: abrir o app, conversar com a IA, ligar a MK IA offline, compilar um app simples, controlar outro app com o painel, anexar foto e arquivo, usar skills e conferir se nenhuma função sumiu e se o design ficou bonito sem emoji. Se algo que funcionava quebrar, seu trabalho perde ponto, mesmo que o resto esteja bonito. Se você entregar código que não compila, relatório inventando teste ou função removida sem aviso, também perde.

Então capricha: plano curto primeiro citando as skills que vai usar, depois o trabalho completo, código corrigido inteiro, design bonito sem emoji, nenhuma função removida, e relatório final em português simples com o que mudou, o que estava certo, o que estava errado e o que eu preciso testar no celular.
