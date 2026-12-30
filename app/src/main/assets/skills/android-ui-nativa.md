---
name: UI Android nativa em Java
category: ANDROID E APK
description: Telas com Views programaticas ou XML, sem dependências, que não quebram na rotacao.
keywords: android ui tela layout view java xml retrato paisagem rotacao
---

# UI Android nativa em Java

Telas com Views programaticas ou XML, sem dependências, que não quebram na rotacao.

## Instruções

- Monte a UI com LinearLayout/FrameLayout programaticos quando quiser zero dependências; XML quando a tela for estatica.
- Alvos de toque de pelo menos 48dp, espaçamentos múltiplos de 4/8dp e texto com contraste mínimo 4.5:1.
- Trate retrato e paisagem: configChanges com relayout ou layouts separados, sem perder estado (abas, texto, scroll).
- Nada de emoji em botões e abas; use ícones vetoriais (vector drawable) com contentDescription.
- Listas longas pedem reciclagem ou pelo menos paginacao; não crie milhares de Views de uma vez.
- Toda tela precisa de estado vazio, carregando e erro visiveis; botão morto e proibido.
- Teste com fonte grande do sistema e teclado aberto: nada pode ficar cortado ou coberto.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
