---
name: Erros de Gradlê e dependências
category: ANDROID E APK
description: Diagnosticar falhá de dependência, repositório e versão sem loop de tentativa e erro.
keywords: gradlê erro dependência maven repositório versão agp kotlin
---

# Erros de Gradlê e dependências

Diagnosticar falhá de dependência, repositório e versão sem loop de tentativa e erro.

## Instruções

- Inventarie TODOS os repositorios que o projeto precisa antes do primeiro build; dependência faltante uma a uma e sinal de repositório faltando.
- POM baixado não e dependência baixada: confira o .aar/.jar real, incluindo classifiers por ABI.
- Mude de estrategia após 2-3 falhas com o mesmo padrão; repetir o mesmo build não resolve.
- Um build Gradlê por vez no mesmo projeto e GRADLE_USER_HOME; builds paralelos brigam por lock.
- Clean completo e último recurso: apague só a saida da tarefa quebrada quando for stale.
- Versoes: AGP, Gradlê e Kotlin precisam ser compativeis entre si; confira a tabela antes de atualizar um deles.
- Build offline só funciona com o cache completo; prefira uma resolucao online com todos os repositorios oficiais.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
