#!/bin/sh
# Gera um APK sem Gradle, para ambientes sem acesso aos repositórios Maven.
# Como o dx não converte toda a stdlib abaixo da API 26, este APK exige Android 8;
# o build do Gradle atende a partir do Android 6.
# Requer kotlinc, JDK, aapt2, dx (dalvik-exchange), zipalign e apksigner.
#   ANDROID_JAR  android.jar usado para compilar o código (API 29 ou superior)
#   RES_JAR      android.jar usado pelo aapt2, API 34 ou superior (padrão: ANDROID_JAR)
set -e
cd "$(dirname "$0")/.."
: "${ANDROID_JAR:?defina ANDROID_JAR}"
RES_JAR=${RES_JAR:-$ANDROID_JAR}
KOTLIN_HOME=${KOTLIN_HOME:-$(dirname "$(dirname "$(command -v kotlinc)")")}
DX=$(command -v dx || command -v dalvik-exchange)
main=app/src/main
out=build/apk
rm -rf "$out" && mkdir -p "$out/gen" "$out/classes" "$out/dex"
version_code=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
version_name=$(sed -n 's/^ *versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts)

aapt2 compile --dir "$main/res" -o "$out/res.zip"
sed 's/<manifest /<manifest package="com.killovsky.athena" /' "$main/AndroidManifest.xml" > "$out/AndroidManifest.xml"
aapt2 link -o "$out/base.apk" -I "$RES_JAR" --manifest "$out/AndroidManifest.xml" --java "$out/gen" \
    --min-sdk-version 26 --target-sdk-version 35 --version-code "$version_code" --version-name "$version_name" \
    -A "$main/assets" "$out/res.zip"

javac -nowarn --release 8 -d "$out/classes" $(find "$out/gen" -name R.java)
kotlinc $(find "$main/java" -name '*.kt') -classpath "$ANDROID_JAR:$out/classes" -d "$out/classes" \
    -jvm-target 1.8 -no-jdk -Xlambdas=class -Xsam-conversions=class -Xstring-concat=inline

# O dx não entende o module-info multi-release que acompanha a stdlib.
cp "$KOTLIN_HOME/lib/kotlin-stdlib.jar" "$out/stdlib.jar"
zip -q -d "$out/stdlib.jar" 'META-INF/versions/*'
"$DX" --dex --min-sdk-version=26 --output="$out/dex/classes.dex" "$out/classes" "$out/stdlib.jar"
cp "$out/base.apk" "$out/unsigned.apk"
(cd "$out/dex" && zip -q ../unsigned.apk classes.dex)
zipalign -f 4 "$out/unsigned.apk" "$out/aligned.apk"

keystore=build/debug.keystore
[ -f "$keystore" ] || keytool -genkeypair -keystore "$keystore" -storepass android -keypass android \
    -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Athena Debug" 2>/dev/null
apksigner sign --ks "$keystore" --ks-pass pass:android --out build/athena-debug.apk "$out/aligned.apk"
echo "APK: build/athena-debug.apk"
