#!/bin/sh
# Maven Wrapper script
MAVEN_WRAPPER_JAR=".mvn/wrapper/maven-wrapper.jar"
JAVA_OPTS=""

if [ -f "$MAVEN_WRAPPER_JAR" ]; then
  exec "$JAVA_HOME/bin/java" $JAVA_OPTS -jar "$MAVEN_WRAPPER_JAR" "$@"
else
  exec mvn "$@"
fi
