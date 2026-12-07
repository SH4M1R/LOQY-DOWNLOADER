#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
WRAPPER="$ROOT/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$WRAPPER" ]; then
  echo 'Descargando Gradle Wrapper oficial 8.9 y verificando SHA-256...'
  curl -fL --retry 2 'https://services.gradle.org/distributions/gradle-8.9-wrapper.jar' -o "$WRAPPER"
  echo "498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17  $WRAPPER" | sha256sum --check --status || {
    rm -f "$WRAPPER"; echo 'SHA256 incorrecto; se aborta.' >&2; exit 1;
  }
fi
if [ -n "${JAVA_HOME:-}" ]; then
  JAVA="$JAVA_HOME/bin/java"
else
  JAVA=java
fi
exec "$JAVA" -cp "$WRAPPER" org.gradle.wrapper.GradleWrapperMain "$@"
