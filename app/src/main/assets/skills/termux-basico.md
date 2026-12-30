---
name: Termux básico sem travar
category: TERMUX E TERMINAL
description: Pacotes, permissões e comandos essenciais do Termux no Android.
keywords: termux terminal android pkg instalar comando linux
---

# Termux básico sem travar

Pacotes, permissões e comandos essenciais do Termux no Android.

## Instruções

- Instalê pela lojá certa (F-Droid/GitHub); a versão antiga da Play Store quebra pacote.
- pkg update antes de instalar; pkg install nome para cada ferramenta.
- termux-setup-storage libera acessó aos arquivos do celular em ~/storage.
- allow-external-apps=true em ~/.termux/termux.properties permite outro app mandar comando (RUN_COMMAND).
- Binario de Linux de PC não roda no Android: use pacote do repositório do Termux.
- Sessao longa: termux-wake-lock evita o Android matar o processo.
- Backup da pasta home antes de experimento que pode apagar tudo.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
