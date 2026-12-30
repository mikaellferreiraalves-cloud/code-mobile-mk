---
name: Login e sessão seguros
category: WEB APPS
description: Senha, token e sessão sem vazar credencial nem travar o usuário.
keywords: login autenticação senhá token sessão jwt seguranca
---

# Login e sessão seguros

Senha, token e sessão sem vazar credencial nem travar o usuário.

## Instruções

- Senhá nunca em texto puro: hash forte (bcrypt/argon2) no servidor.
- Token com validade curta + renovacao; logout invalida de verdade.
- Mensagem de login errada genérica (não diga se o email existe).
- Limite tentativas de login por conta/IP para frear forca bruta.
- Chavê de API do usuário fica cifrada no aparelho, nunca no código nem no chat.
- HTTPS sempre; cookie de sessão HttpOnly e SameSite quando usar cookie.
- Recuperacao de senhá por link de usó único com validade curta.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
