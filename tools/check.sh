#!/bin/sh
# Uso: IRIS_DIR=/caminho/da/Iris tools/check.sh
# Requer kotlinc e, na Iris, as dependências instaladas com tsx disponível.
set -e
cd "$(dirname "$0")/.."
: "${IRIS_DIR:?defina IRIS_DIR}"
PORT=${PORT:-3000}
work=$(mktemp -d)
kotlinc app/src/main/java/com/killovsky/athena/core/*.kt tools/CoreCheck.kt -include-runtime -d "$work/check.jar"
TLS_PORT=${TLS_PORT:-3443}
AUX_PORT=${AUX_PORT:-3999}
openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN=iris.local \
    -keyout "$work/key.pem" -out "$work/cert.pem" 2>/dev/null

# O servidor é um script à parte para o teste do bot poder reiniciá-lo.
cat > "$work/server.sh" <<SERVER
[ -f "$work/server.pid" ] && kill \$(cat "$work/server.pid") 2>/dev/null && sleep 2
cd "$IRIS_DIR"
PORT=$PORT TLS_PORT=$TLS_PORT TLS_DIR="$work" AUX_PORT=$AUX_PORT IRIS_DIR="$IRIS_DIR" \
    nohup node --import tsx "$PWD/tools/server.mts" >>"$work/server.log" 2>&1 &
echo \$! > "$work/server.pid"
SERVER
sh "$work/server.sh"
trap 'kill $(cat "$work/server.pid") 2>/dev/null; rm -rf "$work"' EXIT
for _ in $(seq 100); do curl -fs "http://127.0.0.1:$PORT/health" >/dev/null && break; sleep 0.2; done
java -Dstdout.encoding=UTF-8 -cp "$work/check.jar" CoreCheckKt "http://127.0.0.1:$PORT" app/src/main/assets/endpoints.json "$work/commands.json"
(cd "$IRIS_DIR" && npx tsx "$OLDPWD/tools/loads.mts" "$work/commands.json")

kotlinc app/src/main/java/com/killovsky/athena/core/*.kt app/src/main/java/com/killovsky/athena/core/bot/*.kt \
    tools/BotCheck.kt -include-runtime -d "$work/bot.jar"
java -Dstdout.encoding=UTF-8 -cp "$work/bot.jar" BotCheckKt "http://127.0.0.1:$PORT" \
    app/src/main/assets/endpoints.json "http://127.0.0.1:$AUX_PORT/" "sh $work/server.sh"

# Certificado fixado: precisa do android.jar apenas para compilar o Pinning.kt.
if [ -n "$ANDROID_JAR" ]; then
    kotlinc app/src/main/java/com/killovsky/athena/core/*.kt app/src/main/java/com/killovsky/athena/data/Pinning.kt \
        tools/TlsCheck.kt -classpath "$ANDROID_JAR" -include-runtime -d "$work/tls.jar"
    java -Dstdout.encoding=UTF-8 -cp "$work/tls.jar:$ANDROID_JAR" TlsCheckKt "https://localhost:$TLS_PORT" \
        app/src/main/assets/endpoints.json
else
    echo "ANDROID_JAR não definido: verificação de certificado ignorada."
fi
