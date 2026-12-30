---
name: Lag, ping e rede movel
category: MULTIPLAYER NETWORKING
description: Lidar com latencia alta e conexão instavel sem quebrar a experiência.
keywords: lag ping latencia rede movel conexão instavel
---

# Lag, ping e rede movel

Lidar com latencia alta e conexão instavel sem quebrar a experiência.

## Instruções

- Mostre o ping de forma simples; jogador entende atrasó quando vê o número.
- Acoes locais imediatas (som, animação) com confirmacao do servidor depois.
- Fila de mensagens com limite; rede lenta não pode acumular comandos velhos.
- Timeouts curtos com nova tentativa; tela de reconectando em vez de congelar.
- Dados pequenos e frequentes vencem pacotes grandes e raros em tempo real.
- Teste em 4G fraco e Wi-Fi longe do roteador, não só na rede perfeita.
- Se o jogo não precisa de tempo real, prefira turnos/polling: muito mais simples e robusto.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
