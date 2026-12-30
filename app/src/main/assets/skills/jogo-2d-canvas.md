---
name: Jogo 2D em Canvas
category: GAMES
description: Estrutura de jogo 2D no navegador ou Android: entidades, desenho e entrada.
keywords: jogo game 2d canvas sprite personagem plataforma
---

# Jogo 2D em Canvas

Estrutura de jogo 2D no navegador ou Android: entidades, desenho e entrada.

## Instruções

- Separe o jogo em: estado, atualização (lógica) e desenho. Nunca misture regra com renderizacao.
- Use requestAnimationFrame (web) ou Choreographer/SurfaceView (Android) e delta time para movimento independente de FPS.
- Entidades simples: posicao, velocidade, tamanho, vida; listas por tipo (inimigos, tiros, particulas).
- Entrada: teclado + toque na tela com botões grandes; o jogo precisa ser jogavel no celular.
- Comece com formas coloridas funcionando; sprite bonito vem depois da mecanica provada.
- HUD mínimo: vida, pontos e pausa; tela de início e de fim de jogo com recomecar.
- Teste em tela pequena e deitada; HUD não pode cobrir a área de jogo.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
