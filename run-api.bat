@echo off
rem Starts the REST API (after "mvn -q clean package -DskipTests"). No JavaFX needed.
rem Optional environment variables: FESTAURA_API_HOST (default 127.0.0.1), FESTAURA_API_PORT (8080),
rem FESTAURA_ALLOWED_ORIGIN (default *; set it to your GitHub Pages origin, e.g. https://you.github.io)
setlocal
cd /d "%~dp0"
if not exist target\lib (
    echo target\lib not found. Run:  mvn -q clean package -DskipTests
    exit /b 1
)
java -cp "target\festaura-1.0-SNAPSHOT.jar;target\lib\*" com.festaura.api.ApiMain %*
