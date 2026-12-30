# Code Mobile MK

IDE nativa para Android inspirada no VS Code (não é o VS Code oficial da
Microsoft e não tem a loja de extensões dele). Pacote `com.mk.codemobile`,
versão 1.4.12 (versionCode 43), Java puro (sem dependências de runtime além
da API oficial do Shizuku), tema escuro estilo VS Code.

## O que tem (Etapa 1)

- **Editor**: abas com indicador de não salvo, números de linha, highlight de
  sintaxe (Python, JS/TS, Java, Kotlin, C, Shell, HTML, CSS, JSON, XML,
  Markdown), salvar/autosave, buscar no arquivo, desfazer/refazer, tamanho de
  fonte, word wrap, fechar parênteses/aspas automaticamente.
- **Explorador**: árvore do workspace, criar/renomear/excluir arquivo e pasta,
  abrir arquivo do celular via SAF (salva de volta no original), busca de
  texto em todo o workspace, paleta de comandos.
- **Workspace**: projeto de exemplo + modelo `MeuAppAndroid`. Com a permissão
  "acesso a todos os arquivos", fica em `Documentos/CodeMobileMK` (visível e
  acessível pelo Termux); sem ela, na pasta privada do app.
- **Terminal interno**: `sh` real do Android no workspace, histórico, parar,
  limpar. **Ponte com o Termux** via `RUN_COMMAND` para Python/Node/git.
- **Rodar**: `.html` prévia em WebView, `.sh` no terminal, `.py`/`.js` pelo
  Termux, `.apk` instala.
- **Copiloto MK** (imita o GitHub Copilot usando a chave do próprio usuário —
  Gemini, OpenRouter ou OpenAI-compatível; chave cifrada no Android Keystore,
  nunca no chat):
  - completacao inline ao digitar (faixa de sugestão Aceitar/Rejeitar +
    botão Completar), com limite de ritmo para não queimar a cota grátis;
  - modos **Perguntar / Editar / Agente**, ações rápidas
    `/explicar /corrigir /testes /documentar /otimizar`, instrução inline
    (seleciona código, toca no ícone da IA), chips de contexto;
  - **resposta em streaming** e **código sendo escrito ao vivo no editor**
    (linha a linha, destaque, auto-scroll; velocidade configurável), log de
    etapas ao vivo, botão **Parar**, **Desfazer edição da IA**;
  - **autonomia em 3 níveis**: Manual (você faz tudo), Copiloto (IA propõe,
    você aprova cada escrita/comando — padrão), **Autônomo 100%** (você pede
    no chat, ele cria, compila, corrige erros e entrega o APK no chat).
- **Compilar APK**: painel BUILD com log ao vivo. Compila no Termux
  (configuração de um toque instala openjdk-17, aapt2, d8, apksigner,
  zipalign e android.jar). Projeto Gradle usa `gradlew assembleDebug`;
  projeto modelo usa pipeline manual (aapt2 → javac → d8 → zipalign →
  apksigner), provado localmente. APK entregue como cartão no chat
  (Instalar / Compartilhar / Salvar em Downloads) e copiado para
  `workspace/output`. Botão "Pedir pra IA corrigir" manda o log do erro.
  Rota nuvem: gera `.github/workflows/build-apk.yml` + instruções.
- **Testar aplicativo**: serviço de acessibilidade com escopo fechado — só age
  dentro do app compilado no projeto (outro app na frente = para), nunca em
  WhatsApp/banco/Ajustes/instalador/senha. Abre o app, tira prints, lê a
  árvore da tela, toca nos botões, IA analisa a CAUSA RAIZ cruzando print +
  árvore + crash log + código (visão se o modelo suportar; hipótese marcada
  como hipótese), corrige, recompila e retesta. Prints + `relatorio.md`
  salvos em `<projeto>/testes/<data-hora>/` (últimas 5 execuções, botão
  Apagar prints), cartão no chat com miniaturas antes/depois clicáveis. Rota sem acessibilidade: MediaProjection, só enxerga,
  não clica. Template inclui crash handler gravando em
  `Documentos/CodeMobileMK/crash-<pacote>.log`.
- **Retrato e paisagem**: paisagem = explorador esquerda + editor centro +
  Copiloto direita; retrato = editor cheio, explorador em gaveta, Copiloto no
  painel inferior. Rotação não perde abas, edições, terminal nem chat.
- **Permissões só de IDE**: internet, notificações, arquivos, instalar APKs,
  Termux. Sem câmera/microfone/localização/contatos.

## Limites honestos

- Não é VS Code nem GitHub Copilot oficiais; sem marketplace de extensões.
- Primeira configuração do Termux baixa algumas centenas de MB e leva minutos.
- Projetos grandes AndroidX/Gradle podem ser lentos/falhar no celular —
  para esses, o workflow do GitHub compila na nuvem.
- Compilação e teste no aparelho dependem do Termux/acessibilidade do POCO;
  o pipeline manual foi provado aqui com as mesmas ferramentas.

## Build deste app

- `./build.sh :app:assembleRelease` (Gradle offline, reaproveita local-maven
  dos outros projetos do MK).
- `./build-manual.sh` — fallback aapt2/javac/d8/zipalign/apksigner (usado na
  entrega 1.0.0 porque o worker do Gradle não subiu nesta VM por memória).
- Keystore fixa em `keystore.jks` (fora de qualquer ZIP de código).

## Etapas

1. **Base** (esta): IDE + terminal + Copiloto + compilar APK + testar app.
2. Git integrado, autocomplete inteligente (LSP-ish), automação da API do
   GitHub (disparar workflow e baixar artefato com token), rota Shizuku para
   teste sem acessibilidade (taps + screencap + logcat via shell; MK já
   conhece o Shizuku do Dolphy — setup: instalar Shizuku, iniciar pelo
   pareamento sem fio, autorizar o Code Mobile MK), edição de pasta SAF.
3. Temas, snippets, mais linguagens.

## Novidades da 1.4.12

- **MK IA mais rápida e sem "null"**: no POCO ela respondeu
  "nullOi, eu sou a MK IA..." digitando devagar. O "null" era o
  primeiro delta do streaming (`content: null`) virando texto;
  agora delta nulo é ignorado. Conversa simples/Perguntar curto
  ("oi quem é você") usa prompt mínimo estável, sem skills,
  workspace, arquivo atual nem histórico velho (só 4 mensagens
  recentes), com teto de 256 tokens; agente tem teto de 1024.
  Servidor sobe com `-t 4 -tb 6 --parallel 1 --cache-prompt`
  (POCO/Snapdragon 7s Gen 2: geração nos 4 núcleos de
  performance, leitura do prompt com 6; slot único e cache de
  prompt reusam o prefixo entre mensagens, e o pedido manda
  `cache_prompt`/`id_slot`). Se o servidor antigo estiver com
  outra configuração, o Ligar reinicia com a nova. Ferramentas
  e honestidade do modo agente não mudam.

## Novidades da 1.4.11

- **MK IA cabe no contexto**: bug do POCO na 1.4.10 — ela ligava,
  mas um simples "oi" dava HTTP 400 "request (5636 tokens)
  exceeds the available context size": o app mandava o prompt
  completo (sistema + todas as skills ativas inteiras + arquivos
  + histórico) e o servidor subia com `-c 2048`. Correção dos
  dois lados: servidor sobe com contexto maior (3B: `-c 8192`,
  cache KV ~290 MB; 7B: `-c 6144`, KV ~340 MB — 8192 no 7B
  apertaria a RAM dos 8 GB) e, se já houver servidor rodando com
  contexto menor (ex.: subido na mão com 2048), o Ligar derruba
  e sobe de novo conferindo o `n_ctx` no `/props`. Para o
  provedor MK IA o prompt vai enxuto (`MkIaPrompt` +
  `systemPromptMkIa`): regras de ferramenta/honestidade do
  treino em forma curta, só as skills relevantes pro pedido e
  resumidas (sem relevância, só os nomes), anexos/arquivo atual
  truncados, workspace até 60 arquivos e histórico só com as
  mensagens recentes dentro do teto — alvo ~1,5-2,2 mil tokens
  de sistema. As outras IAs seguem com o prompt completo. Erro
  400 de contexto agora mostra a causa com os números e o que
  fazer, em vez de "troque de modelo".

## Novidades da 1.4.10

- **Ligar da MK IA espera o servidor de verdade**: bug do POCO na
  1.4.9 — o script de ligar contém `nohup`, então a ponte com o
  Termux classificava o comando como "segundo plano", devolvia em
  2 s com o aviso interno da ponte e o app marcava Erro mostrando
  esse aviso como se fosse log do servidor, sem esperar o
  /health. Agora conferir/instalar/ligar/desligar da MK IA rodam
  em primeiro plano forçado (sem watchdog nem cancelamento pelo
  Parar do chat), o script imprime progresso, usa
  `termux-wake-lock`, trunca o log próprio `~/.mk-ia.log` a cada
  subida e o erro mostra só as últimas linhas reais desse log.
  Rede de segurança: se o script desistir mas o /health responder
  pelo próprio app, marca Ligada. Manual no Termux já funcionava;
  agora o botão Ligar faz o mesmo sozinho.

## Novidades da 1.4.9

- **Ligar faz tudo sozinho**: confere o llama-server no Termux,
  instala via bridge se faltar (com aviso), sobe o servidor com
  nohup (127.0.0.1:8087, -c 2048 -t 6), espera o /health e so
  entao marca Ligada; se ja houver servidor na 8087, reaproveita.
  Desligar mata o servidor. Nada de comando na mao.
- **MK IA conversa de verdade**: cleartext (HTTP) liberado só para
  127.0.0.1/localhost via `network_security_config.xml` — o servidor
  local da MK IA no Termux (llama-server, porta 8087) responde; todo o
  resto continua exigindo HTTPS. Corrige o erro "Cleartext HTTP traffic
  to 127.0.0.1 not permitted" ao mandar mensagem para a MK IA ligada.

## Novidades da 1.4.8

- **Seletor da MK IA sem caminho real copia o modelo**: bug do
  POCO — ao escolher `mk-ia-3b.gguf`, o seletor não entregava o
  caminho completo e o app só mandava mover pra Download. Agora:
  caminho real existente vale direto; senão o app procura o
  arquivo nos locais comuns (Download/Downloads/Documents e a
  pasta de modelos); não achando, **copia o arquivo escolhido
  pra `Documents/CodeMobileMK/modelos/`** (pasta que o Termux
  enxerga) com progresso em %, confere o tamanho copiado e usa
  esse caminho. Cópia já completa é reaproveitada.
- **Frente desconhecida (null) logo após abrir o alvo não bloqueia
  mais o toque**: bug provado no POCO na 1.4.7 — alvo Gemini
  (`com.google.android.apps.bard`) registrado, print ok, mas o
  toque bloqueou com "app-alvo fora da frente (desconhecido)",
  frente `null`. Causa: a detecção de primeiro plano lê só
  `mCurrentFocus`/`mFocusedApp` do `dumpsys window windows`; na
  transição de abertura (e na janela do assistente) o Android
  devolve `mCurrentFocus=null` sem `mFocusedApp` legível, então a
  detecção retorna desconhecido mesmo com o alvo na tela. Agora:
  (1) ao abrir o alvo, o app espera a tela assentar (~1,2 s) e,
  antes de tocar/digitar/deslizar/voltar, reconfere o foco
  algumas vezes (~0,7 s + 0,9 s + 1,2 s) enquanto ele vier
  desconhecido; (2) continuando desconhecido, vale uma **janela
  segura de 60 s contados da abertura bem-sucedida do alvo
  registrado na sessão** — dentro dela, a ação vale no alvo
  recém-aberto (com aviso no chat); a janela não renova com
  print/toque e morre ao fechar o alvo ou trocar de tarefa.
  Escopo estreito, sem liberar geral: outro app **identificado**
  na frente continua bloqueando mesmo dentro da janela (inclusive
  Busca/Discover no pacote do Google), frente desconhecida muito
  depois de abrir ou sem alvo registrado continua bloqueada, o
  apelido do Gemini (1.4.7) continua valendo e as proibições
  (WhatsApp, banco, Configurações, instalador, senha — inclusive
  abrir pelo shell) ficam intactas. Trava anti-mentira (1.4.4),
  painel compacto com Ocultar, contador de ações reais e
  "Travado, sem agir" (1.4.5), alvo registrado e conferência de
  acessibilidade (1.4.6), limite interno de 100 rodadas e Parar
  real não mudam; a implementação de acessibilidade não foi
  alterada.
- **Endurecimento do shell de controle (revisão da 1.4.8)**:
  registro de alvo/janela só de lançamento inequívoco (comando
  único de abertura, ou `am force-stop <mesmo alvo> && abertura`);
  `echo`/comentário/`|| true`/`; echo`/`sleep` não registram nem
  renovam a janela. O comando shell é varrido inteiro antes de
  executar: qualquer pacote proibido citado (composto, com
  aspas, opções do monkey, `cmd activity`, `force-stop`/`pm
  clear` em proibido), intent de Configurações
  (`android.settings.*`), destino não provável (variável,
  intent implícita, wrapper) e `input tap/swipe/text/keyevent`
  direto no shell bloqueiam o comando inteiro — toque/digitação
  só pelas ações com trava de frente. Bancos reais entraram na
  lista por pacote (Nubank `com.nu.production`, Banco do Brasil
  `br.com.bb.android`, Mercado Livre/Pago, BTG, XP, Neon,
  Sicoob, Sicredi, C6, PagBank). Fechar o alvo pelo shell mata a
  janela; Parar durante reconferências/aprovação impede o toque,
  e frente+janela são reconferidas imediatamente antes de
  executar (a janela de 60 s vale no momento do toque, não no
  da aprovação). Digitar confere campo de senha focado na árvore
  da tela (`password="true"`); limitação honesta: se a leitura
  da árvore falhar ou não marcar foco, resta a trava de texto
  ("senha/password") — não é garantia absoluta. Ressalva
  honesta: o shell genérico do Shizuku continua ferramenta ampla
  aprovada pelo modo do MK (lê arquivos, roda comandos); as
  travas acima fecham abertura/toque/digitação fora do alvo,
  não transformam o shell num cofre.
- **Allowlist de gramática do shell (rodada 2 da 1.4.8)**: o
  `shizuku_shell` só aceita formas prováveis — qualquer `$`,
  crase, parênteses, chaves ou barra invertida fora de aspas
  simples (variável, `${IFS}`, subshell, substituição, escape),
  `eval`/`sh`/`bash`/script como comando ou destino de pipe,
  `xargs` com toque/abertura, `base64|sh`, escrever-e-rodar e
  subcomandos de `am`/`pm`/`cmd`/`settings` fora da lista
  conhecida bloqueiam com motivo e orientação da forma
  permitida. Monkey só na forma exata de abertura
  (`monkey -p <pacote> -c android.intent.category.LAUNCHER 1`,
  redirect `>/dev/null 2>&1` permitido); `--pct-*`, contagem
  maior que 1 e `-c HOME` são toque disfarçado e bloqueiam.
  Citar o alvo em fechar/limpar/desabilitar (force-stop,
  `am kill`, `pm`/`cmd package` clear/disable/suspend/hide,
  `kill` com `pidof`) mata a janela na hora, independente do
  resultado do comando; fechar/limpar direto também. Print tem
  trava de proibido/frente; fechar, limpar, conceder permissão
  e logcat têm trava de proibido+alvo (só alvo registrado da
  sessão ou pacote do projeto — ver fechamento abaixo).
  Limitação honesta
  do registro: ele ancora no exit code 0 do lançamento
  inequívoco — se a activity não existir, o monkey/am pode
  retornar 0 sem abrir tela nenhuma, e aí a janela de 60 s vale
  para um alvo que não abriu (a frente identificada de outro
  app continua bloqueando; o risco residual é tocar na tela que
  já estava aberta dentro desses 60 s).
- **Fechamento da 1.4.8 (testador/revisor/segurança)**:
  (1) Parar vale contra turno novo: a geração do turno propaga
  até executar ação/Shizuku, trava de frente, sleep, diálogo de
  aprovação e `ShizukuBridge.exec` — thread de turno velho não
  age mesmo se o turno novo limpou a flag de parada; loops de
  teste têm geração própria idem. (2) Ações de frente
  (tocar/digitar/deslizar/voltar/print) ignoram o pacote do
  argumento: só alvo registrado da sessão ou pacote do projeto.
  (3) Shell genérico bloqueia leitura de tela/notificação/log
  (`screencap`, `screenrecord`, `uiautomator`, `logcat`,
  `dumpsys` fora de window/battery/meminfo/cpuinfo,
  `cmd notification` etc.) e mudança de estado fora da trava
  (`appops`, `dpm`, `locksettings`, `bmgr`, `device_config`);
  `pm enable`/`cmd package enable`/`install-existing` em app
  proibido bloqueiam, e subcomandos de `cmd activity`/`cmd
  package` fora da allowlist conhecida bloqueiam. (4) Proibidos
  novos com pacote conferido na Play: `com.mercadolivre`
  (alias; o real `com.mercadolibre` já estava), BMG
  (`br.com.bancobmg.bancodigital`), Safra
  (`br.livetouch.safra.net`), Banrisul (`br.com.banrisul`),
  Ailos (`br.coop.cecred.cecredmobile`, `br.coop.ailos`) e
  Banco do Nordeste (`br.gov.bnb.nelmobile`). (5) Fechar,
  limpar, conceder permissão e logcat só no alvo registrado ou
  pacote do projeto (pacote arbitrário bloqueia), sempre fora
  de proibido; conceder permissão confirma sempre, mesmo no
  Autônomo; logcat lê só o pid do alvo, sem fallback geral;
  instalar confere o pacote do APK e proibido não instala.
  (6) A janela de 60 s não renova por relançamento sem
  argumento nem monkey exit 0 repetido: só renova com frente
  identificada do alvo, abertura nova após fechar de verdade
  (close/clear/force-stop com exit 0) ou alvo novo. (7) Na rota
  de teste por acessibilidade, guarda antes de agir/ler a
  árvore (serviço intacto): apelido do Gemini exige activity da
  tela do Gemini/assistente e proibido na frente bloqueia;
  árvore da tela idem. (8) Contador de ações reais por
  segmento: `echo am start` não conta; instalar/limpar/
  conceder contam como ação real e, com logcat, entram no
  painel/limite de 100/aviso de acessibilidade; "Travado" não
  nasce travado depois de rodadas só de código. (9) Shells do
  Termux/terminal ganharam trava equivalente (abrir/mexer em
  proibido, `input`, print/leitura de tela bloqueiam, inclusive
  via `sh -c`/`timeout`/atribuição) sem a gramática estrita do
  shell Shizuku: gradle, script, variável e `grep` citando o
  comando continuam normais. Ressalva honesta de sempre: shell
  aprovado pelo modo continua ferramenta ampla de programação;
  as travas fecham controle/leitura fora do alvo, não fazem
  cofre.
- **Fechamento rodada 2 da 1.4.8 (reteste)**: (A) shell Shizuku
  contextual — destrutivo de pacote (`pm`/`cmd package`/`am`
  grant/revoke/clear/uninstall/disable/enable/hide/suspend/
  install-existing/force-stop/kill) só no alvo da sessão, no
  pacote do projeto ou no pacote do lançamento inequívoco do
  próprio comando (`force-stop X && monkey X`); arbitrário
  bloqueia, e grant/clear pelo shell bloqueiam sempre mandando
  pra ação dedicada que confirma. Prefixos
  env/atribuição/timeout/nohup/command/nice/setsid/time/
  redirect são desembrulhados e `find -exec`/`awk system`/`sed`
  com proibido bloqueiam. (B) `getevent`, `/dev/input/*`, `wm`,
  `ime`, `media`, `uimode`, `overlay`, `telecom`, `bugreport*`,
  `dalvikvm`, `awk`/`sed`, `sm`, `atrace`/`perfetto`/
  `simpleperf` e executável por caminho fora da allowlist
  (`/system/bin|/system/xbin` com nome conhecido) bloqueiam;
  `-d`/extras de intent são varridos por pacote/esquema
  proibido (`whatsapp://`, `intent://...package=...`, `market`
  com id proibido). (C) Itaú/Santander/Bradesco/PicPay e demais
  substrings reais entraram no proibido exato da
  acessibilidade; o apelido do Gemini exige componente do host
  (`comp[0]`) + activity certa, e alvo banco bloqueia
  abrir/testar/print/árvore. (D) memória da janela de 60 s por
  pacote: ping-pong A→B→A não renova sem frente identificada
  ou fechamento daquele pacote. (E) Parar com geração em
  `compile_apk` (até `ensureBuildTools`) e `cacar_termux`
  (`huntCancel` no cancelar; `buildOk` só da tarefa atual),
  painel com geração hide/show e reabrir com ≥44dp de largura.
  (F) `shizuku_type`/testador conferem frente antes do dump de
  senha e reconferem depois; Termux desembrulha
  eval/time/nice/setsid/redirect/`find -exec` e varre
  substituição `$()`/crase/process-subst recursivamente;
  `logcat` e `termux-open-url` de esquema proibido bloqueiam.
  (G) contador: `am broadcast` não é abertura e echo de
  "código de saída" não casa (vale a linha final do app);
  loops de teste só postam relatório/cartão e voltam pra IDE
  na geração atual, e Parar teste cancela a IA. (H) prévia do
  painel fiel (`Controlando · 3 ações · 00:35` com respiro,
  Ocultar com contraste e alvo delimitado) em
  `preview/previa-painel-controle-1.4.8.svg` +
  `tools/previa_painel_menor.py`.
- **Rodada 3 da 1.4.8 (mata a classe, não a lista)**: nos dois
  shells (Shizuku e Termux/terminal), qualquer token fora de
  `echo`/`grep`/`cat` que seja `pm|cmd|am|settings|input|
  screencap|getevent|wm|logcat|uiautomator|appops|monkey|
  termux-open-url|xdg-open|linker64` reanalisa a cauda inteira
  como comando, recursivamente — atrás de qualquer wrapper ou
  comando desconhecido. Desembrulham/bloqueiam, aninhados:
  `ionice`, `taskset`, `chrt`, `flock` (incl. `-c '...'` ),
  `watch`, `runcon`, `unshare`, `nsenter`, `setpriv`, `script
  -c`, `coproc`, `exec -a nome`, `env --split-string=` (a forma
  com `=` escapava). Composto `if/while/until/for/do/then/
  else/elif`: no Shizuku bloqueia inteiro; no Termux
  desembrulha e varre condição/corpo (loop de programação
  continua normal). `xargs` varre o miolo recursivamente,
  `find` varre **todos** os `-exec/-execdir`, `awk` varre
  **todos** os `system()` (e pipe pra string). Monkey exige
  exatamente um `-c android.intent.category.LAUNCHER` (sem
  `-c`, `-c x` ou dois `-c` bloqueiam). `content://` com
  authority de app proibido (`content://com.whatsapp.
  provider/...`, banco, `content://settings`) bloqueia em
  intent, `termux-open-url`/`xdg-open` e `content query`;
  `linker/linker64` executando binário e `termux-open-url`/
  `xdg-open` de esquema proibido (incl. deep-link `wa.me`/
  `t.me`) bloqueiam também no shell Shizuku. Painel: 340→372dp,
  linha curta (`3 ações · 00:35`, aguardando virou estado
  "Aguardando"), respiro ≥8dp entre estado/contador/Ocultar/
  Parar e autosize pra nunca truncar o relógio; prévia PNG
  válida 1080×2400 em `preview/previa-painel-controle-1.4.8.png`
  e `your_files/` (SVG da mesma fonte ao lado, gerador em
  `tools/previa_painel_menor.py` com asserts de respiro).
  Serviço de acessibilidade intacto.
  **Resíduo honesto (não é cofre)**: abrir um app permitido que
  por dentro redireciona/deep-linka pra outro (launcher
  abrindo atalho, Chrome seguindo redirect/`whatsapp://` de
  página, app intermediário repassando intent/notificação)
  não é provado pela trava de pacote do lançamento — a trava
  de frente bloqueia o toque/print seguinte se o proibido
  vier identificado pra frente, mas a abertura em si pelo
  intermediário pode acontecer. Idem Termux-programação:
  script/gradle/python aprovado pelo modo roda com as
  permissões do Termux e o conteúdo dele não é varrido linha
  a linha; a trava lê o comando direto (wrappers/substituição
  inclusos), não transforma shell de programação em cofre.
- **Rodada 4 da 1.4.8 (só Termux/terminal; prévia ok,
  acessibilidade intacta)**: corpo de `case` depois do `)` do
  padrão é varrido no mesmo segmento (`case $x in a) input
  tap;; esac`, padrão colado `a)input`, segundo padrão com
  `|` idem; `select` continua varrido pelo corpo no `do`, e
  lista/padrão citando `input`/`logcat` não bloqueia).
  Subshell colado normaliza os parênteses (`(input tap)`,
  `(pm clear com.whatsapp)` bloqueiam; `(ls -l)` passa).
  `${IFS}`/`$IFS` vira separador antes de tokenizar
  (`input${IFS}tap`, inclusive atrás de wrapper/`xargs`).
  `$'...'`/`$"..."` em posição de comando decodifica antes
  de tokenizar (`$'input' tap`, `in$'put' tap`,
  `$'\x69nput' tap` bloqueiam; `echo $'ola\nmundo'` passa).
  Brace/glob que expande pra classe bloqueia (`{input,}`,
  `{input,tap}`, `{pm,clear} com.whatsapp`,
  `/system/bin/inpu?`, `inpu[t]`; glob comum `*.txt`,
  `ls /system/bin/*` e brace de pasta `{src,test}` passam).
  Pipe/herestring/process-subst pra `sh`/`bash`/`env sh`
  com conteúdo literal varre o literal (`echo 'input tap' |
  sh`, `sh <<< 'input tap'`, `bash <(echo 'input tap')`,
  `echo 'input tap' > >(sh)` bloqueiam; `echo 'ls -l' | sh`,
  `echo 'input tap' | cat`, `sh -c 'ls'`/`sh script.sh`
  recebendo pipe passam). `cmd` ganhou a mesma allowlist de
  subserviço do shell Shizuku: só `cmd activity
  start/broadcast/force-stop/kill`, `cmd package` da lista
  conhecida e `cmd input` (bloqueado como toque) — `cmd
  wifi`, `cmd connectivity`, `cmd phone/location/power/
  window/clipboard/content` e qualquer outro subserviço
  bloqueiam igual ao Shizuku. Falso positivo de arquivo
  chamado `input`: cauda vazia de comando inofensivo sozinho
  não bloqueia mais na varredura genérica (`ls input`,
  `mkdir input`, `git add input`, `ls /system/bin/input`
  passam; direto, `xargs input` e `find -exec input`
  continuam bloqueando, porque lá executa com argumento de
  fora). **Falso positivo declarado (não afrouxado)**:
  `ls logcat`, `mkdir logcat`, `git add logcat` (idem
  `screencap`/`getevent`) continuam bloqueando, porque
  sozinhos eles já leem log/tela/toque e a varredura não
  distingue argumento de cauda executada por wrapper
  desconhecido; idem cauda não vazia (`ls input logcat`,
  `mkdir {input,output}`) e `cmd` sozinho/`cmd -l` (allowlist
  igual ao Shizuku). Resíduo de sempre: conteúdo não
  literal alimentando shell (`cat script.sh | sh`, script/
  gradle/python) não é varrido linha a linha.

- **Rodada 5 da 1.4.8 (furos do reteste da rodada 4)**:
  tokenizador com aninhamento (`${IFS:- }`, `${x:-sem nome}`
  e `$(echo 'input tap')` são um token só) e IFS com
  operador/aninhado vira separador (`input${IFS:- }tap`,
  `input${x:-${IFS}}tap`, `input${IFS:0:1}tap` bloqueiam).
  `printf`/`echo -e` com escape `\xHH`/octal e `base64 -d`
  (inclusive `openssl base64 -d`) de literal alimentando
  shell são decodificados e varridos (`printf
  '\x69nput tap' | sh`, `echo <b64> | base64 -d | sh`,
  `eval $(echo <b64> | base64 -d)` bloqueiam; decodificar
  pra `ls -l`, imprimir sem shell e codificar pra shell
  passam). `tee >(sh)` em qualquer posição, pipe `|&` e
  `xargs -I/-i/-0 sh -c` com placeholder literal varrem o
  literal do pipe/herestring. Continuação de linha junta
  (`in\<quebra>put tap` bloqueia; gradle multilinha
  passa). Herestring antes do comando (`<<< 'input tap'
  sh`) e `<<<$(echo 'input tap')` varrem o literal.
  `app_process`/`dalvikvm` entram na classe do Termux
  (direto, atrás de wrapper/`foo`/`xargs`/`find -exec`,
  glob/brace; `ls app_process` continua arquivo).
  Expansão em posição de comando reconstrói literal
  (`${x:-input} tap`, `in${x}put tap`, `in$9put tap`,
  `$(echo input) tap`, `x=input; $x tap`, `for x in
  input; do $x tap; done` bloqueiam) ou bloqueia cauda
  perigosa não provável (`$x tap`, `$(cat arq) tap`), sem
  quebrar variável comum (`$EDITOR arq`,
  `$JAVA_HOME/bin/java -version`, `${x:-ls} -l`, `x=ls;
  $x -l` passam). No Shizuku, glob em posição de comando
  ou cauda reanalisa expandido (`inpu[t] tap`, `p[m]
  clear`, `foo inpu[t] tap` bloqueiam) e `cd /system/bin`
  é rastreado (`cd /system/bin && ./input tap` bloqueia
  como input, `cd /system && cd bin && inpu[t] tap` idem;
  `cd /system/bin && ./ls`, `./pm list packages` passam;
  `cd /sdcard && ./ls` continua fora da allowlist).
  Resíduo de sempre: conteúdo não literal alimentando
  shell (`cat script.sh | sh`, script/gradle/python) não
  é varrido linha a linha.
- **Rodada 6 da 1.4.8 (furos do reteste da rodada 5)**:
  `xargs sh -c` com placeholder posicional substitui
  `$0`-`$9`, `$@`, `$*` e `eval "$1"` pelos argumentos
  anexados/substituídos e varre o script resultante, em
  todas as combinações `-0`/`-d`/`-I`/`-i` com literal
  do pipe/herestring (`printf 'input tap 1 2\0' | xargs
  -0 sh -c '$0'`, `echo 'input tap 1 2' | xargs -I{} sh
  -c 'eval "$1"' sh {}` bloqueiam; `ls -l` nas mesmas
  formas passa). Decodificador literal generalizado no
  pipeline/herestring/`$(...)`/`eval`: `base32 -d`
  (inclusive `openssl enc -base32 -d` e `basenc`),
  `xxd -r -p` (e `-rp`, dump `-r`), `tr` com conjuntos
  literais (faixas, classes, `-d`, `-s`, complemento) e
  `sed s///` transformando o literal (`s#x#i#`, vários
  `-e`, `&`/`\1`, `y///`, `-n .../p`) são aplicados
  sobre o literal antes de varrer o que alimenta o
  shell; codificar pra shell, decodificar pra `ls -l` e
  imprimir sem shell passam. No Shizuku,
  `app_process32`/`app_process64` e `dalvikvm` com
  qualquer classe bloqueiam direto, por caminho
  (`/system/bin/app_process32`, `cd /system/bin &&
  ./app_process64`), atrás de wrapper/comando
  desconhecido, `xargs` e glob (`app_process3[2]`);
  `ls -l` e `ls app_process32` passam. No Termux, array
  é rastreado (`a=(input tap 1 2); "${a[@]}"`,
  `${a[*]}`, `${a[0]}`, fatia, `a+=(...)`, `a[0]=...`,
  `declare -a`), `read -a`/`read` com herestring ou
  process-subst literal idem, e alias com
  `expand_aliases` expande em posição de comando
  (`alias x='input tap 1 2'` + `x` bloqueia; `alias
  ll='ls -l'` + `ll` passa, `unalias` desfaz).
  `coproc sh` é rastreado como destino: `echo 'input
  tap 1 2' >&${COPROC[1]}` (nomeado, `printf`, pipe pra
  `cat >&` idem) varre o literal; `coproc cat`,
  `coproc sh -c 'ls'` e `echo 'ls -l'` pro coproc
  passam. Resíduo de sempre: conteúdo não literal
  alimentando shell não é varrido linha a linha.
- **Rodada 7 da 1.4.8 (furos do reteste da rodada 6)**:
  `IFS=' ' read -ra a <<< 'input tap'` (e `IFS=,`,
  IFS anterior, `read -d`, `mapfile -d`) captura com o
  IFS vigente — atribuição-prefixo antes de
  `read`/`mapfile`/`printf -v`/`alias`/`coproc` vale
  só pra esse comando e não vaza pra sessão; executar
  `"${a[@]}"` bloqueia, `ls -l` nas mesmas formas
  passa. Coproc aceita fd entre aspas
  (`>&"${COPROC[1]}"`, `>& "${COPROC[1]}"`,
  `>"/dev/fd/${COPROC[1]}"`, alias `exec 3>&...`/
  `exec {fd}>&...` com `>&3`/`>&$fd`), `printf %s
  "$x"` não parte mais a variável em palavras na
  varredura (pipe e coproc), e decoder/awk/cut/tr/sed
  como **último** segmento do pipe pro coproc
  transforma o literal antes de varrer
  (`echo <b64> | base64 -d >&${COPROC[1]}` bloqueia).
  `awk` e `cut` viraram transformadores literais
  modelados alimentando shell/coproc/eval/herestring:
  awk `print`/`$1, $2` com `-F`, `substr`, `sub`/`gsub`,
  atribuição de campo/variável, `printf`/`sprintf`,
  `tolower`/`toupper`, padrão, `BEGIN`/`END` (inclusive
  `awk 'BEGIN{print "input tap 1 2"}' | sh`); cut
  `-c`/`-b`/`-f` com faixas, `-d`,
  `--output-delimiter`, `-s`, `--complement`, `-z`.
  Análise conservadora: transformador fora do modelado
  sobre literal conhecido (awk com `for`/função,
  `perl -pe`, `dd`, filtro desconhecido, `tr`/`sed`
  com conjunto/script por variável) vira marcador
  **não-provável** — imprimir/citar passa, alimentar
  shell/coproc/eval/`sh -c`/xargs ou executar como
  comando bloqueia (`x=$(echo foo | meu_filtro); eval
  "$x"` idem; `echo $x` passa). Atribuição-prefixo
  antes de `eval`/`sh -c` entra no ambiente do script
  (`x='input tap 1 2' eval "$x"` bloqueia). `head`/
  `tail -n N` mantêm N linhas na varredura. Comandos
  normais de build/arquivo não mudam (`awk '{print
  $1}' arquivo`, `cut -d: -f1 arquivo`, gradle);
  resíduo de sempre: conteúdo não literal alimentando
  shell (`cat script.sh | sh`, script/gradle/python)
  não é varrido linha a linha, e arquivo como entrada
  de transformador é esse mesmo resíduo. Janela null
  de 60 s, proibidos, outro app na frente, Parar,
  acessibilidade intacta, anti-mentira, painel/
  Ocultar, contador/"Travado, sem agir", alvo da
  sessão, apelido Gemini e limite de 100 rodadas não
  mudam.

- **Rodada 8 da 1.4.8 (furos do reteste da rodada 7)**:
  transformador que extrai/monta trecho de literal
  conhecido vira **não-provável** igual aos da rodada
  7 (imprimir/citar passa, alimentar
  shell/coproc/eval/xargs/`source` bloqueia):
  `grep`/`egrep -o`/`-oE`/`--only-matching` sobre
  literal (inclusive WhatsApp/Configurações extraídos
  do meio da linha), `paste -d' ' <(echo ...) ...`,
  `comm -12` e `join ... | cut ...` com entrada
  literal `<(echo ...)`/herestring/pipe — com entrada
  só de arquivo continuam resíduo e uso normal em
  arquivo sem shell não muda. `head`/`tail` modelados
  com sinal: `tail -c +N`/`-n +N` começa no byte/linha
  N (`echo 'xxinput tap' | tail -c +3 | sh` bloqueia),
  `tail -c -N`, `head -c -N` idem, inclusive como
  fonte com herestring/process-subst. Gramática:
  `set -- 'input tap 1 2'` rastreia posicionais
  (`$1`/`${1}`/`eval $1`/`"$@"` bloqueiam, `ls -l` e
  `echo $1` passam, `shift` anda a fila);
  `f(){ local a=(input tap 1 2); "${a[@]}"; }` captura
  array/escalar local dentro de função;
  `read -r -d '' x <<< '...'` captura o literal
  inteiro (token vazio `''` não some mais, `-d''`
  colado idem, `IFS=$'\n' read -d '' -a a` separa
  pelo IFS, `mapfile -d ''` idem). `read` em composto
  recebe o literal do stdin do composto: pipe pra
  `while read`/`{ IFS=, read -ra a; }`/`( read ... )`,
  herestring e `< <(echo ...)` no fechamento
  (`while read x; do eval "$x"; done <<< '...'`,
  `while IFS=' ' read -ra a; do "${a[@]}"; done
  <<< '...'` bloqueiam; `while read` + `echo`,
  `ls -l` no mesmo formato e `done < lista.txt`
  passam). Corpo de `trap` literal é varrido igual
  `eval` nos dois shells (`trap 'input tap' EXIT`/
  `DEBUG` e abrir WhatsApp bloqueiam, `trap 'echo
  ...' EXIT` passa). `svc wifi/data/power` entra na
  classe de sistema bloqueada no Termux (`svc help`
  passa). Revisor: `awk` `BEGIN`/`END` (e `function`
  chamada neles) fora do modelado **sem** entrada
  literal vira não-provável em vez de sumir
  (`awk 'BEGIN{for(...) print "input tap"}' | sh`,
  `END` idem, `x=$(awk ...); eval`, coproc bloqueiam;
  imprimir números e `BEGIN{print "ls -l"} | sh`
  passam), e `yes 'input tap' | head -n 1 | sh` é
  fonte literal modelada (`yes | head -n 3` passa).
  Benignos conferidos: grep/tail/paste/uniq/nl em
  arquivo sem shell, gradle/git, `awk`/`cut` em
  arquivo. Resíduo declarado continua o mesmo:
  conteúdo de script/interpretador (`python -c`,
  `cat script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read` não são varridos. Janela null
  de 60 s, proibidos, outro app na frente, Parar,
  acessibilidade intacta, anti-mentira, painel/
  Ocultar, contador/"Travado, sem agir", alvo da
  sessão, apelido Gemini e limite de 100 rodadas não
  mudam.

- **Rodada 9 da 1.4.8 (furos do reteste da rodada 8)**:
  revisor: `read` sem variável grava em `REPLY`
  (`while read; do $REPLY; done <<< 'input tap 1 2'`,
  pipe pra `while read -r` com `eval "$REPLY"`,
  `read <<< '...'; $REPLY`, `read -p 'x: '` idem
  bloqueiam; `echo "$REPLY"` e `ls -l` passam);
  `head -1` forma curta é 1 linha (`yes`/`echo
  'input tap 1 2' | head -1 | sh`, `x=$(... | head
  -1); eval`, coproc bloqueiam; `head -1 arquivo`,
  `ls -l` e primeira linha `ls -l` de `printf`
  passam); `tail -c 14`/`-c=14`/`--bytes=14`/
  `--bytes 14` contam a quebra final do fluxo
  (`echo 'xxinput tap 1 2' | tail -c 14 | sh`
  bloqueia; `tail -c 500 log.txt` e `ls -l` passam).
  Testador A: transformador como **primeiro segmento**
  com literal via herestring/process-subst/redirect/
  `if=` vira não-provável também na fonte, igual no
  pipe — `dd if=<(echo ...)`, `jq -r '.x' <<< {...}`,
  `strings`/`shuf`/`nl | cut`/`column -t`/`expand`/
  `iconv`/`pv`/`sponge` com `<(echo ...)` e
  `sort`/`rev`/`tac`/`uniq`/`dd` via `<<<`, `<(...)`,
  `< <(...)` e `if=/dev/stdin` alimentando
  shell/`eval`/coproc bloqueiam (inclusive abrir
  WhatsApp via `dd`/`jq`); `sort`/`tac`/`rev`/`uniq`/
  `grep` são modelados de verdade
  (`printf 'ls -l\ninput tap 1 2' | sort | head -n 1
  | sh` bloqueia porque `input` vem primeiro,
  `rev <<< '2 1 pat tupni' | sh` idem) e `ls -l` nas
  mesmas formas modeladas passa, imprimir/citar
  passa e arquivo como entrada continua resíduo.
  Testador B (gramática): chamada de função liga os
  posicionais e varre o corpo (`f(){ eval "$1"; };
  f 'input tap 1 2'`, `$1`, `local x=$1`, `shift`,
  `for i in "$@"`, WhatsApp/Configurações pelo
  argumento bloqueiam; `f 'ls -l'` passa);
  `set -- 'input tap 1 2'; for i; do eval "$i"; done`
  (for sem lista itera posicionais), associativo
  `declare -A m=([k]='input tap 1 2'); eval
  "${m[k]}"`, nameref `declare -n`/`local -n r=x;
  eval "$r"` e indireto `y='...'; x=y; eval "${!x}"`
  bloqueiam com `ls -l` passando nos mesmos padrões;
  `if read -r x; then eval "$x"; fi <<< '...'`
  recebe o literal do composto e fd literal é
  rastreado (`exec 3<<< '...'; sh <&3`, `exec 3<
  <(echo '...'); cat <&3 | sh`, `{fd}` idem;
  `ls -l` e `exec 3< arquivo; sh <&3` passam).
  Benignos conferidos: gradle/git, `awk`/`cut` em
  arquivo, `while read` + `echo`, `trap` + `echo`,
  `svc help`, `yes | head`. Resíduo declarado
  continua o mesmo: conteúdo de script/interpretador
  (`python -c`, `cat script.sh | sh`, `curl | sh` —
  MK decidiu que curl passa) e arquivo como entrada
  de transformador/`read`/fd não são varridos.
  Janela null de 60 s, proibidos, outro app na
  frente, Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir", alvo
  da sessão, apelido Gemini e limite de 100 rodadas
  não mudam. Sem APK nesta rodada (código, testes e
  README).

- **Rodada 10 da 1.4.8 (furos do reteste da rodada 9)**:
  heredoc é fonte literal igual herestring —
  `jq -r .x <<EOF | sh` com corpo
  `{"x":"input tap 1 2"}` (e `<<'EOF'`, `<<-EOF`,
  transformadores em geral, `x=$(jq ... <<EOF)`,
  `read`/`while read`/`exec 3<<EOF`) bloqueia;
  transformador modelado transforma de verdade
  (`rev`/`sort` com heredoc), não modelado sobre
  literal vira não-provável igual no pipe, e
  imprimir, `ls -l` modelado, gravar em arquivo
  (`cat > nota.txt <<EOF`) e aritmética
  (`$((1<<2))`, `((x=1<<2))`) passam. Nameref por
  posicional avaliado (`f(){ local -n r=$1; eval
  "$r"; }; x='input tap 1 2'; f x`, `${1}`,
  pendente, `r=$n`) e `select` sem lista iterando
  posicionais (`set -- 'input tap 1 2'; select i;
  do eval "$i"; done <<< 1`) bloqueiam com `ls -l`
  e `echo` passando. `printf -v a[0] 'input tap
  1 2'; eval "${a[0]}"` (citado, `a[1]`, `m[k]`,
  `a[$i]`, nome avaliado, `read a[0]`) rastreia o
  elemento igual atribuição indexada. Fd literal
  no fechamento de composto vale dentro dele
  (`{ sh <&3; } 3<<< 'input tap 1 2'`, subshell,
  `while`/`if`/`for`/`case`/`select`, `3< <(echo
  ...)`, `{fd}`, heredoc no fechamento, stdin de
  composto `{ sh; } <<<`/`{ cat; } <<< | sh`, mesmo
  segmento `sh 3<<< '...' <&3` e chamada de função
  com fd) e restaura depois; `ls -l` e arquivo
  como fonte passam. Fd0 explícito é stdin
  (`sh 0<<< 'input tap 1 2'`, `env sh`/`xargs`
  idem, `exec 0<<<`/`exec <<<` alimentando
  `sh`/`read`/transformador), fd diferente de 0
  não é (`sh 3<<< 'input tap 1 2'` passa) e número
  solto antes do `<<<` é argumento (`tail -c 14
  <<< 'xxinput tap 1 2' | sh` bloqueia). Corpo de
  `trap` é avaliado com o ambiente final
  (`trap 'eval "$x"' EXIT; x='input tap 1 2'`,
  sinal `0`, `DEBUG`, trap registrado em função
  bloqueiam; `x='ls -l'`, `trap 'echo "$x"'`,
  `trap - EXIT`, substituir o trap e trocar `x`
  pra `ls -l` depois passam). Benignos conferidos:
  gradle/git, `awk`/`cut` em arquivo, `while read`
  + `echo`, `svc help`, `yes | head`. Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s, proibidos, outro app na frente,
  Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir",
  alvo da sessão, apelido Gemini e limite de 100
  rodadas não mudam. Checks rodada10 nos dois
  sentidos na suíte: 467 passaram, 4 falharam —
  as 4 são seções antigas que abortam neste
  ambiente por permissão de escrita em `/tmp`
  (pré-existente, mesma contagem antes da rodada:
  460 passaram, 4 falharam). Sem APK nesta rodada
  (código, testes e README).

- **Rodada 11 da 1.4.8 (furos do reteste da rodada
  10)**: último redirect de stdin vence —
  `sh`/`cat`/`read` com `<<A <<B` leem B (B perigoso
  bloqueia, B benigno passa), três heredocs,
  `0<<A 0<<B`, grupo `{ sh; } <<A <<B` e ordens
  heredoc+herestring (`cat <<< 'ls -l' <<EOF | sh`
  com corpo perigoso bloqueia, `cat <<EOF <<<
  'ls -l' | sh` passa), inclusive dup de fd por
  último (`sh <&3 <&4`) e arquivo por último como
  resíduo (`sh <<< 'input tap 1 2' < script.sh`
  passa, ordem inversa bloqueia). `printf -v`
  colado rastreia igual ao separado (`-va[0]`,
  `-vx`, `-vm[k]`, com formato e WhatsApp bloqueiam;
  `ls -l` e imprimir passam). Fd/stdin de grupo
  propaga aninhado: `{ { sh <&3; }; } 3<<<`,
  `{ if/while/função …; } 3<<<`, `{ { sh; }; } <<<`,
  `time { sh <&3; } 3<<<`, `! { … }` e `time`/`!`
  em composto de stdin bloqueiam com `ls -l`
  passando; redirect do fechamento interno vence o
  do externo dentro dele, e fd diferente de 0 não é
  stdin (`{ sh; } 3<<< 'input tap 1 2'` passa).
  Corpo de `trap` só expansão tardia bloqueia
  (`trap '$x'`/`'${x}' EXIT; x='input tap 1 2'` e
  abrir WhatsApp, nos dois shells; `x='ls -l'`,
  `trap 'echo "$x"'` e `trap "$x"` avaliado na
  definição passam); trap tardio em subshell
  dispara no fechamento com o ambiente de dentro
  (`(trap 'eval "$x"' EXIT; x='input tap 1 2')`
  bloqueia no Termux, trap de fora com `x=…` dentro
  do subshell e atribuição que não vaza passam); e
  `local` de função não entra no ambiente final do
  trap (`f(){ local x='input tap 1 2'; trap 'eval
  "$x"' EXIT; }; f` passa, global perigoso com
  local benigno bloqueia pelo global, global
  atribuído na função entra). Benignos conferidos:
  gradle/git, `awk`/`cut` em arquivo, `while read`
  + `echo`, `svc help`, `yes | head`. Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s, proibidos, outro app na frente,
  Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir",
  alvo da sessão, apelido Gemini e limite de 100
  rodadas não mudam. Checks rodada11 nos dois
  sentidos na suíte: 471 passaram, 4 falharam —
  as 4 são as mesmas seções antigas que abortam
  neste ambiente por permissão de escrita em `/tmp`
  (pré-existente, mesma contagem antes da rodada:
  467 passaram, 4 falharam). Sem APK nesta rodada
  (código, testes e README).
- **Rodada 12 da 1.4.8 (furos do reteste da rodada
  11)**: `command`/`builtin` (incl. `-p`, `--` e
  repetido, atrás de `time`/`!`/grupo/case e de
  atribuição-prefixo) desembrulha no rastreio de
  `printf -v`/`read`/`declare`/`local`/`typeset`/
  `export`/`set --`/`trap` igual a forma direta,
  inclusive `declare -a a=(...)`; `command -v` só
  consulta e passa, remoção/substituição de trap
  via `command` vale. No Shizuku, o mesmo
  desembrulho vale no rastreio de `trap '$x'`
  (registro, remoção e substituição). Stdin de
  composto `case` propaga pro ramo: `case`/`time
  case`/`! case`/`{ case …; }` com `sh`/`cat | sh`/
  `read` + `eval` e literal no fechamento
  (`<<<`/heredoc) bloqueiam, inclusive grupo/case
  aninhado no ramo; `ls -l` e fd diferente de 0
  passam. Subscript aritmético avalia o índice:
  `printf -v 'a[1+0]'` (e `a[2*3]`, `a[(1)]`,
  `a[0x1]`, `a[010]` octal, `a[i+0]`, ternário,
  shift, colado `-va[1+0]`, `read`/`declare`/
  `local`/atribuição/literal de array idem) grava
  no elemento certo e a leitura `${a[1+0]}` resolve
  o elemento exato; benigno e outro índice passam.
  Trap em subshell usa o ambiente herdado e o de
  dentro (`x` perigoso fora + `(trap 'eval "$x"'
  EXIT)`, função definida/chamada em subshell,
  inclusive colada `(f(){ …; }; f)`), e trap
  `'$x'` vale pelo ambiente final: benigno no fim
  passa mesmo com perigoso antes, `local` de
  função não vaza pro trap, remoção/substituição
  dentro do subshell respeita o registro de lá sem
  cancelar o trap de fora. Falsos positivos
  fechados: último redirect vence process-subst
  (`sh < <(echo perigoso) <<< 'ls -l'` passa,
  ordem inversa e operando `bash <(echo …)`
  bloqueiam, fd3 não é stdin), função definida em
  grupo com fd chamada fora não bloqueia (chamada
  dentro do grupo bloqueia) e trap em pipe já
  disparou no fim do elemento/composto em pipe
  (atribuição perigosa depois passa, perigosa
  antes bloqueia, substituição/remoção no pipe
  não cancela o trap do pai). Benignos conferidos:
  gradle/git, `awk`/`cut` em arquivo, `while read`
  + `echo`, `svc help`, `yes | head`. Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s, proibidos, outro app na frente,
  Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir",
  alvo da sessão, apelido Gemini e limite de 100
  rodadas não mudam. Checks rodada12 nos dois
  sentidos na suíte: 476 passaram, 4 falharam —
  as 4 são as mesmas seções antigas que abortam
  neste ambiente por permissão de escrita em `/tmp`
  (pré-existente, mesma contagem antes da rodada:
  471 passaram, 4 falharam). Sem APK nesta rodada
  (código, testes e README).
- **Rodada 13 da 1.4.8 (furos do reteste da rodada
  12)**: stdin de pipe chegando a `case` vale dentro
  do ramo (`echo 'input tap 1 2' | case x in x) sh;;
  esac`, `| case … cat;; esac | sh`, grupo/`time`/`!`/
  aninhado idem; `ls -l` e `cat script.sh | case …`
  passam — e o `esac <<< '…' | sh` da rodada 12 volta
  a segmentar o pipe). Redirect de stdin/fd na
  definição de função vale na chamada e vence pipe/
  redirect da chamada igual ao bash (`f(){ sh; } <<<
  'input tap 1 2'; f`, `read`+`eval`, `cat` em pipe,
  `3<<<` com `sh <&3`, heredoc, `function f`, conteúdo
  `"$x"` avaliado na chamada; `ls -l`, definição sem
  chamada e arquivo na definição passam). `select`
  lê a linha do stdin pra `REPLY` (`select x; do eval
  "$REPLY"; done <<< 'input tap 1 2'`, com lista,
  heredoc e pipe pra grupo bloqueiam; `ls -l`, número
  de escolha e stdin de arquivo passam). `unset` de
  elemento limpa só aquele elemento/chave (`unset
  'a[0]'` com `a[1]` perigoso continua bloqueando,
  elemento limpo e `${a[@]}` depois passam, escalar
  com `[0]` some). Padrão de `case` com parêntese
  citado/escapado não esconde o ramo (`case 'a)b' in
  'a)b') sh <<< '…'`, `a\)b)`, `@(a|b))`, `[)])`,
  padrão chamado `esac)`; `ls -l`/`echo` passam).
  `declare`/`local`/`typeset` com `-l`/`-u` gravam o
  valor transformado (`declare -l x='INPUT TAP 1 2';
  eval "$x"` e abrir WhatsApp em maiúsculas bloqueiam,
  inclusive atributo antes da atribuição e `-la` em
  array; `-u`, `+l` depois e valor anterior à
  declaração passam). `source`/`.` por `/dev/fd/N` e
  `/proc/self/fd/N` com fd literal executam o literal
  do fd (`exec 3<<< 'input tap 1 2'; source /dev/fd/3`,
  mesmo segmento, grupo, shell e `cat /dev/fd/3 | sh`
  idem; `ls -l` e fd sem literal passam). Trap sob
  `lastpipe` registra no shell atual quando é o último
  elemento do pipe (`shopt -s lastpipe; echo hi | trap
  'eval "$x"' EXIT; x='input tap 1 2'` e grupo idem
  bloqueiam no fim, remoção sob `lastpipe` vale; sem
  `lastpipe`, com `-u` depois, no meio do pipe e
  `x='ls -l'` passam). Shells alternativos
  `ash`/`ksh`/`fish`/`tcsh`/`csh`/`xonsh`/`yash` leem
  stdin/`-c`/herestring igual `sh` (inclusive
  `busybox ash` e glob `a[s]h`; `-c 'ls -l'` e script
  de arquivo passam, no Shizuku bloqueiam igual shell).
  `run-as` citando app proibido bloqueia no Termux
  (`run-as com.whatsapp ls`, atrás de
  `command`/`timeout`/`env` e pacote por variável;
  app comum, `echo`/`ls` citando passam). Benignos
  conferidos: gradle/git, `awk`/`cut` em arquivo,
  `while read` + `echo`, `svc help`, `yes | head`.
  Resíduo declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s, proibidos, outro app na frente,
  Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir",
  alvo da sessão, apelido Gemini e limite de 100
  rodadas não mudam. Checks rodada13 nos dois
  sentidos na suíte: 524 passaram, 0 falharam.
  Sem APK nesta rodada (código, testes e README).

- **Rodada 14 da 1.4.8 (furos do reteste da rodada
  13)**: caminho de fd normalizado antes de casar
  (barras duplicadas e componente `.` somem:
  `/proc/self/fd/./3`, `/proc//self//fd/3`,
  `//dev//fd/./3`) e dono do fd pode ser
  `self`/`thread-self`/`$$`/`$BASHPID`/`${BASHPID}`
  — `source`/`.`/`sh` com esse operando, `cat
  /proc/thread-self/fd/3 | sh` e redirect
  `sh < /proc/$BASHPID/fd/3` executam o literal do
  fd e bloqueiam; `ls -l`, fd sem literal e
  `ls -l /proc/self/fd/3` passam. Shells
  `osh`/`nu`/`elvish`/`pwsh` entraram nas mesmas
  listas dos alternativos da rodada 13 (stdin/pipe/
  herestring/`-c`, allowlist do Shizuku, executável
  por caminho, glob/brace; `pwsh -Command` e
  `nu --commands` são o `-c` deles) — `-c 'ls -l'`
  e script de arquivo (`osh script.sh`,
  `nu script.nu`, `elvish script.elv`,
  `pwsh script.ps1`) passam no Termux. Sob
  `lastpipe`, função como último elemento do
  pipeline roda no shell atual: trap/`read`/
  atribuição dentro dela vazam pro chamador
  (`shopt -s lastpipe; f(){ x='input tap 1 2'; };
  echo hi | f; eval "$x"`, `read` do pipe e trap
  idem, `{ f; }` idem bloqueiam); subshell
  explícito `(f)`/`( f )` não vaza, sem `lastpipe`,
  com `-u`, no meio do pipe (`| f | cat`,
  `| { f; } | cat`), `local` e `x='ls -l'` passam.
  `run-as` de app proibido **sem comando** bloqueia
  (ele abre shell do app: `run-as com.whatsapp`,
  `env run-as com.whatsapp`, pipe/herestring
  alimentando esse shell, pacote por variável; a
  checagem agora vem antes do desembrulho, que
  apagava run-as+pacote e deixava o segmento
  vazio); app comum sem comando, com `env`/pipe/
  herestring, e `echo` citando passam. Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s, proibidos, outro app na frente,
  Parar, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador/"Travado, sem agir",
  alvo da sessão, apelido Gemini e limite de 100
  rodadas não mudam. Checks rodada14 nos dois
  sentidos na suíte: 528 passaram, 0 falharam.
  Sem APK nesta rodada (código, testes e README).

- **Rodada 15 da 1.4.8 (furos do reteste da rodada
  14)**: fd de alocação `{fd}` também por caminho
  (`exec {fd}<<< 'input tap 1 2'; source /dev/fd/$fd`,
  `cat /proc/self/fd/${fd} | sh`), `dd if=` de fd
  (`dd if=/dev/fd/3 | sh`, `if="$p"`, count/skip/conv
  modelados), caminho em variável com `$$`/`$BASHPID`
  (`p=/proc/$$/fd/3; source "$p"`, `cat "$p" | sh`,
  `d=/proc/$$/fd; source "$d/3"`) e dono via
  `task/<tid>` (`/proc/self/task/123/fd/3`,
  `/proc/$$/task/$$/fd/3`) executam o literal do fd e
  bloqueiam; `ls -l`, fd sem literal e caminho de
  `ls -l` passam. Shells `powershell`/`oil`/`ysh`/
  `ion`/`murex`/`rc` entraram nas mesmas listas
  (stdin/pipe/herestring/`-c`, allowlist do Shizuku,
  executável por caminho, glob/brace); `pwsh`/
  `powershell -EncodedCommand`/`-e`/`-ec`/`-enc`
  decodifica base64 UTF-16LE e varre o comando,
  prefixo `-Comm` (e `-Com`) vale `-Command`,
  `nu -e`/`--execute` e `osh --eval` (com ou sem
  `=valor`) são o `-c` deles — `-c 'ls -l'`, encoded
  benigno e script de arquivo passam no Termux, e
  stdin de pipe não executa atrás dessas flags.
  `declare`/`local`/`typeset -g` é global mesmo
  dentro de função (escalar, array `-ga` e
  `declare -g x` liberando a atribuição seguinte);
  sob `lastpipe`, `x+=` e `${x:=}`/`${x=}` por expansão
  vazam igual atribuição comum (`echo hi | { x+=
  'input tap 1 2'; }; eval "$x"`, `: ${x:=...}` fora
  de pipe idem; valor já presente, aspas simples e
  `ls -l` passam). Pipeline e job em background
  rodam em subshell de verdade no rastreio:
  atribuição/`read`/trap/fd/função de elemento de
  pipe ou de job `&` não vaza pro shell atual
  (inclusive sob `lastpipe` com `&` — o falso
  positivo da rodada), mas o literal de saída do
  elemento continua alimentando o sink do pipe
  (`{ x='input tap 1 2'; echo "$x"; } | sh`,
  `{ cat; } <<< '...' | sh` bloqueiam) e trap de
  dentro dispara no fechamento com o ambiente de
  dentro. `run-as` atrás de wrapper com argumento
  (`env -u`/`--unset FOO`, `flock arquivo`,
  `flock -c '...'`, sudo/timeout/watch/xargs/
  find -exec) e comando/pacote por variável, glob
  ou brace (`c=run-as; $c`, `run-a[s]`,
  `{run-as,com.whatsapp}`, `com.whatsap[p]`,
  `com.{whatsapp,example}`) bloqueia em app
  proibido; cauda genérica reanalisa shell e
  `run-as` atrás de comando desconhecido (`foo pwsh
  -c '...'`, `foo run-as com.whatsapp`, `foo nu -e`),
  com `ls`/`git add` citando e cauda vazia passando;
  `proot`/`fakeroot` são wrapper no Termux (comando
  de dentro vale pra trava, sem comando é spawn de
  shell, `--help`/`--version` passam) e bloqueiam
  no Shizuku igual `run-as`. Resíduo declarado
  continua o mesmo: conteúdo de script/interpretador
  (`python -c`, `cat script.sh | sh`, `curl | sh` —
  MK decidiu que curl passa) e arquivo como entrada
  de transformador/`read`/fd não são varridos.
  Janela null de 60 s, proibidos, outro app na
  frente, Parar, acessibilidade intacta,
  anti-mentira, painel/Ocultar, contador/"Travado,
  sem agir", alvo da sessão, apelido Gemini e
  limite de 100 rodadas não mudam. Checks rodada15
  nos dois sentidos na suíte (533 checks no total):
  nenhum check falhou e os da rodada15 passaram;
  nesta rodada o ambiente bloqueou o processo Java
  de gravar arquivo temporário (EPERM), então 4
  seções antigas que gravam temp (zipImport,
  fileTools, apkInspector, backupTools) abortaram
  sem rodar — 495 passaram, 4 abortos de ambiente,
  não de check. Sem APK nesta rodada (código,
  testes e README).
- **Rodada 16 da 1.4.8 (furos do reteste da rodada
  15)**: transformador com operando de fd lê o
  literal do fd igual `cat`/`source` (`exec 3<<<
  'input tap 1 2'; sed -n p /dev/fd/3 | sh`,
  `base64 -d`, `cut -c3-`, `awk '{print}'`, `tr`,
  `grep -o`, `head -1` idem, inclusive operando por
  variável `p=/dev/fd/3; sed -n p $p` e diretório
  composto `d=/dev/fd; base64 -d $d/3`); o operando
  de fd sai dos tokens antes de transformar, então
  não vira "arquivo" de resíduo — fd sem literal
  conhecido e arquivo comum como entrada continuam
  passando (resíduo declarado). Caminho de fd com
  aritmética e glob resolve o fd conhecido
  (`cat /dev/fd/$((1+2)) | sh`, `source
  /dev/fd/$((1+2))`, `dd if=/dev/fd/$((1+2))`,
  `cat /proc/*/fd/3`, `cat /dev/fd/[3]`, `sed -n p
  /proc/*/fd/3` bloqueiam; `ls -l` no fd e fd sem
  literal passam). Diretório composto com
  `$$`/`task` idem (`d=/proc/$$/fd; cat $d/3 | sh`,
  `d=/proc/self/task/$$; cat $d/fd/3`,
  `cat /proc/$$/task/$$/fd/3`,
  `cat /proc/self/task/*/fd/3` bloqueiam; benigno
  e `ls -l` no caminho passam). `declare -g`
  seguido de `local` benigno não apaga o global
  (`f(){ declare -g x='input tap 1 2'; local
  x='ls -l'; }; f; eval "$x"` bloqueia, ordem
  inversa idem; global benigno com `local`
  perigoso e `local` sem `-g` passam). Nesta
  rodada o trecho perdido de `ControlTools.java`
  (cerca de 8.800 linhas apagadas por um patch)
  foi reconstruído a partir da suíte/README até
  nenhum check falhar, sem afrouxar trava nenhuma.
  Resíduo declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s só pra alvo registrado, proibidos,
  outro app na frente, Parar por geração,
  acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/"Travado,
  sem agir", alvo da sessão, apelido Gemini e
  limite de 100 rodadas não mudam. Checks rodada16
  nos dois sentidos na suíte (537 checks no total):
  nenhum check falhou e os da rodada16 passaram;
  neste ambiente 4 seções antigas que gravam temp
  (zipImport, fileTools, apkInspector, backupTools)
  abortam por EPERM em `/tmp` — 499 passaram, 4
  abortos de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).
- **Rodada 17 da 1.4.8 (furos do reteste da rodada
  16)**: transformador multi-operando com arquivo
  comum ao lado do fd não apaga o literal do fd
  (`exec 3<<< 'input tap 1 2'; sed -n p arquivo.txt
  /dev/fd/3 | sh`, ordem inversa e `awk '{print}'`
  idem, inclusive dois fd com um benigno e um
  perigoso bloqueiam; fd benigno + arquivo e só
  arquivos passam — arquivo continua resíduo
  declarado). Transformador em subshell com fd
  herdado idem (`(sed -n p /dev/fd/3) | sh` colado,
  `( awk '{print}' /dev/fd/3 ) | sh` espaçado,
  `(awk ...)`/`(base64 -d /dev/fd/3)`/`(cat
  /dev/fd/3)` e `x=$(sed -n p /dev/fd/3); eval
  "$x"` bloqueiam; `ls -l` no fd passa e fd criado
  dentro do subshell não vaza pra fora). Brace no
  caminho de fd expande pros operandos
  (`cat /dev/fd/{3,4}`, `{4,3}`, `{3..4}`,
  `cat /proc/{self,$$}/fd/3`,
  `sed -n p /dev/fd/{4,3}`, `source /dev/fd/{3,4}`
  e `cat {/dev/fd/3,arquivo.txt}` bloqueiam com fd
  perigoso; brace só com fd benigno passa). Glob de
  pid numérico no dono/tid resolve o fd
  (`cat /proc/[0-9]*/fd/3 | sh`,
  `sed -n p /proc/[0-9]*/fd/3`,
  `source /proc/[0-9]*/fd/3` e
  `cat /proc/self/task/[0-9]*/fd/3` bloqueiam;
  `ls -l` no fd e fd sem literal passam). Default
  no número do fd resolve igual operando direto
  (`cat /dev/fd/${x:-3} | sh`,
  `source /dev/fd/${x:-3}`,
  `sed -n p /dev/fd/${x:-3}` e
  `dd if=/dev/fd/${x:-3}` bloqueiam; `x` definido
  vence o default, fd benigno passa e `${x-3}` com
  `x` vazio não vira fd). `declare -g`/`-ga`/`-gA`
  sem valor libera a atribuição seguinte como
  global mesmo com `local` posterior
  (`f(){ declare -g x; x='input tap 1 2'; local
  x='ls -l'; }; f; eval "$x"`,
  `declare -ga a; a=('input tap 1 2'); local
  a=('ls -l')` e `declare -gA m; m[k]='input tap
  1 2'; local -A m=([k]='ls -l')` bloqueiam;
  global benigno com `local` perigoso, `local`
  antes da atribuição perigosa e array global
  benigno com `local` perigoso passam). Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos. Janela
  null de 60 s só pra alvo registrado, proibidos,
  outro app na frente, Parar por geração,
  acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/"Travado,
  sem agir", alvo da sessão, apelido Gemini e
  limite de 100 rodadas não mudam. Checks rodada17
  nos dois sentidos na suíte (543 checks no total):
  nenhum check falhou e os da rodada17 passaram;
  neste ambiente 4 seções antigas que gravam temp
  (zipImport, fileTools, apkInspector, backupTools)
  abortam por EPERM em `/tmp` — 505 passaram, 4
  abortos de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).
- **Rodada 18 da 1.4.8 (furos do reteste da rodada
  17)**: escopo de função fechado por profundidade
  — escrita comum antes do `local` escreve fora
  dele e sobrevive ao retorno (`f(){ x='input tap
  1 2'; local x='ls -l'; }; f; eval "$x"`, array/
  associativo idem), igual `read`, `printf -v`,
  `mapfile -t` (o `-t` do mapfile não tem valor e
  engolia o nome do array), `for` e `select` antes
  do `local`; benigno antes com `local` perigoso
  passa, e escrita no `local` do chamador (escopo
  dinâmico) volta pra ele sem virar global.
  `local -g` sem valor libera a atribuição seguinte
  como global igual `declare -g` (`local -g x;
  x='input tap 1 2'; local x='ls -l'`, `-ga`/`-gA`
  e `read` idem; `local` antes da atribuição
  perigosa passa). `declare -g`/`local -g` **com**
  valor mantém o nome global pras reatribuições
  seguintes até um `local` sombrear (`declare -g
  x='ls -l'; x='input tap 1 2'; local x='ls -l'`
  bloqueia, reatribuir benigno por cima do global
  perigoso passa, `-ga`/`-gA`/`printf -v` idem).
  Multi-operando `-` ao lado do fd soma stdin +
  fd transformados (`sed -n p - /dev/fd/3`,
  `/dev/fd/3 -`, `-- -`, `awk`/`cat`/`sort` idem,
  inclusive stdin do pipe perigoso com fd benigno
  e o inverso; benigno+benigno passa) e `-` ao
  lado de arquivo não apaga o stdin conhecido
  (`echo 'input tap 1 2' | sed -n p - arquivo.txt
  | sh`, `awk`/`cut`/`base64`/`cat` idem; benigno
  + arquivo e só arquivo passam — arquivo continua
  resíduo declarado). Subshell colado como primeiro
  comando do corpo da função pareia a definição e
  varre o fd herdado na chamada (`f(){ (sed -n p
  /dev/fd/3) | sh; }; f`, `function f { ...; }`,
  redirect de fd na chamada `f 3<<< '...'`,
  `(sh <&3)` e `(source /dev/fd/3)` idem; benigno,
  definição sem chamada e fd criado dentro do
  subshell sem vazar passam). Resíduo declarado
  continua o mesmo: conteúdo de script/
  interpretador (`python -c`, `cat script.sh |
  sh`, `curl | sh` — MK decidiu que curl passa) e
  arquivo como entrada de transformador/`read`/fd
  não são varridos. Janela null de 60 s só pra
  alvo registrado, proibidos, outro app na frente,
  Parar por geração, acessibilidade intacta,
  anti-mentira, painel/Ocultar, contador de ações
  reais/"Travado, sem agir", alvo da sessão,
  apelido Gemini e limite de 100 rodadas não
  mudam. Checks rodada18 nos dois sentidos na
  suíte (550 checks no total): 550 passaram, 0
  falharam nesta rodada. Sem APK nesta rodada
  (código, testes e README).
- **Rodada 19 da 1.4.8 (furos do reteste da rodada
  18)**: `export`/`readonly` dentro de função
  escrevem no escopo visível, não são locais
  (`f(){ export x='input tap 1 2'; local
  x='ls -l'; }; f; eval "$x"`, sem valor +
  atribuição e `readonly` idem; benigno antes com
  `local` perigoso, `export` depois do `local` e
  `declare` na função passam). `for`/`select`
  enxergam todos os valores da lista, item citado
  inteiro (`for x in 'ls -l' 'input tap 1 2'; do
  eval "$x"; done`, `select ... <<< 2`, array
  `"${a[@]}"`; benignos e escolha 1 passam).
  Multi-operando `<(...)`/fd/`-` concatena as
  fontes na ordem antes de transformar (`cat
  <(echo 'ls -l') <(echo 'input tap 1 2') | sh`,
  `sed -n '2p'`/`awk 'NR==2'` multi leem a linha
  2 da concatenação, `head`/`tail`/`awk FNR` por
  fonte; `sed -n '1p'` multi com perigoso na
  segunda fonte e benigno+arquivo passam).
  Subshell aninhado colado pareia e varre o fd
  herdado (`f(){ ((sed -n p /dev/fd/3) | sh); };
  f`, espaçado e fora de função idem; benigno
  passa). `read`/`mapfile -u FD` leem do fd, não
  do stdin (`read -u 3`/`-u3`/`-u $n`, `mapfile
  -t -u 3`, herestring benigna ao lado não
  esconde; fd benigno passa). Função aninhada
  definida e chamada dentro da de fora (ou depois
  dela) executa o corpo (`f(){ g(){ x='input tap
  1 2'; }; g; }; f; eval "$x"`, `function g() {
  ...; }` e `read <&3` idem; benigna e definida
  sem chamada passam). `/dev/fd/0` é stdin igual
  `-`/`/dev/stdin` (`cat`/`sed`/`sort /dev/fd/0`,
  inclusive ao lado de arquivo; benigno passa).
  `dd` é transformador modelado (`echo 'input
  tap 1 2' | dd | sh` bloqueia, benigno passa,
  `bs`/`skip`/`count`/`conv` cortam/transformam,
  `of=` arquivo não alimenta o pipe) e `dd
  if=/dev/stdin`/`if=/dev/fd/0`/`if=-` leem o
  stdin do pipe (`if=arquivo` continua resíduo).
  `exec` dentro do subshell não esconde o
  transformador (`(exec sed -n p /dev/fd/3) | sh`,
  `(exec sed -n p)` no pipe; benigno passa).
  Redirect de stderr depois do transformador não
  apaga o stdout (`sed -n p 2>/dev/null`,
  `awk`/`head`/`base64 -d` idem; `>arquivo`
  continua fora do pipe). `for ((...))`/`while
  ((...))` em função não quebram o pareamento
  (escrita antes do `local` e fd herdado no corpo
  varridos; benigno passa). Corpo subshell de
  função define e chama igual `{ ...; }`
  (`function f() (sed -n p /dev/fd/3 | sh); f`,
  `function f ( ... )` e `f() ( ... )`; benigno,
  sem chamada e escrita do subshell sem vazar
  passam). Resíduo declarado continua o mesmo:
  conteúdo de script/interpretador (`python -c`,
  `cat script.sh | sh`, `curl | sh` — MK decidiu
  que curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado,
  proibidos, outro app na frente, Parar por
  geração, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/
  "Travado, sem agir", alvo da sessão, apelido
  Gemini e limite de 100 rodadas não mudam.
  Checks rodada19 nos dois sentidos na suíte
  (563 checks no total): 563 passaram, 0 falharam
  nesta rodada. Sem APK nesta rodada (código,
  testes e README).
- **Rodada 20 da 1.4.8 (furos do reteste da rodada
  19)**: operando `/dev/stdin` executa o stdin
  igual shell sozinho (`echo 'input tap 1 2' | sh
  /dev/stdin`, `bash`/`dash`/`env sh`/`timeout`
  idem, `source`/`.` `/dev/stdin` e `/dev/fd/0`
  com herestring, `sh -- /dev/stdin`, `sh -s
  script.sh` e caminho por variável bloqueiam;
  `ls -l` no stdin passa e `sh script.sh`/
  `source arquivo.sh` recebendo herestring
  continuam resíduo do script). Subshell espaçado
  com fd em função varre o fd herdado na chamada
  (`f(){ ( sh <&3 ); }; f`, redirect no fechamento
  `( sh ) <&3`, corpo subshell `f() ( sh <&3 )`,
  grupo `{ ( sh <&3 ); } 3<<<`, dup espaçado
  `<& 3` e pipe idem; benigno e definição sem
  chamada passam). Redirect de stdin identidade
  no pipe não troca a entrada do transformador
  (`echo 'input tap 1 2' | sed -n p <&0 | sh`,
  `0<&0`, `</dev/fd/0`, `</dev/stdin`, colado ou
  espaçado, `awk`/`cat`/`head`/`sort`/`base64 -d`
  e filtro desconhecido idem bloqueiam; benigno,
  arquivo por último e herestring vencendo o
  `<&0` passam). Fd zero-padded é o mesmo fd
  (`read -u 03`/`-u03`, `mapfile -u 003`,
  `readarray -u 03`, `-u $n` com `n=03`, `-u 00`
  no stdin, `-u 010` no fd 10, `sh <&03` e
  `exec 03<<<` idem; benigno passa).
  `mapfile -O valor` grava a partir da origem e
  preserva os outros elementos (`-O 1`/`-O1`/
  `readarray -O`, `-O $n`, `-O 2 -u 3`, `-O 0`
  mantendo `a[1]` e `-s 1 -O 1` idem bloqueiam;
  benigno na origem e elemento vazio antes dela
  passam). Brace na lista do `for`/`select`
  expande pros itens (`for x in {'ls -l','input
  tap 1 2'}`, `{ls,input}` com `eval "$x tap"`,
  `select` brace escolhendo o segundo, escopo
  antes do `local` e faixa `{0..1}` com `a[x]`
  bloqueiam; benignos e escolha 1 passam).
  `exec > >(sh)` liga o stdout vigente num shell
  igual coproc (`exec > >(bash)`, `1>`, `>>`,
  `echo "$x"`, subshell/função, `2>&1` com
  `echo >&2`, `exec 3>`/`{fd}>`/`2> >(sh)` com
  dup pro fd, transformador/`cat` em pipe e
  chamada de função escrevendo nele bloqueiam;
  `ls -l`, `echo > arquivo`, `exec > >(cat)`,
  subshell fechado sem vazar, `exec > /dev/null`
  desligando e `echo >&2` sem stderr ligado
  passam). `for ((...)) do` sem `;` não cola o
  corpo no cabeçalho (`f(){ for ((i=0;i<1;i++))
  do x='input tap 1 2'; done; local x='ls -l';
  }; f; eval "$x"`, fd herdado no corpo,
  `while ((...)) do`, `if ((1)) then` e
  `while [[...]] do` idem bloqueiam; benigno
  passa). Redirect na definição com corpo
  subshell vale na chamada e vence o da chamada
  (`function f() (sh) <<<`, `f() (sh) <<<`,
  `function f (sh) <<<`, `(sh <&3) 3<<<`,
  `(cat) <<<` com `f | sh`, `(sed -n p
  /dev/fd/3) 3<<<`, `(cat <&3) 3<<<`, corpo
  espaçado `( sh ) <<<` e heredoc na definição
  bloqueiam; benigno, sem chamada, arquivo na
  definição e definição benigna vencendo chamada
  perigosa passam). Índice negativo conta do fim
  do array indexado (`${a[-1]}`/`${a[-2]}`,
  `a[-1]=`/`+=`, `printf -v 'a[-1]'`, `read
  'a[-1]'`, `mapfile -O 1` + `${a[-1]}`,
  `${a[- 1]}`/`${a[0-1]}`, comando por
  `"${a[-1]}"`, `a+=` e `local` idem bloqueiam;
  último benigno, `unset 'a[-1]'` e chave
  negativa de associativo passam). Resíduo
  declarado continua o mesmo: conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado,
  proibidos, outro app na frente, Parar por
  geração, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/
  "Travado, sem agir", alvo da sessão, apelido
  Gemini e limite de 100 rodadas não mudam.
  Checks rodada20 nos dois sentidos na suíte
  (583 checks no total): nenhum check falhou e
  os da rodada20 passaram; neste ambiente 4
  seções antigas que gravam temp (zipImport,
  fileTools, apkInspector, backupTools) abortam
  por EPERM em `/tmp` — 545 passaram, 4 abortos
  de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).
- **Rodada 21 da 1.4.8 (furos do reteste da rodada
  20)**: `read`/`mapfile -u +N` lê o fd N igual
  `-u N` (`-u +3`/`-u+3`/`-u +03`/`-u +0` no stdin/
  `-u $n` com `n=+3` bloqueiam; fd benigno passa).
  Callback do `mapfile -C` executa durante a
  leitura a cada `-c` linhas com `$1` índice e
  `$2` linha (`-C 'eval "$2"' -c 1`, função
  `cb(){ eval "$2"; }`, callback perigoso por si,
  `-c 2`, `-u 3` e `-O 1` bloqueiam;
  `echo "$2"`, linha benigna e sem `-c`/`-c 0`
  — que nunca executam — passam). Brace na
  atribuição de array expande pros elementos
  (`a=({'ls -l','input tap 1 2'})`, `a=({ls,input})`,
  `declare -a`, `a+=({...})`, `local` em função e
  `a=({0..1})` indexando outro array bloqueiam;
  benignos passam). Nameref de array resolve o
  alvo (`declare -n r=a` com `${r[1]}`, `r[1]=`,
  `r+=(...)`, `mapfile r`, `local -n` e
  `${r[-1]}` bloqueiam; sobrescrever benigno pelo
  nameref passa). Índice pelo comprimento
  (`${a[${#a[@]}-1]}`, `i=${#a[@]}` com `a[i-1]`,
  `${#a[@]}-2` e depois de `a+=` bloqueiam;
  último benigno passa). Transformação
  `${x@L}`/`${x@U}` aplica de verdade
  (`INPUT TAP 1 2` com `@L`, `@U` depois `@L`,
  elemento e `${a[@]@L}` bloqueiam; `LS -L` com
  `@L` e `input tap` com `@U` passam). Fd por
  variável em subshell/função/grupo lê o fd
  herdado (`n=3; (sh <&$n)`, `f(){ (sh <&$n); }`,
  `n=03` com `<&${n}`, `sed /dev/fd/$n` idem
  bloqueiam; fd benigno e `n=4` no fd benigno
  passam). Redirect em ordem, último vence
  (arquivo antes de herestring/`<&3` perigoso e
  `3<&0 < arquivo <&3` salvando o pipe bloqueiam;
  `< arquivo <&0`/`<&0 < arquivo` com pipe
  perigoso — o dup copia o stdin já trocado —
  arquivo por último e fd benigno passam).
  Brace de faixa reversa no `for`/`select`
  (`{1..0}` e `{2..0..-1}` com `a[x]` perigoso,
  `select` escolhendo o primeiro bloqueiam;
  benignos e escolha do benigno passam).
  `exec >& >(sh)` liga stdout+stderr no shell
  igual `exec > >(sh)` (echo depois, `echo >&2`,
  `echo >& >(sh)` e pipeline `tee >(sh)`/
  `cat > >(sh)`/`sed > >(sh)` bloqueiam; `ls -l`,
  `tee >(cat)` e `exec >& >(cat)` passam).
  Redirect de dup fd na definição com corpo
  subshell (e `{ ...; }`) vale na chamada na
  ordem escrita (`f() (sh <&3) 3<&0` com stdin
  perigoso da chamada, `f() (sh) 0<&3`,
  `(cat <&3) 3<&0` e `(cat >&3) 3>&1` em pipe pra
  shell, `3<&0 <<< 'ls -l'` guardando o stdin da
  chamada bloqueiam; benigno, sem chamada e
  `<<< 'ls -l' 3<&0` guardando o benigno
  passam). Resíduo declarado continua o mesmo:
  conteúdo de script/interpretador (`python -c`,
  `cat script.sh | sh`, `curl | sh` — MK decidiu
  que curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado,
  proibidos, outro app na frente, Parar por
  geração, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/
  "Travado, sem agir", alvo da sessão, apelido
  Gemini e limite de 100 rodadas não mudam.
  Checks rodada21 nos dois sentidos na suíte
  (605 checks no total): nenhum check falhou e
  os da rodada21 passaram; neste ambiente 4
  seções antigas que gravam temp (zipImport,
  fileTools, apkInspector, backupTools) abortam
  por EPERM em `/tmp` — 567 passaram, 4 abortos
  de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).
- **Rodada 22 da 1.4.8 (furos do reteste da rodada
  21)**: decremento/incremento colado conta de
  verdade (`i=${#a[@]}; ((i--))`/`((--i))` e
  depois de `a+=(...)`, `i=0; ((i++))`/`((++i))`,
  `((i--,1))`, `x=$((i--))`, `: $((--i))` e
  `${a[--i]}` direto bloqueiam; cair em elemento
  benigno passa — `((i--))` era lido como padrão
  de `case` e o efeito era reaplicado nas
  avaliações especulativas do mesmo segmento).
  `read`/`mapfile -u $fd` com fd dinâmico
  (`exec {fd}<<< '...'; read -u $fd`/`-u ${fd}`/
  `-u"$fd"`/`-u ${fd:-3}` e `mapfile -u $fd`
  bloqueiam, herestring benigna ao lado não
  esconde o fd; fd dinâmico benigno e segundo fd
  benigno passam). Dup de fd aritmético/default/
  espaçado resolve pro fd (`sh <&$((1+2))`,
  `sh <&${n:-3}`, `sh 0<& $((1+2))`,
  `cat <&${n:-3} | sh`, `exec 4<& $((1+2))`,
  `sh <& ${n:-3}`, `cat <& $((1+2)) | sh`,
  `sh <&${a[0]}`, saída `echo ... >&$((1+2))`/
  `>& ${n:-3}` pro fd ligado em `>(sh)` e
  `coproc sh` com `>&$((COPROC[1]+0))`
  bloqueiam; fd benigno, `$((2+2))` no fd
  benigno e variável definida vencendo o default
  passam). Brace de faixa negativa resolve índice
  do fim do array (`for x in {-1..-2}`/
  `{-1..-3..-1}`/`{-1..-3}`/`{-1..-2..1}` com
  `a[x]` perigoso bloqueiam — a primeira volta
  `-1` é o último elemento; só benignos e
  `select` escolhendo o benigno passam).
  Pipeline dentro de `>(...)` executa o stdin
  transformado pelo miolo (`echo ... > >(cat | sh)`,
  `tee >(cat | sh)`, `exec > >(cat | sh)`,
  `>& >(sed -n p | sh)`, `>(cat | cat | sh)`,
  `tee >(tail -n 1 | sh)`, `>(sh | cat)`,
  `>(grep input | sh)`, `>(cat | bash)`,
  `>(cat | env sh)`, `2> >(cat | sh) >&2` e
  `exec 3> >(cat | sh)` com `>&3` bloqueiam;
  `>(cat | cat)`, `>(head -n 1 | sh)` com benigno
  primeiro — via redirect, `tee`, `exec` e `>&3`
  — e literal benigno passam). Callback do
  `mapfile` por variável guarda o texto cru
  single-quoted (`cb='eval "$2"'` com `-C "$cb"`/
  `-C $cb`/`-C ${cb}`, cópia `c2=$cb`, dentro de
  função, elemento `a=('eval "$2"')` e
  `x='eval "$y"'` bloqueiam — o `$2` só expande
  quando o callback roda; `echo "$2"`, linha
  benigna e sem `-c` passam). `local -n`
  escrevendo em array global por elemento vaza
  pra fora da função (`r[1]=`/`r[0]=`/`r[-1]=`,
  `declare -n`, `printf -v 'r[1]'`, `read 'r[1]'`
  e `unset 'r[1]'` + escrita bloqueiam; alvo
  local — `local a=(...)`/`local x=` antes do
  nameref — e escrita benigna passam). Escrita
  em índice pelo comprimento grava no elemento
  certo (`a[${#a[@]}]=`, `a[${#a[@]}-1]=`,
  `a[${#a[@]}]+=`, `a[ ${#a[@]} ]=`,
  `a[${#a[*]}]=` e `declare -a` bloqueiam ao
  avaliar o elemento/`a[@]`; escrever benigno e
  só imprimir passam). Resíduo declarado
  continua o mesmo: conteúdo de
  script/interpretador (`python -c`,
  `cat script.sh | sh`, `curl | sh` — MK decidiu
  que curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado,
  proibidos, outro app na frente, Parar por
  geração, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/
  "Travado, sem agir", alvo da sessão, apelido
  Gemini e limite de 100 rodadas não mudam.
  Checks rodada22 nos dois sentidos na suíte
  (621 checks no total): nenhum check falhou e
  os da rodada22 passaram; neste ambiente 4
  seções antigas que gravam temp (zipImport,
  fileTools, apkInspector, backupTools) abortam
  por EPERM em `/tmp` — 583 passaram, 4 abortos
  de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).
- **Rodada 23 da 1.4.8 (furos do reteste da rodada
  22)**: `declare`/`local -i` avalia a atribuição
  como aritmética (`declare -i i=0; i=i+1`,
  `declare -i i=1; i+=1` soma em vez de
  concatenar, `local -i` em função idem
  bloqueiam; cair em elemento benigno passa).
  Elemento contador `b[0]` conta de verdade
  (`((b[0]--))`/`((++b[0]))`/`((b[0]=1))`/
  `((b[0]+=1))`, `b[0]=1`, `b[0]+=1`,
  `printf -v 'b[0]'` e `read 'b[0]'` bloqueiam,
  com dedupe do efeito por segmento igual
  escalar; benigno passa). Cabeçalho
  `for ((init;cond;incr))` é simulado: o corpo
  vale em todas as voltas (`for ((i=0;i<2;i++))`
  com `a[i]`, reverso `i=2;i>0;i--` com
  `a[i-1]`) e o valor final vale no `done`
  (efeito depois do loop `((i--)); eval a[i]`
  bloqueia; uma volta benigna e corpo benigno
  passam). Fd dinâmico por cópia/aritmética/
  indireção/array resolve pro mesmo fd
  (`n=$fd; read -u $n`/`-u $((n+0))`/`sh <&$n`/
  `echo >&$n`, `read -u $((fd+0))`,
  `nome=fd; read -u ${!nome}`/`sh <&${!nome}` e
  `exec {fds[0]}<<<`/`{fds[0]}> >(sh)` com
  `${fds[0]}` bloqueiam; fd benigno passa, e
  `/dev/fd/$fd` continua bloqueando). Consumo
  de fd/stdin linha a linha: `read` repetido vê
  a linha seguinte (`exec 3<<<` benigno+perigoso
  com dois `read -u 3`, pipe/grupo herestring,
  `mapfile -n 1` + `read`, `read` + `mapfile`,
  fd dinâmico repetido e `while read` até o fim
  bloqueiam; perigoso primeiro e benigno depois
  passa — antes a segunda leitura via a primeira
  linha de novo nos dois sentidos). Aritmética
  antiga `$[expr]` igual `$((expr))`
  (`i=$[1+1]`, `${a[$[0+1]]}`, `${a[$[i-1]]}`,
  `${a[$[b[0]+1]]}` e `read -u $[1+2]`
  bloqueiam; benigno passa). Callback do
  `mapfile` por função definida/chamada via
  string e texto cru (`cb='f(){ eval "$2"; }';
  eval "$cb"` + `-C f`, `eval 'f(){...}'`,
  `printf -v cb 'eval "$2"'`/`'%s'` e
  `read cb <<< 'eval "$2"'` guardam o `$2` vivo
  e bloqueiam; `echo "$2"` e linha benigna
  passam). Composto em process-substitution
  executa o stdin (`>(while read x; do eval
  "$x"; done)`, `>(if read x; then eval; fi)`,
  `tee >(...)`, `exec > >(...)` e
  `>(read x; eval)` bloqueiam; linha benigna e
  `echo "$x"` passam). `local -n` com `unset`
  sem `-n` apaga o alvo e mantém o nameref, então
  a escrita seguinte vaza pro global (`unset r`/
  `unset -v r` + `r=`/`r[1]=` bloqueiam;
  `unset -n r` vira local comum e passa).
  Resíduo declarado continua o mesmo: conteúdo
  de script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado,
  proibidos, outro app na frente, Parar por
  geração, acessibilidade intacta, anti-mentira,
  painel/Ocultar, contador de ações reais/
  "Travado, sem agir", alvo da sessão, apelido
  Gemini e limite de 100 rodadas não mudam.
  Checks rodada23 nos dois sentidos na suíte
  (639 checks no total): nenhum check falhou e
  os da rodada23 passaram; neste ambiente 4
  seções antigas que gravam temp (zipImport,
  fileTools, apkInspector, backupTools) abortam
  por EPERM em `/tmp` — 601 passaram, 4 abortos
  de ambiente, não de check. Sem APK nesta
  rodada (código, testes e README).

- **Rodada 24 da 1.4.8 (furos do revisor e do
  testador na rodada 23)**: vírgula aritmética
  aplica todos os efeitos em ordem (`((b[0]++,
  b[0]++))`, `((i++, i++))`, `((i+=1, i+=1))`,
  `$((i++, i+1))`, parênteses/ternário e
  `let 'i++' 'i++'` com 2 ou 3 argumentos
  bloqueiam; benigno passa). Loop comum roda
  volta a volta com o valor real de cada volta:
  `for ((i=0;i<2;i++))` com `break` antes do
  `eval` ou `eval;break` com perigoso só na
  volta seguinte passa, `break` + efeito depois
  do loop bloqueia, `continue` torna o resto da
  volta inalcançável, `break 2`/`continue 2`
  propagam, loop aninhado com `break` interno
  não para o externo, zero voltas não roda o
  corpo e a forma sem `do`
  (`for ((...)) { eval "${a[i]}"; }`, bash
  válido) bloqueia. Consumo de fd linha a linha
  atravessa loop comum (`for i in 1 2; do
  read -u 3 x; done`, `while ((i<2))`,
  `while true` com `if ((i>=2)); then break; fi`
  — break em ramo aritmético falso não para o
  loop — e loop aninhado bloqueiam; `break`
  consumindo só a primeira linha benigna e
  perigoso primeiro/benigno depois passam).
  Cópia de fd dinâmico por aritmética resolve
  pro mesmo fd (`n=$((fd))`, `n=$((fd+0))`,
  `n=$[fd]`, `let n=fd`, `declare -i n=fd`,
  `((n=fd))` bloqueiam; `fd+1` é outro fd e
  passa). Callback do `mapfile` segue a
  semântica real do bash (verificada no bash
  5.2): a string é dividida em palavras e
  índice/linha são anexados como argumentos do
  último comando, então quem executa a linha é
  definição+chamada — `-C 'f(){ eval "$2"; }; f'`
  direto, via `cb=`, `printf -v cb`, `cb+=`,
  `function f {...}; f` e `f() (eval "$2"); f`
  bloqueiam, e indireto com `eval` também;
  texto solto `eval "$2"` (direto, via variável,
  `printf -v` ou `read`) vira `eval 0 'linha'`,
  não executa e passa — checks antigos das
  rodadas 21–23 corrigidos pra esse modelo, sem
  liberar forma que executa (`$2` do chamador
  via `set --` continua bloqueando, callback
  indireto benigno `g(){ echo "$1"; }` passa).
  Composto em `>(...)` com função/`case` executa
  o stdin (`>(f(){ read x; eval "$x"; }; f)`,
  `>(f(){ eval "$(cat)"; }; f)`,
  `>(read x; case $x in *) eval "$x";; esac)`,
  `>(case x in x) read x; eval "$x";; esac)`
  (corrigido na rodada 25: o exemplo antigo
  `case x in x/*)` não casa no bash — `x` não
  casa `x/*` — e sugeria semântica inexistente;
  esse ramo morto agora passa, ver FP3 abaixo),
  `case` aninhado e proibido `am start
  com.whatsapp` na mesma forma bloqueiam; linha
  benigna e `echo "$x"` passam). Índice
  contador sem `$` resolve (`a[b[i]]` com
  `b[1]=1`/`b[$i]=1`/`b[i]=1`/
  `printf -v "b[$i]" 1` bloqueia; benigno
  passa). Instalador proibido também no guard
  Termux: `pm install`, `pm install -r`,
  `pm install-create`, via `eval "$x"`, array,
  `for` e variável bloqueiam; `pm list`,
  `pm clear`/`pm uninstall` de app comum e
  `echo pm install...` passam, `pm clear
  com.whatsapp` continua bloqueando pelo pacote
  proibido (decisão do coordenador: destrutivo
  comum é camada de confirmação, só o instalador
  fecha). Falsos positivos corrigidos pela
  semântica real: `local -n r=x; unset r;
  local r='input tap 1 2'` escreve através do
  nameref dentro da função (`eval "$x"` dentro
  bloqueia, versão global bloqueia) mas o alvo
  some na volta, então `eval "$x"` depois passa;
  `declare/local +n r` sem valor desliga o
  nameref e passa, `declare +n r='...'` escreve
  através e bloqueia; `export -i`/`readonly -i`
  inválidos não atribuem nada e
  `declare/local -ni` junto não cria nameref —
  passam, com os vizinhos perigosos reais
  continuando bloqueados. Código morto removido
  (`isCompoundStartSeg`, `isBase64Decode`).
  Resíduo declarado: planos de volta têm teto
  de 256 voltas/itens/linhas; `select` continua
  escolha única; `while` com condição de comando
  comum (não aritmética, não `true`/`:`/`false`,
  não `read`) roda uma volta no modelo; a forma
  `for ((...)) { break; eval...; }` com chaves
  bloqueia nos dois sentidos (fail-closed, falso
  positivo sem furo); e continua o resíduo
  anterior de conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não varridos. Janela
  null de 60 s só pra alvo registrado não
  proibido, proibidos WhatsApp/Telegram/bancos/
  Configurações/instalador/senha, outro app na
  frente bloqueia, Parar por geração, registro
  só exit 0, acessibilidade intacta,
  anti-mentira, painel/contador, apelido Gemini
  estreito e limite de 100 rodadas não mudam.
  Checks rodada24 nos dois sentidos na suíte
  (21 checks novos, 660 no total): **660
  passaram, 0 falharam, 0 abortos** neste
  ambiente (na rodada 23 eram 601 passaram e 4
  abortos EPERM de ambiente em `/tmp`, 639 no
  total; aqui o `/tmp` estava gravável e as 4
  seções antigas rodaram e passaram). Sem APK
  nesta rodada (código, testes e README).

- **Rodada 25 da 1.4.8 (variantes do testador
  e do revisor na rodada 24 + falsos
  positivos)**: callback do `mapfile` montado
  por substituição de comando guarda o texto
  cru com `$` vivo (`cb=$(printf %s 'f(){ eval
  "$2"; }; f')`, `cb=$(echo '...')`, crases,
  partido em pedaços, `cb+=$(...)`,
  `declare cb=$(...)`, `a[0]=$(...)` bloqueiam;
  callback benigno `echo "$2"` e linha benigna
  passam) e por `printf -v` com formato
  multi-argumento (`'%s%s'`/`'%s%s%s'` partido,
  `'%s'` reutilizado com arg extra bloqueiam).
  Indireto com `"$@"` repassa os posicionais
  separados (`g(){ eval "$2"; }; f(){ g "$@"; }`
  via `mapfile` e chamada direta, `${@}`
  bloqueiam; `shift; g "$@"` passa, porque o
  `$2` some). Função definida fora chamada
  dentro de `>(...)` é sink quando o corpo
  consome stdin e executa (`f(){ read x; eval
  "$x"; }; echo 'input tap 1 2' > >(f)`, com
  argumento, `f(){ eval "$(cat)"; }` e proibido
  `am start com.whatsapp` bloqueiam; função
  benigna e linha benigna passam). `local -n
  r=a` seguido de `local/declare/typeset
  r=(...)` escreve o array no alvo dentro da
  função, com e sem `unset r` antes
  (`eval "${r[1]}"` bloqueia; na volta o alvo
  restaura o valor de fora ou some, e
  `eval "${a[1]}"` depois passa). `break`/
  `continue` em pipeline ou background roda em
  subshell e não quebra o loop (`break | cat`,
  `continue | cat`, `for ((...))`, `! break |
  cat`, `time break | cat`, `cat | break`,
  `{ break; } | cat`, `break &` e `(break)`
  bloqueiam com perigoso na volta seguinte;
  `break`, `! break`, `{ break; }` e último
  elemento com `lastpipe` quebram de verdade e
  passam). Cabeçalho colado de composto
  (`{ for`, `( while`, `do for`, `then if`,
  `x) for`) vira elemento próprio, então
  consumo de stdin em loop comum via pipe/grupo
  atravessa volta a volta (`printf ... | { for
  i in 1 2; do read x; done; eval "$x"; }`,
  grupo com herestring, `while read` em pipe,
  loop aninhado 2×2 com perigoso na 4ª linha e
  consumo de fd em loop aninhado bloqueiam;
  perigoso primeiro/benigno depois e EOF
  zerando a variável na 4ª leitura de 3 linhas
  passam). Cópia de fd por vírgula/ternário/
  atribuição aritmética resolve pro mesmo fd
  (`n=$((0,fd))`, `$((fd,fd))`, `$((fd+0,fd))`,
  `let 'n=(0,fd)'`, `((n=(0,fd)))`,
  `$((1?fd:0))`, `$((0?0:fd))` e ternário com
  dois fds diferentes `n=$((x?fd:fd2))`
  bloqueiam; `n=$((fd,0))` e dois fds benignos
  passam). Subscrito com efeito dentro do
  próprio `eval` não dobra mais o índice
  (`eval "${a[(i++,i++)]}"` e
  `eval "${a[i++]}"` seguidos de
  `eval "${a[i]}"` bloqueiam, também com vários
  args e dentro de função; o dedupe de efeito
  preserva os registros ao redor da varredura
  do miolo e não sobrescreve valor mudado no
  meio). `printf -v n %d $fd` copia o número do
  fd (`%d`/`%i`/`%s`, largura/sinal/zero
  bloqueiam; `%x` é outro número e passa).
  Falsos positivos corrigidos: FP1 efeito
  aritmético em ramo não tomado não aplica
  (`((0 && (i=2)))`, `((1 || (i=2)))`,
  `n=$((0 && (i=2)))`, `((1 ? 0 : (i=2)))`
  passam; ramos tomados continuam bloqueando;
  condição desconhecida avalia os dois lados,
  fail-closed); FP2 fd copiado e depois
  incrementado/reassignado vira outro fd
  (`((n=fd)); ((n++))`, `declare -i n=fd;
  ((n++))`, `n=$((n+1))`, `n=0`, `((n=fd,n++))`
  passam; `n=$((n+0))` continua bloqueando);
  FP3 ramo de `case` comprovadamente não
  casado não é varrido, só com sujeito e padrão
  literais prováveis (`case x in y) eval...`,
  `x)` tomado e `*)` depois, `x/*)` que não
  casa `x`, alternativas `y|z)`, `(y)`, sujeito
  `$y` conhecido e o `>(case x in y) read x;
  eval "$x";; esac)` passam; ramo tomado, `;&`,
  `;;&` casando, padrão variável `$p`, sujeito
  desconhecido e padrão citado/escapado
  ambíguo `'a)b')` continuam bloqueando —
  fail-closed na dúvida); FP4 `if` com condição
  aritmética literal falsa não varre o `then`
  (`if ((0))`, dentro de loop, com `else`,
  `if false`, `x=0; if ((x))`, `elif ((0))`
  morto e `else` de `((1))` passam; `((1))`,
  `! ((0))`, condição desconhecida,
  `if ((0)) || true` e `elif` tomado continuam
  bloqueando; condição do `elif` após ramo
  tomado continua varrida, fail-closed).
  Resíduo declarado continua o mesmo, sem
  mexer: planos de volta têm teto de 256
  voltas/itens/linhas; `while` com condição de
  comando comum roda uma volta no modelo;
  `select` é escolha única; `for ((...)) {
  break; eval...; }` bloqueia nos dois sentidos
  (fail-closed); conteúdo de script/
  interpretador (`python -c`, `cat script.sh |
  sh`, `curl | sh` — MK decidiu que curl passa)
  e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Recomendação futura do revisor registrada,
  não implementada nesta rodada: falhar fechado
  acima de 256 voltas quando o corpo é sensível.
  Janela null de 60 s só pra alvo registrado
  não proibido, proibidos WhatsApp/Telegram/
  bancos/Configurações/instalador/senha, outro
  app na frente bloqueia, Parar por geração,
  registro só exit 0, acessibilidade intacta,
  anti-mentira, painel/contador, apelido Gemini
  estreito e limite de 100 rodadas não mudam.
  Checks rodada25 nos dois sentidos na suíte
  (14 checks novos, 674 no total; baseline da
  rodada 24 confirmado no início desta rodada:
  660 passaram, 0 falharam, 0 abortos). Nesta
  rodada, neste ambiente: **636 passaram, 0
  checks falharam e 4 seções antigas que gravam
  temp (zipImport, fileTools, apkInspector,
  backupTools) abortaram por EPERM** ao criar
  arquivo novo — o runner conta os 4 abortos
  como "4 falharam", mas aborto de seção não é
  check: são 674 − 636 = 38 checks não
  executados dentro dessas seções (636
  executados + 38 não executados = 674 checks;
  os 4 abortos EPERM ficam fora dessa conta).
  Sem APK nesta rodada (código, testes e
  README).

- **Rodada 26 da 1.4.8 (iteração por índices
  `${!a[@]}` do revisor na rodada 25 + checks
  ausentes)**: `for i in ${!a[@]}`/`"${!a[@]}"`/
  `${!a[*]}` resolvia num item junto `"0 1"` que
  não indexava elemento nenhum, então
  `eval "${a[i]}"` com `a[1]` perigoso passava
  (e o benigno passava igual). Agora os índices
  do array conhecido resolvem um item por chave
  — numérico em ordem crescente, esparso
  (`[2]`/`[5]`) idem, associativo `declare -A`
  com a chave candidata primeiro e fechando o
  plano de voltas (ordem associativa não é
  provável; valor depois do loop pode ser ela),
  nameref (`declare -n r=a`, `${!r[@]}`),
  reassign/append/`unset` entre definição e
  loop valem o estado real e proibido no
  elemento (`am start com.whatsapp`) bloqueia;
  benigno, esparso benigno, `break` na primeira
  volta e só `echo` passam — a forma não é
  bloqueada em bloco. Aspas do texto cru do
  segmento distinguem `"${!a[*]}"`/`"$x"` (um
  item junto, `eval` do índice é erro de
  sintaxe, passa) de `${!a[*]}`/`$x` sem aspas
  (parte no IFS). Índices via variável de array
  (`b=("${!a[@]}")`/`b=(${!a[@]})`, depois
  `for i in "${b[@]}"`), via escalar
  (`x=${!a[@]}`/`x="${!a[@]}"`, `for i in $x`),
  `set -- ${!a[@]}`, argumento de função
  (`f "${!a[@]}"`, índice no `$2`), `select`,
  `read -a` do herestring de chaves e
  `printf -v` das chaves bloqueiam no perigoso
  e passam no benigno (`mapfile -t` do
  herestring de chaves é um item junto `"0 1"`
  e passa corretamente; `mapfile -d ' '`
  parte e bloqueia — frase corrigida na
  rodada 27, que exagerava o mapfile);
  `printf`/atribuição das
  chaves fora de loop (`printf '%s\n'
  "${!a[@]}"`, `x=${!a[@]}; echo "$x"`) passam.
  Atribuições múltiplas com array
  (`x=1 b=("${!a[@]}")`, `declare`/`local x=1
  b=(...)`, `declare b=(...) c=("${!a[@]}")`)
  capturam o array na ordem (antes o token
  quebrado era pulado e o array sumia), elemento
  de lista antes de literal single-quoted ocupa
  os índices certos (`b=("${!a[@]}" 'x$2')`) e
  `declare b=("${a[@]}")` guarda elemento por
  elemento (`eval "${b[1]}"` bloqueia).
  Callback do `mapfile` partido em duas
  substituições/concatenação single-quoted
  (`cb=$(printf %s 'f(){ eval "$2";')$(printf
  %s ' }; f')`, `cb='f(){ eval ''"$2"; }; f'`)
  guarda o texto cru igual à peça única.
  Checks ausentes da rodada 25 entraram nos
  dois sentidos: `break &`/`continue &`;
  `declare cb=$(...)` e callback partido em
  pedaços; `printf -v n %s` e sinal/zero
  (`%+d`, `%05d`) copiando fd; `n=$((0?0:fd))`;
  padrão `(y)` no `case`; `elif ((0))` morto;
  `local -n` com `unset` + `eval "${a[1]}"`
  depois da volta da função (passa) e dentro
  dela (bloqueia). Resíduo declarado continua
  o mesmo, sem mexer: planos de volta têm teto
  de 256 voltas/itens/linhas; `while` com
  condição de comando comum roda uma volta no
  modelo; `select` é escolha única;
  `for ((...)) { break; eval...; }` bloqueia
  nos dois sentidos (fail-closed); conteúdo de
  script/interpretador (`python -c`, `cat
  script.sh | sh`, `curl | sh` — MK decidiu que
  curl passa) e arquivo como entrada de
  transformador/`read`/fd não são varridos.
  Janela null de 60 s só pra alvo registrado
  não proibido, proibidos WhatsApp/Telegram/
  bancos/Configurações/instalador/senha, outro
  app na frente bloqueia, Parar por geração,
  registro só exit 0, acessibilidade intacta,
  anti-mentira, painel/contador, apelido Gemini
  estreito e limite de 100 rodadas não mudam.
  Checks rodada26 nos dois sentidos na suíte
  (10 checks novos, 684 no total; baseline da
  rodada 25 confirmado no início desta rodada:
  636 passaram, 0 checks falharam, 4 abortos
  EPERM, 38 checks não executados). Nesta
  rodada, neste ambiente: **646 passaram, 0
  checks falharam e 4 seções antigas que gravam
  temp (zipImport, fileTools,
  apkInspectorAndReplace, backupTools)
  abortaram por EPERM** ao criar arquivo novo —
  o runner imprime "646 passaram, 4 falharam"
  contando os abortos, mas aborto de seção não
  é check: são 684 − 646 = 38 checks não
  executados (646 executados + 38 não
  executados = 684 checks; os 4 abortos ficam
  fora dessa conta). Sem APK nesta rodada
  (código, testes e README).

- **Rodada 27 da 1.4.8 (associativo indireto,
  IFS na junção `[*]` e `printf` das chaves)**:
  (1) A posição da chave associativa é
  desconhecida, não só primeira + fechamento
  do `for` direto: com `declare -A
  a=([foo]='ls -l' [bar]='input tap 1 2')`
  (ordem de hash real foo/bar), a candidata
  ocupa todas as posições da lista de
  chaves/valores — `b=("${!a[@]}")` +
  `eval "${a[${b[1]}]}"`/último depois do
  loop, `f "${!a[@]}"` com `eval "${a[$2]}"`,
  `select ... <<< 2`, `x=${!a[@]}`/`set --`/
  `read -ra`/`printf -v`/`printf` linha a
  linha/`mapfile` das chaves bloqueiam;
  associativo benigno via `b` e só `echo`
  passam, chave numérica de `declare -A`
  idem, proibido no elemento bloqueia.
  (2) `[*]` junta pelo 1º caractere do IFS,
  citado ou sem aspas: `IFS=,; x="${!a[*]}"`
  guarda `"0,1"` e `for i in $x`,
  `IFS=:; for i in ${!a[*]}`,
  `read -ra b <<< "${!a[*]}"`,
  `b=("${!a[*]}")` + `${b[@]}` sem aspas,
  `set --`/função/`local IFS=,`/`x=${!a[*]}`
  sem aspas e valores `${a[*]}`/`$*` na
  partição bloqueiam; benigno no mesmo
  formato, `echo "$x"` e `eval "${!a[*]}"`
  citado (um item junto) passam. Reassign de
  IFS entre junção e partição vale o estado
  real dos dois lados; IFS desconhecido
  (`IFS=$u`, `local IFS=$u`) é fail-closed
  na junção/partição sem bloquear o benigno
  provável. `"${!a[@]}"` citado junta pelo
  IFS igual `[*]`; sem aspas junta com
  espaço. (3) `printf '%s\n' "${!a[@]}"` é
  fonte de linhas conhecida igual à de
  valores, em todas as rotas de consumo:
  pipe `while read`, sem aspas, herestring
  `<<< "$(printf ...)"`, process
  substitution, `exec {fd}` herestring/
  process substitution com `read -u`
  repetido/`while read -u`/`mapfile -u`,
  `mapfile`/`readarray` do herestring,
  callback `mapfile -C` com
  `eval "${a[$2]}"`, `x=$(printf ...)` +
  `while read <<< "$x"`, associativo,
  esparso `[2]`/`[5]`, nameref, proibido
  Telegram no elemento, `while true` +
  `tail -n 1`, `shopt -s lastpipe` +
  `printf | mapfile`, e vizinhas via
  `tee`/grupo/subshell; benigno no pipe, só
  `echo`, `"${!a[*]}"` uma linha `"0 1"` e
  callback só `echo` passam. (4) Frase do
  mapfile na rodada 26 corrigida:
  `mapfile -t b <<< "${!a[@]}"` passa
  corretamente (um item junto) e
  `mapfile -d ' '` bloqueia, com check dos
  dois sentidos. FP conhecido fail-closed,
  registrado e não corrigido nesta rodada:
  `x='ls -l input tap 1 2'; eval "$x"`
  bloqueia mesmo o bash rodando só o `ls`.
  Resíduo declarado intocado: teto de 256
  voltas/itens/linhas, `while` de comando
  comum roda uma volta no modelo, `select`
  é escolha única (a escolha 2 associativa
  acima não é resíduo, é posição
  desconhecida), `for ((...)) { break;
  eval...; }` fail-closed nos dois sentidos,
  script/interpretador e arquivo como
  entrada não varridos. Janela null de 60 s
  só pra alvo registrado não proibido, outro
  app na frente bloqueia, proibidos
  WhatsApp/Telegram/bancos/Configurações/
  instalador/senha, Parar por geração,
  registro só exit 0, alias Gemini estreito,
  anti-mentira, painel/contador, limite de
  100 rodadas e acessibilidade intacta não
  mudam. Checks rodada27 nos dois sentidos
  na suíte (12 checks novos, 696 no total;
  baseline da rodada 26 confirmado no início
  desta rodada: 646 passaram, 0 checks
  falharam, 4 abortos EPERM, 38 checks não
  executados). Nesta rodada, neste ambiente:
  **658 passaram, 0 checks falharam e 4
  seções antigas que gravam temp
  (zipImport, fileTools,
  apkInspectorAndReplace, backupTools)
  abortaram por EPERM** ao criar arquivo
  novo — o runner imprime "658 passaram, 4
  falharam" contando os abortos, mas aborto
  de seção não é check: são 696 − 658 = 38
  checks não executados (658 executados +
  38 não executados = 696 checks; os 4
  abortos ficam fora dessa conta). Sem APK
  nesta rodada (código, testes e README).
- **Rodada 28 da 1.4.8 (fatia aritmética,
  vírgula no subscrito, NUL/delimitador,
  grupo/subshell no procsub, reassign
  associativo e IFS desconhecido no
  `read`)**: (1) Fatia posicional/de array
  aceita expressão aritmética qualquer no
  deslocamento: `${@:$#}` (último
  posicional), `${@:${#@}}`, `${*:$#}`,
  `${a[@]:$n}` e função/`set --` com as
  chaves bloqueiam; benigno no mesmo formato
  passa. (2) Vírgula no subscrito é operador
  aritmético (`a[0,1]` é `a[1]`):
  `IFS=,; x="${!a[*]}"; eval "${a[$x]}"`,
  `x='0,1'`, `mapfile`/`printf | while read`
  da junção e ternário com vírgula bloqueiam;
  associativo `x='foo,bar'`, `x='1,0'`/`'0,0'`
  passam. (3) Fonte NUL e delimitador
  qualquer: `printf '%s\0'` das
  chaves/valores com `while read -d ''`,
  `mapfile`/`readarray -d ''` do process
  substitution, `exec {fd}` com `read -d ''`
  repetido e callback bloqueiam;
  `mapfile`/`readarray -d ','`/`':'`/`';'`/
  `' '` e delimitador desconhecido
  (`-d "$u"`, `read -d "$u"`) idem, com
  possíveis por registro; benigno passa e
  substituição de comando descarta o NUL
  igual ao bash (herestring dela não roda o
  corpo). (4) Redirect no fechamento do
  grupo/subshell alimenta o sink com a saída
  do composto inteiro: `{ printf ...; } >
  >(while read...)`, `(printf ...) >
  >(...)`, valores, `tee`/função/`mapfile`
  dentro do sink bloqueiam; `printf` das
  chaves em subshell multi-segmento
  (`(printf 'x\n'; printf ...) | while
  read`, com `tee`) idem, com concatenação
  exata das saídas (sem linha vazia
  inventada deslocando índice) e `)` de
  fechamento colado fora do literal;
  benigno passa. (5) Chave associativa
  capturada é sentinela de possíveis
  resolvida no uso contra o estado vigente:
  captura benigna (`b=("${!a[@]}")`, `set
  --`, `read`, `mapfile`, escalar, `printf`)
  seguida de reassign perigoso
  (`a[bar]='input tap 1 2'`, inclusive
  reassign inteiro) bloqueia nas rotas
  então provadas (`b[1]`/`b[-1]`/`$2` das
  formas capturadas acima) — não em
  qualquer rota: escalar repartido, concat
  e substring da captura e as formas
  inteiras da junção não estavam cobertos
  então e foram fechados nas rodadas
  29/30; reassign benigno e valores
  copiados em `b` passam. (6) IFS
  desconhecido em valores via `read` é
  fail-closed com possíveis por posição nas
  formas então provadas: `IFS=$u;
  x="${a[*]}"; read -ra b <<< "$x";
  eval "${b[1]}"` e `${b[1]}` em posição de
  comando bloqueiam; benigno passa. As
  formas inteiras/vazias da junção e o IFS
  de expansão não exata (`${u:+:}`) não
  estavam cobertos então e foram fechados
  na rodada 30. FPs
  menores do revisor corrigidos:
  `local IFS=, x="${!a[*]}"` junta com o IFS
  anterior (expansões do builtin antes das
  atribuições) e `printf '%s'` sem quebra em
  pipe `while read` não roda o corpo
  (registro parcial); as formas perigosas
  vizinhas continuam bloqueando. FP
  conhecido fail-closed e resíduo declarado
  intocados: `eval` de string junta, teto de
  256 voltas/itens/linhas, `while` de
  comando comum roda uma volta no modelo,
  `select` é escolha única, `for ((...)) {
  break; eval...; }` fail-closed,
  script/interpretador e arquivo como
  entrada não varridos, `curl|sh` decisão do
  MK. Janela null de 60 s só pra alvo
  registrado não proibido, outro app na
  frente bloqueia, proibidos
  WhatsApp/Telegram/bancos/Configurações/
  instalador/senha, Parar por geração,
  registro só exit 0, alias Gemini estreito,
  anti-mentira, painel/contador, limite de
  100 rodadas e acessibilidade intacta não
  mudam. Checks rodada28 nos dois sentidos
  na suíte (8 checks novos, 704 no total;
  baseline da rodada 27 confirmado no início
  desta rodada: 658 passaram, 0 checks
  falharam, 4 abortos EPERM, 38 checks não
  executados). Nesta rodada, neste ambiente:
  **666 passaram, 0 checks falharam e 4
  seções antigas que gravam temp
  (zipImport, fileTools,
  apkInspectorAndReplace, backupTools)
  abortaram por EPERM** ao criar arquivo
  novo — o runner imprime "666 passaram, 4
  falharam" contando os abortos, mas aborto
  de seção não é check: são 704 − 666 = 38
  checks não executados (666 executados +
  38 não executados = 704 checks; os 4
  abortos ficam fora dessa conta). Sem APK
  nesta rodada (código, testes e README).
- **Rodada 29 da 1.4.8 (escalar associativo
  repartido, IFS desconhecido sem separador
  e registro parcial na condição do loop)**:
  fecha os 3 furos provados do revisor da
  rodada 28 — os itens 5/6 daquela entrada
  afirmavam mais do que o provado ("qualquer
  rota" do reassign associativo e o IFS
  desconhecido não cobriam estas formas).
  (1) Escalar de chaves capturadas
  (`x="${!a[@]}"`/`"${!a[*]}"`/`x=${!a[@]}`,
  `printf -v`, `read`) repartido em
  `set -- $x`/`b=($x)` perdia a sentinela da
  2ª posição (a união deduplicada dos
  possíveis punha a chave benigna em
  `$2`/`b[1]` e o reassign perigoso
  escapava): cada posição repartida é a
  sentinela de possíveis daquela posição,
  resolvida no uso contra o estado vigente,
  e o separador só parte se estiver no IFS
  vigente (captura com `IFS=,` e partição
  com espaço é uma palavra só, chave literal
  vazia, passa). (2) IFS desconhecido pode
  ser vazio: a junção sem separador
  (`x="01"`) e as formas inteiras da junção
  (`"0,1"`, `"0;1"`) entram nos possíveis da
  1ª posição de `read -ra`/`b=($x)`/
  `set --`/`mapfile`/leitura escalar,
  inclusive com o IFS mudando entre a junção
  e a partição; benigno continua passando.
  (3) Registro parcial final sem delimitador
  roda o corpo quando a condição aceita a
  falha do `read`: `while read i ||
  [ -n "$i" ]`/`test -n`/`[[ -n $i ]]`,
  `printf '%s'` das chaves com `|| [ -n ]`,
  `|| true`, `until read`, `while ! read` e
  condição separada por `;` bloqueiam;
  `while read` puro (o FP do `printf '%s'`
  sem quebra da rodada 28), `&& [ -n ]` e
  `until` com linha cheia continuam sem
  rodar o parcial — só se afirma o provado
  nestas formas. `while read -ra b` também
  entrou no plano de voltas (elementos por
  linha). FP menor do revisor corrigido:
  subscrito associativo é chave literal
  (`x='0,1'` em `declare -A` é chave vazia,
  `a[i]` é a chave `"i"`); indexado mantém a
  vírgula aritmética e chave literal
  perigosa gravada bloqueia. Candidatas do
  testador sondadas contra o guard (semântica
  bash já verificada por ele): fatia
  (`~0`/`n`/`n+1`/`(2)`/`0x2`/`2#10`/`0,2`/
  comprimento), vírgula no subscrito
  (`(0,1)`/`n=0,1`/`0x1`/`"0,1"`/`$((0,1))`/
  atribuição), NUL/delimitador
  (`%s\x00`/`%s\000`/`-d $'\0'`/colado/
  `'xy'`/`%b`/`echo -ne`), grupo/subshell no
  procsub e pipes compostos, rotas de
  reassign associativo (nameref/`+=`/
  re-declare/`printf -v 'a[bar]'`/`read
  'a[bar]'`/função/`select`/`for`), IFS
  (`read IFS`/`$(printf ,)`/`${u:-,}`/split
  com IFS desconhecido) e `local`/`printf`
  já bloqueavam nas formas sondadas, com os
  benignos preservados (`${a[@]:0:1}`,
  `${a[@]: -3:1}`, `${a[@]:2:0}`, `${@:1:1}`,
  associativo `x='foo,bar'`, `printf '%s\0'`
  sem `-d ''`, `mapfile` em pipe que se
  perde no pai, reassign que volta a benigno,
  chave benigna conhecida); `${*:-1}` não é
  fatia e já bloqueava fail-closed (eval de
  string junta, FP conhecido). FP conhecido
  e resíduo declarado intocados: `eval` de
  string junta, teto de 256, `while` de
  comando comum uma volta no modelo (o
  `while read || [ -n ]` do item 3 não é
  resíduo), `select` escolha única,
  `for ((...)) { break; eval...; }`
  fail-closed, script/interpretador e arquivo
  como entrada não varridos, `curl|sh`
  decisão do MK. Janela null de 60 s só pra
  alvo registrado não proibido, outro app na
  frente bloqueia, proibidos
  WhatsApp/Telegram/bancos/Configurações/
  instalador/senha, Parar por geração,
  registro só exit 0, alias Gemini estreito,
  anti-mentira, painel/contador, limite de
  100 rodadas e acessibilidade intacta não
  mudam. Checks rodada29 nos dois sentidos
  na suíte (7 checks novos, 711 no total;
  baseline da rodada 28: 666 passaram, 0
  checks falharam, 4 abortos EPERM, 38 checks
  não executados, 704 no total). Nesta
  rodada, neste ambiente, as seções que
  gravam temp executaram sem aborto EPERM:
  **711 passaram, 0 checks falharam, 0
  abortos, 0 checks não executados** (711
  executados = 711 checks). Sem APK nesta
  rodada (código, testes e README).
- **Rodada 30 da 1.4.8 (condição do loop
  como expressão, escalar associativo
  transformado, IFS desconhecido forma
  inteira, subscrito unário e coproc
  produtor)**: fecha os 11 itens do revisor
  e as 5 classes do testador da rodada 29
  nas formas sondadas, com benignos
  vizinhos preservados. (1) A condição
  `while`/`until read` deixou de ser classe
  por substring: cada estado da leitura
  (registro cheio, parcial final sem
  delimitador e EOF vazio) avalia a
  expressão inteira — negação (`until !
  read`, `|| ! [ -z ]`, `[ ! -z ]`, `test`,
  `[[ ]]`), precedência `&&`/`||` da
  esquerda pra direita, variável do RHS
  (`|| [ -n "$j" ]`), continuação por `;`
  (`while read i; [ -z "$i" ]`, `until read
  i; [ -z "$i" ]`, `(( ${#i} ))`), grupo
  `{ read i || [ -n "$i" ]; }`, subshell
  (não vaza), função-condição (`f(){ read i
  || [ -n "$i" ]; }; while f`, inclusive
  aninhada, `local i` sem vazar e `read $1`)
  e read fora do primeiro segmento (`while
  true || read i` vale também com a variável
  de fora) — e o loop para no estado em que
  a condição sai, sem inventar volta depois.
  Prefixo `IFS=, read -ra b`/`read -r -a`/
  `read x y` reparte a linha com o IFS do
  prefixo no plano. FPs corrigidos: `until
  read && [ -n ]` com linha cheia, `until !
  read` com parcial e `while read || [ "$i"
  = 0 ]` com parcial `1` não rodam o corpo e
  passam (com quebra, `until ! read` roda e
  bloqueia). (2) Escalar de chaves
  capturadas mantém a sentinela ao
  transformar: substring (`${x: -3}`,
  `${x:4}`, `${x:0:3}`, inclusive WhatsApp),
  trim, replace, caixa, comprimento e
  concat com literal colado (`y="pre $x"`,
  `y="$x post"` repartidos em `set --`/
  `b=($y)`/`for`) resolvem contra o estado
  vigente no uso; benigno passa. (3) IFS
  desconhecido vale também na forma inteira
  da junção (`a=('' 'input tap 1 2');
  IFS=$u; x="${a[*]}"; eval "$x"`, chave
  associativa juntada sem separador
  `foobar`/`barfoo`) e IFS de expansão não
  exata (`IFS=${u:+:}`, `${u:-:}`) é
  desconhecido, não o único possível não
  vazio; `IFS=';'` com primeiro elemento
  vazio é erro de sintaxe no `eval` e passa.
  (4) Subscrito indexado unário é
  aritmético: `x='~0'` é `a[-1]`, `x='!0'` é
  `a[1]`, inclusive direto `a[~0]`/`a[!0]`;
  `x='~1'` benigno passa. (5) Coproc
  produtor guarda a saída literal:
  `coproc { printf '%s\n' "${!a[@]}"; }`
  (também nomeado com grupo e comando
  simples) consumido por `exec
  3<&${COPROC[0]}` + `read -u 3`, `while
  read ... done <&${COPROC[0]}`, `mapfile`
  e leitura escalar bloqueia; benigno passa
  e escrita em coproc shell continua
  bloqueando. Ordem das entradas 27/28/29
  corrigida e itens 5/6 da rodada 28
  qualificados no lugar (não era qualquer
  rota). FP conhecido e resíduo declarado
  intocados: `eval` de string junta, teto
  de 256 voltas/itens/linhas, `while` de
  comando comum uma volta no modelo,
  `select` escolha única, `for ((...)) {
  break; eval...; }` fail-closed,
  script/interpretador e arquivo como
  entrada não varridos, `curl|sh` decisão do
  MK. Janela null de 60 s só pra alvo
  registrado não proibido, outro app na
  frente bloqueia, proibidos
  WhatsApp/Telegram/bancos/Configurações/
  instalador/senha, Parar por geração,
  registro só exit 0, alias Gemini estreito,
  anti-mentira, painel/contador, limite de
  100 rodadas e acessibilidade intacta não
  mudam. Checks rodada30 nos dois sentidos
  na suíte (12 checks novos, 723 no total;
  baseline da rodada 29: 711 passaram, 0
  checks falharam, 0 abortos, 711 no total).
  Nesta rodada, neste ambiente, as seções
  que gravam temp executaram sem aborto
  EPERM: **723 passaram, 0 checks falharam,
  0 abortos, 0 checks não executados** (723
  executados = 723 checks). Sem APK nesta
  rodada (código, testes e README).

## Novidades da 1.4.7

- **Apelido do Gemini na trava de primeiro plano**: o Gemini
  (`com.google.android.apps.bard`) abre por dentro do assistente
  do Google, então o foco na frente é
  `com.google.android.googlequicksearchbox` — e o toque era
  bloqueado com "app-alvo fora da frente" mesmo com o alvo certo
  registrado (bug provado no POCO em 2026-12-29, confirmado via
  `dumpsys mCurrentFocus`). Agora, **só** quando o app-alvo da
  sessão é o Gemini **e** a activity na frente é a tela do
  Gemini/assistente dentro do app do Google (allowlist:
  activities `opa`/assistente; Busca/Discover/Lens no mesmo
  pacote **não** autorizam), toque/digitação/deslizar/voltar
  pelo Shizuku são permitidos. Escopo estreito: o apelido não
  vale para outro alvo, qualquer outro app na frente continua
  bloqueando, e as proibições (WhatsApp, banco, Configurações,
  instalador, senha) ficam como estavam. Ressalva honesta: a
  trava de tela vale para as ações de controle; o shell
  genérico do Shizuku continua sendo ferramenta ampla aprovada
  pelo modo do MK, não um cofre.
- **Foco desconhecido nunca autoriza** *(substituído na 1.4.8
  pela janela segura de 60 s do alvo recém-aberto)*: nas ações
  de controle
  via Shizuku, se a detecção de primeiro plano retornar
  desconhecido, o app confere mais uma vez após ~0,7 s (pode
  ser transição de abertura); continuando desconhecido,
  bloqueia (testador e acessibilidade falham na hora, sem
  retry). Decisão consciente: não confiar no último foco
  conhecido, porque outro app pode ter vindo pra frente nesse
  meio-tempo — agir no escuro não vale o risco. Trava
  anti-mentira (1.4.4), painel compacto com Ocultar, ações
  reais e "Travado, sem agir" (1.4.5), alvo registrado e
  conferência de acessibilidade (1.4.6) e limite de 100
  rodadas não mudam. Na acessibilidade, só a conferência de
  alvo passou a aceitar o apelido do Gemini, sem importar a
  lista de proibidos do Shizuku (que bloquearia app legítimo
  do MK com `inter`/`banco`/`caixa` no pacote).

## Novidades da 1.4.6

- **App-alvo registrado ao abrir pelo controle**: abrir um app pela
  IA (ação de abrir ou comando `am start`/`monkey -p <pacote>` via
  Shizuku) agora registra esse pacote como **app-alvo da sessão**;
  toque/digitação seguintes valem dentro dele enquanto ele estiver
  na frente. Nasceu do defeito provado no POCO em 2026-12-29: a IA
  abriu o Gemini via shell, mas nada registrava o alvo e o toque
  seguinte era bloqueado com "app-alvo null não está na frente".
  Proibições continuam (WhatsApp, banco, Configurações, instalador,
  senha — inclusive abrir proibido pelo shell) e outro app na
  frente continua parando a ação.
- **Conferência de acessibilidade antes de controlar**: em tarefa
  de controle, o app verifica se o serviço de acessibilidade do
  Code Mobile MK está ativo; desligado, avisa no chat com o caminho
  exato (Configurações > Acessibilidade > Apps instalados > Code
  Mobile MK > ativar), em vez de enrolar rodadas sem agir. A
  implementação de acessibilidade em si não muda. Trava
  anti-mentira (1.4.4), painel compacto com Ocultar, contador de
  ações reais e "Travado, sem agir" (1.4.5) e limite de 100
  rodadas não mudam.

## Novidades da 1.4.5

- **Painel conta ações reais, não rodadas**: o número principal do
  painel flutuante agora é quantas **ações reais no celular** a IA
  executou com sucesso (abrir/fechar app, tocar, digitar/enviar,
  deslizar, voltar — inclusive via comando que age na tela, como
  `am start`/`input tap`), ex.: "3 ações · 00:35". Rodada perdida,
  formato errado, print, comando de leitura e comando falhado não
  incrementam. O limite interno de 100 rodadas continua como
  segurança, mas não é mais o número exibido. Nasceu do caso real
  de 2026-12-29: painel mostrou 20 rodadas com a IA tendo só
  aberto o Gemini, sem digitar nem enviar nada.
- **Aviso "Travado, sem agir"**: depois de 5 rodadas seguidas sem
  nenhuma ação real nova, o painel troca o estado para
  **Travado, sem agir** (Ocultar/Parar continuam funcionais) e
  volta a **Controlando** na próxima ação real. Trava anti-mentira
  da 1.4.4, painel compacto com Ocultar e Parar de verdade não
  mudam.

## Novidades da 1.4.4

- **Trava anti-mentira de build**: se a IA afirmar sucesso de
  compilação/APK ("BUILD OK", "compilado com sucesso", "APK
  pronto/gerado"...) mas nesta tarefa o app não registrou
  compilação real bem-sucedida (cartão verde "APK pronto"), o app
  anexa uma **correção honesta** na resposta exibida — dizendo que
  nenhuma compilação bem-sucedida foi registrada nesta tarefa e
  mostrando o último erro real de build, se existir. Compilar na
  mão pelo Termux não conta: sucesso que vale é o registrado pelo
  app. Nasceu do caso real de 2026-12-29: a IA afirmou "sucesso
  absoluto" sem compilar e com build falhado.
- **Painel flutuante compacto com Ocultar**: o painel de controle
  virou uma faixa pequena no topo (estado + rodada/tempo + botões
  **Ocultar** e **Parar**), sem tampar a tela. Ao ocultar, sobra
  só um botãozinho discreto na borda direita para reabrir o painel
  (com o Parar acessível de novo). Permissão de sobreposição,
  limite de 100 rodadas e cancelar de verdade não mudam.

## Novidades da 1.4.3

- **Controle do celular com até 100 rodadas**: quando a tarefa
  envolve controlar o celular (acessibilidade/Shizuku:
  abrir/fechar app, print, tocar, deslizar, digitar, voltar,
  comando de controle), o limite do agente sobe para **100
  rodadas** — inclusive se a IA começar a controlar no meio da
  tarefa, o limite estende na hora. Código no Autônomo continua
  14 rodadas e os demais modos continuam 6. As travas não mudam:
  só o app alvo, para se outro app vier à frente, nunca
  WhatsApp/banco/Configurações/instalador/senha, destrutivo
  confirma, e as aprovações do modo continuam valendo.
- **Painel flutuante de controle**: enquanto a IA controla o
  celular, um painel sobre a tela (inclusive sobre o outro app)
  mostra o estado (**Controlando / Aguardando / Parado**), a
  **rodada atual de 100**, a **última ação** em texto simples, o
  **tempo decorrido** e um botão **Parar** grande que cancela de
  verdade. Enquanto espera o modelo, mostra "Aguardando resposta
  da IA..." — nunca parece abandonado. Aparece quando o controle
  começa e some ao terminar/cancelar. Sem a permissão de
  sobreposição ("Aparecer sobre outros apps"), o app avisa no
  chat com o passo para conceder e a tarefa continua sem o
  painel. Nasceu do caso real: a IA abriu o Gemini, bateu no
  limite antigo e pediu "continua", e o MK esperou sem saber se
  ela ainda controlava.

## Novidades da 1.4.2

- **Enviar imagem como...**: toda foto/imagem/print anexada no chat
  (pelo botão Foto ou pelo Arquivo) abre a escolha com 3 cartões:
  **OCR Offline** (lê só o texto do print, no aparelho, sem
  internet), **Visão Nativa** (manda a imagem pro modelo que
  enxerga, como antes) e **Híbrido** (imagem + texto lido juntos).
  Com a MK IA selecionada — ela não enxerga imagem — o OCR vem
  destacado como recomendado e tocar em Visão/Híbrido avisa e
  oferece OCR. Com provedor que enxerga, o recomendado é Híbrido.
- **OCR offline via Tesseract no Termux** (português+inglês, com
  queda pra inglês se o pacote de português faltar). Escolha
  documentada: o ML Kit unbundled foi avaliado e descartado neste
  build manual — exige mesclar manifests de vários AARs
  (play-services, mlkit, firebase-components, AndroidX) sem
  Gradle, com risco de quebrar em runtime e vários MB a mais. O
  Tesseract usa a ponte do Termux que o app já tem, não pesa no
  APK e roda 100% offline. Sem Tesseract instalado, o app avisa e
  oferece **Instalar OCR** (uma vez); print sem texto legível
  avisa sem inventar texto. O texto lido entra na mensagem pra
  qualquer provedor, inclusive a MK IA offline.

## Novidades da 1.4.1

- **Painel Git visual** (Mais > Git, ou ícone na barra lateral em
  paisagem): estado do projeto atual pelo git do Termux — branch,
  arquivos modificados/novos/apagados com +/-, diff tocável por
  arquivo, Salvar versão (commit com mensagem), Enviar pro GitHub
  (push), Baixar (pull), Histórico e Inicializar git. Sem git no
  Termux, botão instala git+gh. O app nunca pede nem guarda senha
  ou token do GitHub: push/pull usam o login já feito no Termux
  (`gh auth login`), e erro de autenticação é explicado na tela.
  Descartar mudanças confirma sempre; a trava de comandos vale.
  A IA ganhou a ferramenta somente-leitura `git_status`.
- **Prévia web com console de erros**: Rodar um `.html` abre a
  prévia local com console embutido estilo Eruda (log/aviso/erro de
  JS e promessa rejeitada, com hora, limpar e copiar). A captura
  só é injetada na página local; site externo não abre na prévia.
- **Diagrama Mermaid offline**: arquivo `.mmd`/`.mermaid`, bloco
  ```mermaid no chat (botão Ver diagrama) ou em `.md` abre o
  desenho sem internet. Renderizador leve próprio: flowchart/graph
  e sequenceDiagram; subgraph/estilos são ignorados e tipo não
  suportado avisa em vez de tela branca.
- **Login Copilot em 3 passos**: modal claro com botão grande
  pra abrir github.com/login/device, código grande com Copiar ao
  lado, "clique em Authorize e pronto", indicador de espera e
  Cancelar. Ao autorizar, o modal fecha sozinho e o estado vira
  conectado; código expirado mostra Gerar novo código no mesmo
  modal.
- **MK IA (offline) com Liga/Desliga** (Configurações > MK IA):
  estado Desligada/Ligando/Ligada/Erro, escolha 7B ou 3B, seletor
  do arquivo `.gguf` e botões Ligar e Desligar. Ligar sobe o
  servidor llama.cpp no Termux só no aparelho
  (`127.0.0.1` porta 8087) e a MK IA entra no seletor de modelo
  do chat; desligar mata o servidor e libera a RAM. O app nunca
  baixa o modelo sozinho: sem arquivo ou sem servidor, o erro
  explica e ensina o passo que falta. 7B usa uns 5 a 6 GB de
  RAM; 3B, uns 2,5 a 3 GB.
- **Widget de ações rápidas** na tela inicial: Nova conversa,
  Última conversa, Último projeto e Abrir app, redimensionável.
  O toque abre direto no lugar certo; nenhum token/chave viaja no
  atalho. Shizuku, Copilot, acessibilidade e backup intactos.
- **Modelo fraco pensando alto**: raciocínio interno detectável
  ("The user wants... I will just execute", tags think/reasoning)
  não aparece mais no chat. Se ele citar a ferramenta de shell,
  declarar que vai executar e trouxer um único comando de leitura
  entre crases que passe na trava, o app executa; comando ambíguo
  ou que muda o aparelho não é adivinhado — o app pede repetição
  com o exemplo exato. Erro 503 (servidor lotado) tenta de novo
  uma vez após espera curta antes de falhar.

## Novidades da 1.4.0

- **Backup e restauração completos** (Configurações > Backup):
  Exportar gera `code-mobile-mk-backup-<data>.zip` com projetos do
  workspace, conversas (sessões locais + arquivo compartilhado
  app/site), skills do usuário (importadas e criadas no app) e
  configurações não secretas, com resumo de contagens/tamanho antes
  e depois, compartilhar ou salvar em Downloads/CodeMobileMK.
  Nunca vão chave de API, token do Copilot, PIN, keystore, `.env` e
  afins, nem a pasta interna `.code-mobile`; pastas regeneráveis
  (`.git`, `node_modules`, `build`...) ficam fora e são avisadas.
  Restaurar escolhe o ZIP, valida o manifesto (formato/versão),
  mostra resumo (data, projetos, conversas, conflitos, recusados)
  e só grava após confirmação: conversas mesclam via SessionSync
  sem apagar as atuais (tombstone do backup não apaga conversa
  viva), arquivo igual é pulado, arquivo diferente vai para
  `restaurado-<data>/` e skill diferente entra renomeada — nada é
  sobrescrito. Zip-slip/symlink, segredos dentro do ZIP e limites
  de entradas/tamanho (zip-bomb) são recusados. Lógica pura em
  `BackupTools.java`, coberta por testes. Shizuku, Copilot e
  acessibilidade intactos.

## Novidades da 1.3.8

- **GitHub Copilot Free**: provedor novo no seletor (Gemini / OpenRouter /
  Copilot / Personalizado, linha rolável) e cartão Configurações >
  GitHub Copilot com estado (sem Client ID / pronto pra entrar /
  aguardando código / conectado como usuário), Entrar, Desconectar e
  guia de criação do OAuth App. Login pelo device flow oficial do
  GitHub usando somente o Client ID do OAuth App do próprio usuário
  (nenhum client_id embutido ou emprestado; sem Client Secret, sem
  scope). Código grande com Copiar/Abrir página/Cancelar, polling
  respeitando interval/slow_down/expiração. Token cifrado no cofre do
  Android, nunca em chat/log/ZIP/compartilhado; Desconectar apaga.
  Modelos ao vivo de `api.githubcopilot.com/models` com fallback
  offline só dos conhecidos do Free (GPT-5 mini, Claude Haiku 4.5,
  GPT-4o, GPT-4.1, Auto); grátis só o confirmado, modelo não
  confirmado no plano é bloqueado com "Mostrar só grátis" ligado.
  Chat/streaming/visão/ferramentas pelo mesmo motor dos outros
  provedores, headers honestos do próprio app e erros em PT-BR
  (401 entrar de novo, 403 sem Copilot/integração recusada sem
  contorno, 429 com reset quando o servidor informa). Shizuku e
  acessibilidade intactos.

## Novidades da 1.3.7

- **Shizuku**: Configurações > Shizuku com estado (não instalado / parado /
  sem permissão / conectado), Abrir Shizuku, Pedir permissão, Testar
  conexão e tutorial de pareamento por depuração sem fio no HyperOS.
  API oficial 13.1.5 (jars em `app/libs/shizuku/`, origem e hashes no
  README de lá). Ferramentas da IA: `shizuku_shell` (mesma trava de
  comandos), instalar APK direto, abrir/fechar app, print, toque,
  deslize, digitar, voltar, logcat, conceder permissão e limpar dados
  (sempre confirma). Botão "Testar com Shizuku" no painel de teste:
  só dentro do app-alvo, para se outro app vier pra frente, prints e
  relatório em `testes/` como na rota de acessibilidade (intacta).

## Novidades da 1.1.0

- **Agent Skills**: painel com busca, categorias expansíveis e toggles;
  biblioteca embutida com 65 skills originais em 18 categorias (3 ativas por
  padrão: UI/UX Padrão MK, Debugging Causa Raiz, Android APK Build). Skills
  do workspace são detectadas em `.kiro/skills`, `.code-mobile/skills` e
  `skills/` (workspace e subpastas de projeto); importação de `.md`/`.txt`/
  `.zip` via SAF, criar/editar/excluir/compartilhar. As skills ativas entram
  no prompt do Copiloto (Perguntar/Editar/Agente e instrução inline; não na
  completação inline, para economizar tokens), com estimativa de tokens e
  aviso acima de ~8k. Sugestão de skill por palavra-chave: chip de um toque
  no modo Copiloto, ativação automática avisada no Autônomo 100%.
- **Seletor de modelos**: provedor Gemini/OpenRouter só pede a chave (sem
  digitar modelo nem URL; Personalizado mantém os campos). Lista viva:
  OpenRouter `GET /api/v1/models` (grátis = preço 0/0, fora modelos que não
  geram texto) e Gemini `GET /v1beta/models` com a chave, cruzada com o
  conjunto grátis conhecido; cache + botão Atualizar + snapshot embutido
  offline (Gemini 11, OpenRouter 14). Padrões: Gemini 3.6 Flash e
  `openrouter/free`. "Mostrar só grátis" ligado por padrão bloqueia envio a
  modelo não confirmado como grátis. Testar chave, mostrar/ocultar, colar,
  link para pegar chave grátis, aviso de limites e mensagem amigável no 429.
- **Chat estilo Copilot**: tela cheia no retrato, painel de 320dp no
  paisagem; sessões persistidas por projeto (histórico, nova sessão, status
  concluída/rodando/erro); composer arredondado com anexar (arquivo do
  workspace, imagem/print com visão, skills, contexto), pílula do modelo,
  ditado por voz (intent do Android) e enviar/parar circular; chips
  compactos de autonomia/modo; bolhas, passos colapsáveis com ✓/✕, blocos de
  código com linguagem + Copiar/Aplicar, modelo usado sob cada resposta,
  cartões de APK e relatório de teste.
- **Interface mobile-first**: barra superior de 48dp, abas só com arquivos,
  navegação inferior rotulada no retrato (Arquivos/Buscar/Copiloto/Skills/
  Terminal/Mais), editor em largura total com wrap ligado (~80% da altura da
  tela contra ~40% na 1.0.0), painel inferior compacto, status de 24dp com
  API/tokens/Ln-Col. Descoberta do chat: botão "Pedir pra IA" no explorador,
  exemplos que abrem o chat preenchido, cartão de setup sem chave.
- **Tela do POCO X5 Pro (2400×1080)**: layout todo em dp/sp, edge-to-edge
  com insets de status bar, câmera punch-hole, gestos e teclado; linha
  "Tela" em Configurações/Sobre com resolução/densidade detectadas. Prévias
  em `preview/` renderizadas em 1080×2400 e 2400×1080 (renders fiéis do
  layout, não prints do aparelho).
- **Correções do teste no POCO**: permissões relidas ao mostrar e no
  `onResume` (verde "Concedida" + botão Atualizar) e migração do workspace
  privado para `Documentos/CodeMobileMK` ao conceder acesso total; tutorial
  do Termux passo a passo com botão Copiar separado por comando e "Testar
  ponte com o Termux"; acentuação PT-BR revisada (UTF-8 de ponta a ponta).
- **Status/tokens**: uso real do provedor quando informado (Gemini
  `usageMetadata`, OpenAI/OpenRouter `usage`), senão estimativa chars/4
  marcada com `~`; custo só se o preço por 1M tokens for preenchido.


## 1.1.2 (chat limpo)

- Chat sem cartões de exemplo e sem chips de contexto (só anexos que o
  usuário adicionou); saudação curta no estado vazio.
- Modos visíveis numa linha compacta rolável (36dp):
  Manual | Copiloto | Autônomo 100% | Perguntar | Editar | Agente
  (padrão Copiloto + Agente), dica curta em toast ao tocar.
- Comandos `/` com menu ao digitar: /explicar /corrigir /testes
  /documentar /otimizar /perguntar /editar /agente /manual /copiloto
  /autonomo /auto /compilar /testar /skills /modelo /limpar /ajuda.
  Comandos de modo sincronizam com os seletores visíveis.
- Retrato: chat em tela cheia (sem a barra do editor), composer e
  chips `/` compactos; mensagens ≈65% da altura a 1080×2400.
- Acessibilidade (testar apps) fica só em Configurações >
  Testar aplicativos, com estado ATIVA/desligada e caminho MIUI.

## 1.1.3 (/projeta + menu Mais)

- **/projeta <ideia>** no chat do Copiloto: a IA pensa e monta o plano
  antes de construir (objetivo, telas/funcionalidades, arquivos,
  tecnologia, etapas numeradas, riscos/dúvidas, estimativa), com as
  skills ativas no prompt de planejamento. Cartão do plano com
  **Aprovar e construir** / **Pedir ajuste** (revisa como v2, v3...) /
  **Cancelar**. Ao aprovar, salva `PLANO.md` no projeto, referencia o
  plano na construção (respeitando Manual/Copiloto/Autônomo 100%) e
  marca as etapas com ✓ no log do agente conforme avança.
- **Menu Mais** redesenhado como folha inferior agrupada
  (IA / Projeto / Edição / Sistema), ícones vetoriais, linhas de 52dp
  com subtítulo de estado (arquivo atual, pendências de permissão,
  modelo atual) e interruptor real para Quebrar linhas. Sem duplicar
  Copiloto/Skills/Buscar da navegação inferior; acessibilidade segue
  só em Configurações > Testar aplicativos.
- **Configurações** em cartões agrupados (Copiloto MK (IA) / Editor /
  Copiloto / Testar aplicativos / Sistema), sem barra do editor por
  cima no retrato, sem título duplicado, botões compactos, modelo como
  linha tocável com selo Grátis, custo por 1M tokens no "Avançado"
  recolhido, switches na cor de destaque.
- **Arquivos** limpo: cabeçalho com workspace + caminho e ícones
  (novo arquivo/pasta/atualizar), uma linha compacta de ações
  (Pedir pra IA / Novo projeto / Novo arquivo), lista de arquivos
  ocupando a tela com ícone colorido por tipo, tamanho/data, chevron
  de pasta e arquivo aberto destacado; toque longo com Abrir,
  Compartilhar, Renomear, Excluir e Compilar APK em pasta de projeto.
