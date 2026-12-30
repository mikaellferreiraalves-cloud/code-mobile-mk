---
name: Sincronizacao de estado
category: MULTIPLAYER NETWORKING
description: Interpolacao, snapshots e quem manda em cada parte do estado do jogo.
keywords: sincronização estado snapshot interpolacao lag multiplayer
---

# Sincronizacao de estado

Interpolacao, snapshots e quem manda em cada parte do estado do jogo.

## Instruções

- Servidor envia snapshots (posicao/velocidade) em ritmo fixo, ex.: 10-20 por segundo.
- Cliente interpola entre os dois ultimos snapshots para movimento suave.
- Jogador local responde na hora (predicao) e corrige suavê quando o servidor discorda.
- Envie só o que mudou (delta) quando o estado for grande.
- Relogios: use o tempo do servidor nas mensagens para ordenar eventos.
- Itens criticos (vida, pontos, vitoria) só mudam por decisao do servidor.
- Simulê lag de 150ms e perda de pacotes no teste; se ficar jogavel, está bom.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
