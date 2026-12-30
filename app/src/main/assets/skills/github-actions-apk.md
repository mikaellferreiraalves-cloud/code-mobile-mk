---
name: Compilar APK no GitHub Actions
category: WORKFLOWS
description: Workflow que compila na nuvem quando o celular não aguenta o projeto.
keywords: github actions workflow compilar apk nuvem ci
---

# Compilar APK no GitHub Actions

Workflow que compila na nuvem quando o celular não aguenta o projeto.

## Instruções

- Workflow: checkout, setup-java 17, cache do Gradle, assembleDebug, upload-artifact do APK.
- Dispare em push na main e manualmente (workflow_dispatch).
- Segredo (keystore/senha) vai em Secrets do repositório, nunca no YAML.
- Log de falha: leia a primeira tarefa que quebrou, não o fim do log.
- Artefato com nome e versão claros para baixar o APK certo.
- Build local provado antes de culpar a nuvem; CI não conserta projeto quebrado.
- Cota gratuita tem limite: não dispare build pesado a cada commit pequeno.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
