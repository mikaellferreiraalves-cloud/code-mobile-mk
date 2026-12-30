---
name: Variaveis CSS e temas
category: STYLING CSS
description: Cores e espacos em variaveis, tema claro/escuro sem duplicar CSS.
keywords: css variaveis tema escuro claro cores design token
---

# Variaveis CSS e temas

Cores e espacos em variaveis, tema claro/escuro sem duplicar CSS.

## Instruções

- Defina tokens em :root: cores, espacos, raio, fonte; componentes usam var().
- Tema escuro troca só os tokens (media prefers-color-scheme ou classe no html).
- Uma cor de destaque; sucesso/erro/avisó fixos nos dois temas com contraste conferido.
- Não espalhe hex solto pelo CSS; cor nova entra como token ou não entra.
- Espacamento em escala (4, 8, 12, 16, 24, 32) via variaveis.
- Confira contraste nos dois temas, não só no que você usa.
- Transicao de tema suavê só em cor de fundo/texto, sem animar layout.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
