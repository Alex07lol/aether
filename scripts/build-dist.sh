#!/usr/bin/env bash
# Assembles a standalone Aether client runtime in dist/AetherClient from the dev environment's
# resolved dependencies, Minecraft's own client jar, the Ornithe intermediary mappings, the
# asset index Loom already downloaded, and the built mod jar.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJECT="$ROOT/aether-fabric"
DIST="$ROOT/dist/AetherClient"
GRADLE_CACHE="${HOME}/.gradle/caches"

CP_LIST="/tmp/aether-runtime-cp.txt"
NATIVES_LIST="/tmp/aether-natives.txt"
echo "resolving runtime classpath..."
( cd "$PROJECT" && JAVA_HOME="${JAVA_HOME:?set JAVA_HOME}" bash ./gradlew -q remapJar printRuntimeClasspath ) > "$CP_LIST"
# Resolve the runtime mods so they are present in the Gradle cache for staging below.
( cd "$PROJECT" && JAVA_HOME="${JAVA_HOME:?set JAVA_HOME}" bash ./gradlew -q printAetherRuntimeMods > /dev/null )
( cd "$PROJECT" && JAVA_HOME="${JAVA_HOME:?set JAVA_HOME}" bash ./gradlew -q printAetherNatives ) > "$NATIVES_LIST"

# Rebuilding replaces the runtime but keeps what the player owns.
KEEP="$(mktemp -d)"
for item in saves config options.txt servers.dat aether-launcher.json aether-launcher.properties; do
    [ -e "$DIST/$item" ] && cp -r "$DIST/$item" "$KEEP/"
done
rm -rf "$DIST"
mkdir -p "$DIST/lib" "$DIST/natives" "$DIST/mods" "$DIST/assets"
for item in "$KEEP"/*; do
    [ -e "$item" ] && cp -r "$item" "$DIST/"
done
rm -rf "$KEEP"

echo "copying runtime jars..."
while IFS= read -r jar; do
    jar="${jar%$'\r'}"
    # Gradle prints Windows paths; bash needs the MSYS form to see them.
    path="$(cygpath -u "$jar" 2>/dev/null || printf '%s' "$jar")"
    [ -f "$path" ] || continue
    case "$path" in
        *minecraft-merged*|*dev-launch-injector*|*-sources.jar) continue ;;
    esac
    cp "$path" "$DIST/lib/"
done < "$CP_LIST"

echo "adding the game jar and intermediary mappings..."
# The merged jar, not the client-only one: the Ornithe intermediary mappings are generated
# against the merged jar, and the client-only jar remaps into classes that fail to link.
cp "$GRADLE_CACHE/fabric-loom/1.8.9/minecraft-merged.jar" "$DIST/lib/minecraft-1.8.9.jar"
cp "$GRADLE_CACHE/modules-2/files-2.1/net.ornithemc/calamus-intermediary-gen2/1.8.9/"*"/calamus-intermediary-gen2-1.8.9-v2.jar" \
   "$DIST/lib/"

echo "extracting LWJGL natives..."
LWJGL_NATIVES_JAR="$(grep -m1 'lwjgl-platform-2.9.3-natives-windows.jar' "$NATIVES_LIST" | tr -d '\r')"
case "$LWJGL_NATIVES_JAR" in
    /*) LWJGL_NATIVES_WIN="$(cygpath -w "$LWJGL_NATIVES_JAR")" ;;
    *) LWJGL_NATIVES_WIN="$LWJGL_NATIVES_JAR" ;;
esac
NATIVES_TMP="$DIST/natives/.extract"
rm -rf "$NATIVES_TMP"
mkdir -p "$NATIVES_TMP"
( cd "$NATIVES_TMP" && jar xf "$LWJGL_NATIVES_WIN" )
find "$NATIVES_TMP" -type f -exec cp {} "$DIST/natives/" \;
rm -rf "$NATIVES_TMP"

echo "copying assets..."
cp -r "$GRADLE_CACHE/fabric-loom/assets/." "$DIST/assets/"
# Loom stores the index as 1.8.9-1.8.json; the game asks for the index id it is launched with.
if [ ! -f "$DIST/assets/indexes/1.8.json" ] && [ -f "$DIST/assets/indexes/1.8.9-1.8.json" ]; then
    cp "$DIST/assets/indexes/1.8.9-1.8.json" "$DIST/assets/indexes/1.8.json"
fi

echo "copying the mod..."
cp "$PROJECT/build/libs/aether-fabric-0.1.0.jar" "$DIST/mods/"

# The Ornithe OSL stack, built against intermediary generation 2.
echo "staging the gen2 mod set..."
cached_jar() {
    find "$GRADLE_CACHE/modules-2/files-2.1/$1" -name "$2" ! -name "*-sources.jar" 2>/dev/null | head -1
}
stage_mod() {
    local src
    src="$(cached_jar "$1" "$2")"
    if [ -z "$src" ]; then
        echo "missing mod: $1 $2 (resolve the Fabric runtime first)" >&2
        exit 1
    fi
    cp "$src" "$DIST/mods/$3"
}

stage_mod net.ornithemc.osl-gen2/core             'core-0.10.0+*.jar'              osl-gen2-core-0.10.0.jar
stage_mod net.ornithemc.osl-gen2/config           'config-0.6.2+*.jar'            osl-gen2-config-0.6.2.jar
stage_mod net.ornithemc.osl-gen2/localization     'localization-0.1.1+*.jar'      osl-gen2-localization-0.1.1.jar
stage_mod net.ornithemc.osl-gen2/networking       'networking-0.10.1+*.jar'       osl-gen2-networking-0.10.1.jar
stage_mod net.ornithemc.osl-gen2/networking-impl  'networking-impl-0.2.1+*.jar'   osl-gen2-networking-impl-0.2.1.jar
stage_mod net.ornithemc.osl-gen2/resource-loader  'resource-loader-0.8.1+*.jar'   osl-gen2-resource-loader-0.8.1.jar
stage_mod net.ornithemc.osl-gen2/text-components  'text-components-0.1.0-alpha.6+*.jar' osl-gen2-text-components-0.1.0-alpha.6.jar
stage_mod net.ornithemc.osl-gen2/keybinds         'keybinds-0.3.0+*.jar'          osl-gen2-keybinds-0.3.0.jar
stage_mod net.ornithemc.osl-gen2/registries       'registries-0.1.0+*.jar'        osl-gen2-registries-0.1.0.jar
stage_mod net.ornithemc.osl-gen2/lifecycle-events 'lifecycle-events-0.6.1+*.jar'  osl-gen2-lifecycle-events-0.6.1.jar
stage_mod net.ornithemc.osl-gen2/entrypoints      'entrypoints-0.6.1+*.jar'       osl-gen2-entrypoints-0.6.1.jar
stage_mod net.ornithemc.osl-gen2/executors        'executors-0.1.0+*.jar'         osl-gen2-executors-0.1.0.jar
stage_mod net.ornithemc.osl-gen2/blocks           'blocks-0.2.0+*.jar'            osl-gen2-blocks-0.2.0.jar
stage_mod net.ornithemc.osl-gen2/items            'items-0.2.0+*.jar'             osl-gen2-items-0.2.0.jar
stage_mod net.ornithemc.osl-gen2/branding         'branding-0.4.3+*.jar'          osl-gen2-branding-0.4.3.jar
stage_mod pl.tomgirl/pylon                        'pylon-0.2.6.jar'               pylon-0.2.6.jar
stage_mod net.fabricmc/fabric-language-kotlin     'fabric-language-kotlin-1.14.4+kotlin.2.5.0.jar' fabric-language-kotlin-1.14.4+kotlin.2.5.0.jar

# Keep the experimental Vulkan backend parked until the launcher selects that profile.
# This preserves both launch modes in one install while keeping OpenGL as the safe default.
ASTATINE_JAR="$ROOT/luka-vulkan/mc1.8.9/build/libs/astatine-0.1.0+mc1.8.9.jar"
if [ -f "$ASTATINE_JAR" ]; then
    mkdir -p "$DIST/mods-disabled"
    STAGED_ASTATINE="$DIST/mods-disabled/$(basename "$ASTATINE_JAR")"
    cp "$ASTATINE_JAR" "$STAGED_ASTATINE"
    # Loom's jar task leaves processResources natives out of this published mod artifact.
    # A direct CMake rebuild can be newer than Gradle's processed resources.
    ASTATINE_BUILD="$ROOT/luka-vulkan/mc1.8.9/build"
    NATIVE_PATH=natives/windows-x64/astatine.dll
    NATIVE_ROOT="$ASTATINE_BUILD/resources/main"
    if [ "$ASTATINE_BUILD/$NATIVE_PATH" -nt "$NATIVE_ROOT/$NATIVE_PATH" ]; then
        NATIVE_ROOT="$ASTATINE_BUILD"
    fi
    if [ -f "$NATIVE_ROOT/$NATIVE_PATH" ]; then
        jar uf "$STAGED_ASTATINE" -C "$NATIVE_ROOT" "$NATIVE_PATH"
    else
        echo "Astatine Windows native missing; Vulkan launch will not work." >&2
        exit 1
    fi
else
    echo "Astatine jar not found; this distribution will offer OpenGL only." >&2
fi

# OSL gen2's registries module uses fastutil, which 1.8.9 never shipped. It is a plain library,
# so it belongs on the classpath next to the game rather than in mods/.
cp "$(cached_jar it.unimi.dsi/fastutil 'fastutil-8.5.18.jar')" "$DIST/lib/"

echo "done: $DIST"
