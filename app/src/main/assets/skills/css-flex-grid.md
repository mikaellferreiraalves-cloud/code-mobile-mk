---
name: Flexbox e Grid sem sofrimento
category: STYLING CSS
description: Alinhar, distribuir e montar grades responsivas com flex e grid.
keywords: css flexbox grid layout alinhar coluna grade
---

# Flexbox e Grid sem sofrimento

Alinhar, distribuir e montar grades responsivas com flex e grid.

## Instruções

- Flex para uma dimensao (linha ou coluna), Grid para duas (grade de verdade).
- gap em vez de margem entre itens; margem só nas bordas quando precisar.
- Centralizar: display grid + place-items center resolvê a maioria dos casos.
- Grade responsiva: repeat(auto-fit, minmax(160px, 1fr)) sem media query.
- min-width: 0 em filho flex evita estouro de texto longo.
- Evite altura fixa em conteúdo de texto; deixe crescer.
- Teste com texto bem maior que o esperado: layout bom aguenta.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
