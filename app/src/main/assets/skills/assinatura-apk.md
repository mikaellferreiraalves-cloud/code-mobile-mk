---
name: Assinatura e versões do APK
category: ANDROID E APK
description: Keystore fixa, versionCode crescente e instalação por cima sem perder dados.
keywords: assinatura keystore certificado versão versioncode atualizar apk
---

# Assinatura e versões do APK

Keystore fixa, versionCode crescente e instalação por cima sem perder dados.

## Instruções

- Gere uma keystore uma vez, guarde em local persistente e fora de ZIP de código; faca backup.
- Mesmo pacote + mesma assinatura = instala por cima mantendo dados. Assinatura diferente = desinstalar antes.
- versionCode sempre crescente (inteiro), versionName legível (1.1.0).
- Compare o fingerprint do certificado com o APK anterior antes de prometer instalação por cima.
- zipalign antes de assinar; apksigner verify depois.
- Nunca commite keystore nem senhá em repositório público.
- Anote no README onde a chavê fica e qual APK foi assinado com ela.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
