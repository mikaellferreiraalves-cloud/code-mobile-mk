---
name: App fechá sozinho (crash)
category: TROUBLESHOOTING
description: Stack trace, reproducao e correção de crash em app Android.
keywords: crash fechá sozinho erro android stack trace exceção
---

# App fechá sozinho (crash)

Stack trace, reproducao e correção de crash em app Android.

## Instruções

- Pegue a stack trace (crash log/logcat); a linha do seu pacote e o ponto de partida.
- Reproduza com o passó exato: tela, botão, dado digitado.
- NullPointer, IndexOutOfBounds e ClassCast cobrem a maioria: confira nulo, limite e tipo.
- Crash só em um aparelho costuma ser versão de Android, permissão ou hardware ausente.
- Trate a causa; catch genérico escondendo crash vira bug silenciosó pior.
- Depois de corrigir, repita o passó e navegue as telas vizinhas.
- Inclua crash handler em app de teste para o próximo erro vir com log.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
