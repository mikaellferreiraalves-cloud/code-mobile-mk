---
name: Tela branca na web
category: TROUBLESHOOTING
description: Pagina que não renderiza: console, rede e ordem de carregamento.
keywords: tela branca web erro javascript consolê não carrega
---

# Tela branca na web

Pagina que não renderiza: console, rede e ordem de carregamento.

## Instruções

- Abra o console: primeiro erro de JS geralmente explica a tela branca.
- Confira rede: arquivo 404, CORS ou API fora do ar derrubam a renderizacao.
- Script que roda antes do DOM existir precisa de defer ou ficar no fim do body.
- Erro em um modulo não pode apagar a página inteira: isolê e mostre estado de erro.
- Cache velho servindo JS novo (ou o contrario): versione arquivos ou limpe e reteste.
- Teste sem extensao e em janela anonima para separar ambiente de código.
- Pagina precisa mostrar algo útil mesmo com a API fora: estado de erro com tentar de novo.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
