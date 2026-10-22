#!/bin/sh
# Runs the packaged app (after "mvn -q clean package -DskipTests"). JavaFX must be on the module path,
# which is why a plain "java -jar" does not work.
cd "$(dirname "$0")" || exit 1
if [ ! -d target/lib/javafx ]; then
    echo "target/lib/javafx not found. Run:  mvn -q clean package -DskipTests"
    exit 1
fi
exec java --module-path target/lib/javafx --add-modules javafx.controls,javafx.fxml \
     -cp "target/festaura-1.0-SNAPSHOT.jar:target/lib/*" com.festaura.App
