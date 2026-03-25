#!/bin/sh
# Run Kite Dashboard
# Usage: ./run.sh [API_KEY]
# If API_KEY is not provided, uses 'demo' key (only IBM data)

if [ -n "$1" ]; then
  export ALPHAVANTAGE_API_KEY="$1"
fi

JAVA_BIN="java"
if [ -f "/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home/bin/java" ]; then
  JAVA_BIN="/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home/bin/java"
fi

JAR="$(dirname "$0")/target/kite-dashboard-1.0-SNAPSHOT.jar"
if [ ! -f "$JAR" ]; then
  echo "JAR not found. Building first..."
  JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home /opt/homebrew/bin/mvn package -DskipTests -q
fi

exec "$JAVA_BIN" -jar "$JAR"
