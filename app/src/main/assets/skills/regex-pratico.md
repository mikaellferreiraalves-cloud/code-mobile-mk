---
name: Regex prático sem dor
category: SNIPPETS
description: Expressoes regulares legiveis, testadas e sem catastrofe de performance.
keywords: regex expressao regular padrão texto buscar substituir
---

# Regex prático sem dor

Expressoes regulares legiveis, testadas e sem catastrofe de performance.

## Instruções

- Comece pelo casó simples e teste com exemplos reais, incluindo o que NAO devê casar.
- Ancore quando importar (^ início, $ fim) para não casar no meio do texto.
- Evite .* gulosó em texto grande; prefira classe negada ou quantificador preguiçoso.
- Escape ponto, parenteses e outros especiais quando forem literais.
- Grupo nomeado deixa a intencao clara em regex longa.
- Regex ilegivel pede comentario explicando cada parte, ou virar código comum.
- Cuidado com entrada do usuário dentro de regex (escape ou não use).

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
