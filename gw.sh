#!/bin/sh
# Builds with JDK 25 regardless of any org.gradle.java.home in the user-level gradle.properties,
# and keeps Java's loopback sockets in the project folder (they fail under a sandboxed AppData).
cd "$(dirname "$0")" && mkdir -p .gradle/tmp
T="$(cygpath -m "$PWD/.gradle/tmp")"
export TEMP="$T" TMP="$T"
export JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir='$T' -Djava.io.tmpdir='$T' $EXTRA_JAVA_OPTIONS"
exec ./gradlew "-Dorg.gradle.java.home=C:/Program Files/Microsoft/jdk-25.0.5.103-hotspot" --console=plain "$@"
