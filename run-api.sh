#!/bin/sh
# Starts the REST API (after "mvn -q clean package -DskipTests"). No JavaFX needed.
# Optional environment variables: FESTAURA_API_HOST (default 127.0.0.1), FESTAURA_API_PORT (8080),
# FESTAURA_ALLOWED_ORIGIN (default *; set it to your GitHub Pages origin, e.g. https://you.github.io)
cd "$(dirname "$0")" || exit 1
if [ ! -d target/lib ]; then
    echo "target/lib not found. Run:  mvn -q clean package -DskipTests"
    exit 1
fi
exec java -cp "target/festaura-1.0-SNAPSHOT.jar:target/lib/*" com.festaura.api.ApiMain "$@"
