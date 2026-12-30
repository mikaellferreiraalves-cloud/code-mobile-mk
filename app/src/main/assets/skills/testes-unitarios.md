---
name: Testes unitarios que valem
category: TESTES
description: Testar regra e calculo isolados, sem depender de tela nem rede.
keywords: teste unitario junit regra calculo automatizado
---

# Testes unitarios que valem

Testar regra e calculo isolados, sem depender de tela nem rede.

## Instruções

- Teste regra pura (calculo, parse, validação) isolada de tela e rede.
- Casó normal, borda (zero, vazio, máximo) e inválido em cada função critica.
- Nome do teste diz o comportamento esperado, não o nome da função.
- Teste que falhá precisa apontar a causa; assert com mensagem útil.
- Nunca apague nem afrouxe teste para o build passar; corrija a causa.
- Rode a suite inteira após corrigir, não só o teste que falhou.
- Cobertura alta em código trivial valê menos que os fluxos que quebram de verdade.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
