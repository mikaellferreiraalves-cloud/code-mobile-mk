---
name: Revisao de código (code review)
category: CORE SKILLS
description: Revisar mudanca procurando bug, risco e simplificacao antes de entregar.
keywords: revisao código review bug qualidade refatorar
---

# Revisao de código (code review)

Revisar mudanca procurando bug, risco e simplificacao antes de entregar.

## Instruções

- Leia o diff inteiro antes de comentar; entenda a intencao da mudanca.
- Procure: erro de lógica, casó de borda, nulo/vazio, recursó não fechado, segredo exposto.
- Confira se o que foi pedido e o que foi feito; escopo extra precisa de justificativa.
- Teste mental com entrada vazia, gigante e invalida.
- Sugira simplificacao quando houver código duplicado ou abstracao sem uso.
- Separe defeito (precisa corrigir) de gosto (opcional), sem bloquear por gosto.
- Termine dizendo o que foi verificado e o que ficou sem teste.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
