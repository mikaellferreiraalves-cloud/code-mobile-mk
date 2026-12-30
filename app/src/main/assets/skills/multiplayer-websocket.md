---
name: Multiplayer com WebSocket
category: MULTIPLAYER NETWORKING
description: Cliente/servidor em tempo real: mensagens, salas e reconexao.
keywords: multiplayer websocket servidor sala online tempo real
---

# Multiplayer com WebSocket

Cliente/servidor em tempo real: mensagens, salas e reconexao.

## Instruções

- Protocolo de mensagens JSON com campo tipo: entrar, mover, atirar, sair, estado.
- Servidor e a autoridade: cliente pede, servidor valida e distribui; nunca confie no cliente.
- Salas com código curto para amigos entrarem; limite de jogadores por sala.
- Reconexao automática com espera crescente e retomada de estado ao voltar.
- Heartbeat (ping/pong) para detectar queda e limpar jogador fantasma.
- Valide tamanho e formato de toda mensagem; mensagem invalida e ignorada, não derruba o servidor.
- Teste com dois aparelhos na mesma rede e depois com internet movel (latencia real).

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
