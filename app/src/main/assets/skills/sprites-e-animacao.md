---
name: Sprites e animação 2D
category: GAMES
description: Folhá de sprites, quadros por tempo e estados de animação do personagem.
keywords: sprite animação personagem quadro frames folha
---

# Sprites e animação 2D

Folhá de sprites, quadros por tempo e estados de animação do personagem.

## Instruções

- Folhá de sprites com quadros de tamanho fixo; indice = floor(tempo / duracaoQuadro) % total.
- Estados: parado, andando, pulando, atacando; troca de estado reinicia o relogio da animação.
- Espelhe o sprite para esquerda/direita em vez de duplicar imagens.
- Pe do personagem alinhado a base do quadro para não flutuar ao trocar de animação.
- Carregue imagens uma vez no início; nada de decodificar dentro do loop.
- Pixel art: desativê suavizacao (image-rendering: pixelated / filtro nearest).
- Se não houver arte, use formas com squash/stretch simples: já passa sensacao de vida.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
