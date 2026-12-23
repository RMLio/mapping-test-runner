#!/bin/sh

# Builds the runnable jar for the GitHub release (ci-templates: Github-Release).
apk add openjdk21-jdk maven
mvn package -DskipTests=true
