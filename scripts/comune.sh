# Parti usate da più script. Si carica con "source".
cd "$(dirname "${BASH_SOURCE[0]}")/.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
# Il Java predefinito può essere un'altra versione, o solo un runtime senza compilatore.
jdk=/usr/lib/jvm/java-21-openjdk-amd64
if [ -x "$jdk/bin/javac" ]; then
    export JAVA_HOME="$jdk"
fi
version=$(sed -n 's/^ *versionName = "\([0-9][0-9.]*\)"$/\1/p' app/build.gradle.kts)
if [ -z "$version" ]; then
    echo "Non trovo versionName in app/build.gradle.kts." >&2
    exit 1
fi
apk="dist/ascoltario-$version.apk"
