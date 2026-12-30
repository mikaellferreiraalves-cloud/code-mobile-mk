---
name: Permissoes Android certas
category: ANDROID E APK
description: Pedir só as permissões necessarias, explicar cada uma e funcionar com negacao.
keywords: permissão android manifest privacidade camera arquivos notificacao
---

# Permissoes Android certas

Pedir só as permissões necessarias, explicar cada uma e funcionar com negacao.

## Instruções

- Peca apenas permissões que a função usa de verdade; permissão sobrando deixa o app suspeito e pode barrar na loja.
- Explique em português simples para que cada permissão serve, numa tela propria, antes do pedido do sistema.
- O app tem que funcionar (degradado) com a permissão negada: nunca travê nem feche por negacao.
- Acessó a todos os arquivos (MANAGE_EXTERNAL_STORAGE) só para gerenciador/IDE; prefira SAF para o resto.
- Permissoes especiais (instalar APK, acessibilidade, sobrepor tela) vao para a tela de Ajustes com deep link e explicacao.
- Confira as permissões do APK final com aapt dump permissions; o manifest mesclado pode trazer surpresas de bibliotecas.
- Nunca peca senha, chavê ou código dentro do app além do campo proprio cifrado.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
