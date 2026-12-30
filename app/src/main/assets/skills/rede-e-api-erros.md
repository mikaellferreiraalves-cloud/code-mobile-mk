---
name: Erros de rede e API
category: TROUBLESHOOTING
description: Timeout, 401, 429 e resposta inesperada tratados sem travar o app.
keywords: rede api erro timeout 401 429 internet requisicao
---

# Erros de rede e API

Timeout, 401, 429 e resposta inesperada tratados sem travar o app.

## Instruções

- Separe: sem internet, servidor fora, chavê errada (401/403), limite (429), pedido inválido (400).
- Timeout definido em toda chamada; tela nunca espera para sempre.
- Nova tentativa só para erro temporario, com espera crescente e limite.
- Resposta fora do formato esperado e erro tratado, não crash.
- Mensagem ao usuário em português simples, detalhe técnico no log.
- Nunca registre chavê de API em log nem em mensagem de erro.
- Teste em modo aviao e com Wi-Fi fraco antes de entregar.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
