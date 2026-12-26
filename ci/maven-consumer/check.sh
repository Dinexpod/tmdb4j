#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

# Exercise the actual generated POM, without Gradle metadata or other cached artifacts.
pom=build/publications/mavenJava/pom-default.xml
version=$(python3 -c 'import sys, xml.etree.ElementTree as ET; print(ET.parse(sys.argv[1]).findtext("{*}version"))' "$pom")
work=$(mktemp -d "$PWD/build/maven-consumer.XXXXXXXX")
dest="$work/repo/io/github/dinexpod/tmdb4j/$version"
mkdir -p "$dest"
cp "$pom" "$dest/tmdb4j-$version.pom"
cp "build/libs/tmdb4j-$version.jar" "$dest/"
mvn -B -ntp -f ci/maven-consumer/pom.xml -Dmaven.repo.local="$work/repo" \
    -Dtmdb4j.version="$version" -Dmdep.outputFile="$work/classpath" \
    org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath

classpath=$(cat "$work/classpath")
javac --release 17 -proc:none -cp "$classpath" -d "$work" ci/maven-consumer/Consumer.java
for runtime in 17 21 25; do
    home="JAVA_HOME_${runtime}_X64"
    "${!home}/bin/java" -cp "$work:$classpath" Consumer
done
