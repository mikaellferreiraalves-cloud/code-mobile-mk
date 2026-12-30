#!/bin/bash
# Build offline reaproveitando JDK/SDK/Gradle e local-maven dos projetos do MK.
set -e
export JAVA_HOME=$HOME/workspace/apkfix/jdk-17.0.13+11
export ANDROID_HOME=$HOME/workspace/android-sdk
export PATH=$JAVA_HOME/bin:$PATH
export GRADLE_USER_HOME=$HOME/workspace/.gradle-home-cameraia
export LANG=C.UTF-8 LC_ALL=C.UTF-8
cd "$(dirname "$0")"
OPTS="-Xms256m -Xmx1024m -Dfile.encoding=UTF-8"
export GRADLE_OPTS="$OPTS"
exec $HOME/workspace/tools/gradle-8.11.1/bin/gradle --no-daemon --offline \
  -Dorg.gradle.jvmargs="$OPTS" --max-workers=2 "$@"
