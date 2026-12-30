---
name: Colisao 2D (AABB e circulos)
category: GAMES
description: Colisao retangulo-retangulo, circulo e resolucao sem atravessar paredes.
keywords: colisão aabb hitbox fisica plataforma parede chao
---

# Colisao 2D (AABB e circulos)

Colisao retangulo-retangulo, circulo e resolucao sem atravessar paredes.

## Instruções

- AABB: colide se os intervalos X e Y se sobrepoem nos dois eixos.
- Resolva eixo por eixo: mova X, resolva, mova Y, resolva; issó evita prender em quinas.
- Chao: ao cair sobre plataforma, zere velocidade Y e marque noChao para permitir pulo.
- Objetos rapidos atravessam paredes finas: limite a velocidade ou faca varredura (swept) simples.
- Hitbox menor que o sprite deixa o jogo justo; desenhe hitboxes em modo debug.
- Circulos: colide se distancia entre centros < soma dos raios.
- Grade espacial simples quando houver muitos objetos; não teste todos contra todos sem necessidade.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
