---
name: API REST bem feita
category: WEB APPS
description: Endpoints, status HTTP e erros consistentes para front e mobilê consumirem.
keywords: api rest endpoint http json servidor backend
---

# API REST bem feita

Endpoints, status HTTP e erros consistentes para front e mobilê consumirem.

## Instruções

- Recursos no plural e verbos HTTP certos: GET le, POST cria, PUT/PATCH atualiza, DELETE apaga.
- Status honestos: 201 criado, 400 pedido inválido, 401 sem login, 404 não existe, 500 erro nosso.
- Erro sempre no mesmo formato JSON com mensagem legível e código interno.
- Paginacao em toda lista (limit/offset ou cursor); nunca devolva a tabela inteira.
- Valide entrada no servidor mesmo com validação no cliente.
- Versione a API (/v1) antes de mudar contrato que clientes já usam.
- Documente cada endpoint com exemplo de pedido e resposta.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
