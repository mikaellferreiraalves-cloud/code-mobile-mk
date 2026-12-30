---
name: Estado e cache sem bagunca
category: WEB APPS
description: Onde mora cada dado: tela, memória, armazenamento e servidor.
keywords: estado cache armazenamento localstorage sincronização dados
---

# Estado e cache sem bagunca

Onde mora cada dado: tela, memória, armazenamento e servidor.

## Instruções

- Uma fonte de verdade por dado; copie derivada e onde nasce o bug.
- Cache com validade e chavê clara; dado velho mostrado como velho, não como atual.
- localStorage para preferencia pequena; IndexedDB/arquivo para dado grande.
- Ao voltar do servidor, mesclê sem apagar edicao local não enviada.
- Limpe cache de versão antiga na atualização do app.
- Estado de tela (aba aberta, rascunho) sobrevivê a rotacao e a fechar/reabrir quando importa.
- Nunca guarde senhá ou chavê em texto puro no armazenamento.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
