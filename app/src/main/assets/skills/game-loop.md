---
name: Game loop e delta time
category: GAMES
description: Loop estavel, timestep fixo e pausa correta sem acelerar o jogo.
keywords: game loop fps delta time timestep atualizar desenhar
---

# Game loop e delta time

Loop estavel, timestep fixo e pausa correta sem acelerar o jogo.

## Instruções

- Acumulê o tempo real e atualize a lógica em passos fixos (ex.: 1/60s); desenhe a cada frame.
- Limite o delta máximo (ex.: 100ms) para o jogo não teleportar após uma travada.
- Pausar ao perder foco/visibilidade; retomar sem salto de tempo.
- Movimento = velocidade * delta; nunca some pixels fixos por frame.
- Meça FPS com media movel e mostre em modo debug; otimize só o que o perfil apontar.
- Evite alocacao de objetos dentro do loop (reutilize vetores e listas).
- Separe entrada, lógica e desenho para poder testar a lógica sem tela.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
