---
name: Saida estruturada (JSON)
category: PROMPT ENGINEERING
description: Pedir JSON válido da IA e validar antes de usar qualquer campo.
keywords: json saida estruturada formato parse validar ia
---

# Saida estruturada (JSON)

Pedir JSON válido da IA e validar antes de usar qualquer campo.

## Instruções

- Descreva o esquema com campos, tipos e exemplo completo.
- Peca somente o JSON, sem texto em volta nem cerca de código, quando for parsear.
- Valide no código: campo faltando ou tipo errado vira erro tratado, não crash.
- Limite tamanho de listas e textos vindos do modelo.
- Nunca execute comando vindo do JSON sem conferir contra lista permitida.
- Se o parse falhar, tente extrair o bloco JSON uma vez; depois reporte o erro.
- Versione o formato quando mudar campos que outro código consome.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
