---
name: Node no Termux
category: TERMUX E TERMINAL
description: Node e npm no Android: o que funciona e o que evitar.
keywords: node nodejs npm termux javascript servidor
---

# Node no Termux

Node e npm no Android: o que funciona e o que evitar.

## Instruções

- pkg install nodejs; confira node --version e npm --version.
- Pacote nativo (node-gyp) costuma falhar; prefira alternativa em JS puro.
- Servidor local escuta em 127.0.0.1 e abre no navegador do proprio celular.
- package.json com script start claro e dependências travadas (lock).
- node_modules gigante em armazenamento compartilhado fica lento; use a home do Termux.
- Processó em segundo plano com nohup e log, ou sessão separada do Termux.
- Nunca exponhá servidor do celular na rede sem senha.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
