#!/bin/bash
# Testes unitarios em Java puro (sem JUnit/emulador): compila as
# classes puras + app/src/test em memoria e roda na mesma JVM
# (gravar .class via exec e bloqueado neste ambiente).
# Sai != 0 se algo falhar.
set -e
cd "$(dirname "$0")"
if [ -x "$HOME/workspace/apkfix/jdk-17.0.13+11/bin/javac" ]; then
  export JAVA_HOME="$HOME/workspace/apkfix/jdk-17.0.13+11"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
SRC=app/src/main/java/com/mk/codemobile
java tools/CompileAndRunTests.java \
  "$SRC/ToolParser.java" \
  "$SRC/ZipImport.java" \
  "$SRC/HistoryCompactor.java" \
  "$SRC/SessionMemory.java" \
  "$SRC/CommandGuard.java" \
  "$SRC/ErrorLoop.java" \
  "$SRC/Samples.java" \
  "$SRC/FileTools.java" \
  "$SRC/TurnQueue.java" \
  "$SRC/BgCommand.java" \
  "$SRC/SessionSync.java" \
  "$SRC/ShizukuTools.java" \
  "$SRC/CopilotTools.java" \
  "$SRC/ApkInspector.java" \
  "$SRC/BackupTools.java" \
  "$SRC/GitTools.java" \
  "$SRC/PreviewTools.java" \
  "$SRC/WidgetTools.java" \
  "$SRC/MkIaTools.java" \
  "$SRC/MkIaPrompt.java" \
  "$SRC/OcrTools.java" \
  "$SRC/ControlTools.java" \
  "$SRC/BuildClaimGuard.java" \
  app/src/test/java/com/mk/codemobile/Tests.java
