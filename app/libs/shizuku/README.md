# Shizuku API 13.1.5 (oficial)

Jars extraídos dos AARs oficiais `dev.rikka.shizuku:{api,provider,shared,aidl}:13.1.5`
do Maven Central (repo1.maven.org), em 2026-12-28. Só os `classes.jar` de cada
AAR; nenhum código foi alterado.

SHA-256 dos AARs baixados:
- api-13.1.5.aar:      4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b
- provider-13.1.5.aar: b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3
- shared-13.1.5.aar:   4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635
- aidl-13.1.5.aar:     33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963

Reproduzir: baixar os 4 AARs de
https://repo1.maven.org/maven2/dev/rikka/shizuku/<modulo>/13.1.5/<modulo>-13.1.5.aar,
conferir o SHA-256 e extrair `classes.jar` para cá como `shizuku-<modulo>-13.1.5.jar`.

Build manual: `build-manual.sh` põe os jars no classpath do javac e no d8.
Gradle: `implementation files(...)` em app/build.gradle.
