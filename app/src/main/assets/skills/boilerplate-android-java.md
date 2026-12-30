---
name: Modelo Android Java mínimo
category: BOILERPLATES
description: App Android Java sem dependências que compila no celular pelo pipeline manual.
keywords: boilerplate modelo android java template projeto novo
---

# Modelo Android Java mínimo

App Android Java sem dependências que compila no celular pelo pipeline manual.

## Instruções

- Estrutura: AndroidManifest.xml com package, src/MainActivity.java, res/values/strings.xml, build-apk.sh.
- Activity programatica com LinearLayout; sem AndroidX para compilar com javac/d8 direto.
- Crash handler gravando stack trace em arquivo visível para o teste ler o erro real.
- Tema Material sem ActionBar; icone vetorial simples.
- Permissoes minimas no manifest, só as que a tela usa.
- build-apk.sh idempotente: rodar duas vezes não quebra nem duplica.
- README do modelo com como compilar e onde sai o APK.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
