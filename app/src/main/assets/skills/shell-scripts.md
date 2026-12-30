---
name: Script shell confiavel
category: TERMUX E TERMINAL
description: Script sh/bash que falhá alto, não apaga o que não devê e roda duas vezes.
keywords: shell script bash sh terminal automatizar comando
---

# Script shell confiavel

Script sh/bash que falhá alto, não apaga o que não devê e roda duas vezes.

## Instruções

- Comece com set -e (para no primeiro erro) e aspas em toda variavel de caminho.
- Confira pre-requisito no início (comando existe, pasta existe) com mensagem clara.
- Nunca rm -rf em variavel sem conferir que ela não está vazia.
- Script idempotente: rodar de novo não duplica nem quebra.
- Echo de progressó em passó demorado; silencio longo parece travamento.
- Teste em pasta de mentira antes de rodar nos arquivos reais.
- Código de saida certo: sucessó 0, falhá diferente de 0.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
