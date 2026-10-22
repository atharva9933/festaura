@echo off
rem Runs the packaged app (after "mvn -q clean package -DskipTests"). JavaFX must be on the module path,
rem which is why a plain "java -jar" does not work.
setlocal
cd /d "%~dp0"
if not exist target\lib\javafx (
    echo target\lib\javafx not found. Run:  mvn -q clean package -DskipTests
    exit /b 1
)
java --module-path target\lib\javafx --add-modules javafx.controls,javafx.fxml ^
     -cp "target\festaura-1.0-SNAPSHOT.jar;target\lib\*" com.festaura.App
