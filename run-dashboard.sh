#!/usr/bin/env bash
# Starts the Java Swing dashboard (also runs the telemetry simulator)
cd "$(dirname "$0")"
mvn -q compile exec:java
