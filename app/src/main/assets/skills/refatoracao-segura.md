---
name: Refatorar sem quebrar
category: CORE SKILLS
description: Melhorar estrutura mantendo comportamento, em passos pequenos e testaveis.
keywords: refatorar refatoracao limpar código estrutura seguro
---

# Refatorar sem quebrar

Melhorar estrutura mantendo comportamento, em passos pequenos e testaveis.

## Instruções

- Comportamento igual antes e depois; se mudou comportamento, não foi só refatoracao.
- Passos pequenos com build/teste entre eles; nada de reescrever tudo de uma vez.
- Comece onde doi: duplicacao real e função gigante, não onde e bonito.
- Nome claro vence comentario explicando nome ruim.
- Apague código morto de verdade (historico do git guarda).
- Não refatore junto com funcionalidade nova no mesmo passo.
- Se não há teste, crie um roteiro manual mínimo antes de mexer.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
