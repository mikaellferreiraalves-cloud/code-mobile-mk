---
name: Erro de build: por onde comecar
category: TROUBLESHOOTING
description: Ler log de compilacao e separar erro de código, dependência e ambiente.
keywords: erro build compilacao log falhá gradlê javac
---

# Erro de build: por onde comecar

Ler log de compilacao e separar erro de código, dependência e ambiente.

## Instruções

- Primeiro erro de verdade manda; os seguintes costumam ser consequência.
- Classifique: sintaxe/código, dependência faltando, versão incompativel ou ambiente (JDK/SDK).
- Copie a mensagem exata ao pesquisar; resumo de memória engana.
- Mudou algo e quebrou? Volte a última mudanca primeiro (bisect manual).
- Cache corrompido existe, mas e último suspeito, não primeiro.
- Corrijá uma causa, recompile, leia o novo primeiro erro.
- Guarde o log completo do erro para comparar depois da correção.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
