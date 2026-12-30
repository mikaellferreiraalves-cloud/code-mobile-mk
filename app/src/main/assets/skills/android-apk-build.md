---
name: Compilar APK no Android
category: ANDROID E APK
description: Pipeline manual aapt2/javac/d8/zipalign/apksigner e Gradlê no celular via Termux.
keywords: apk compilar build termux aapt2 d8 apksigner gradlê android
---

# Compilar APK no Android

Pipeline manual aapt2/javac/d8/zipalign/apksigner e Gradlê no celular via Termux.

## Instruções

- Para projeto simples sem AndroidX, use o pipeline manual: aapt2 compilê nos res, aapt2 link com android.jar, javac, d8, zipalign, apksigner.
- Projeto Gradlê no Termux precisa de android.aapt2FromMavenOverride apontando para o aapt2 do Termux em ~/.gradle/gradle.properties, daemon desligado e heap modesto.
- Ferramentas no Termux: instale SEMPRE nao-interativo (senao o dpkg trava no prompt de config, ex. openssl.cnf): export DEBIAN_FRONTEND=noninteractive; dpkg --configure -a --force-confdef --force-confold </dev/null; apt-get install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold <pacote> </dev/null, um pacote por vez: openjdk-17 aapt aapt2 apksigner d8 zip unzip curl. NÃO existe pacote zipalign no Termux; o binário zipalign vem do pacote aapt. Se openjdk-17 faltar, tente openjdk-21. Confira RODANDO cada ferramenta (java -version; javac -version; aapt2 version; d8 --version; apksigner --version; zipalign), nunca só command -v: binário pode existir e não executar (CANNOT LINK / cannot locate symbol = libc++ velha após upgrade parcial). Se quebrar assim, repare nao-interativo: apt-get update -y </dev/null; apt-get install -y --reinstall -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold libc++ aapt aapt2 </dev/null; se continuar, apt-get upgrade -y uma vez; re-confira rodando.
- Sempre verifique o APK final: apksigner verify, zipalign -c e aapt dump badging (pacote, versão, permissões).
- Use a MESMA keystore em todas as versões para instalar por cima sem desinstalar; perder a chavê obriga desinstalar e apaga os dados.
- minSdk 26 cobre a maioria dos aparelhos atuais; targetSdk acompanhe o android.jar disponivel.
- Se o build falhar, leia a PRIMEIRA linha de erro de verdade, não o resumo final do Gradle.
- APK de debug servê para testar; para distribuir, assine com chavê propria e guarde backup dela.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
- Termux nao tem /tmp: baixe/extraia em ~/.cache/code-mobile (mkdir -p antes). Se $PREFIX/share/aapt/android.jar existir e for valido, use ele antes de baixar a plataforma da Google.
- Se java/javac/aapt2/d8/apksigner/zipalign e o android.jar ja estiverem prontos, nao rode apt de novo; lock do dpkg de instalacao antiga nao deve bloquear a compilacao. Nunca apague arquivo de lock nem mate processo as cegas: espere e tente de novo.
