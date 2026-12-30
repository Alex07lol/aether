#!/usr/bin/env sh
# =============================================================================
# Aether core verification.
#
# Compiles the Minecraft-free core of the client and every plain-main() test class
# against it, then runs them. It is the check that works on any JDK 8+ and with no
# network, which makes it the one to run while working on the configuration, keybind,
# HUD and renderer-selection layers.
#
# The adapter (dev.aether.forge189 / gui / menu, and the GL-backed ui classes) is NOT
# compiled here: it needs the ForgeGradle MCP-remapped classpath. `scripts/verify.sh`
# covers that, with a JDK 8 toolchain.
#
# Usage: scripts/core-check.sh [path-to-jdk]
# =============================================================================
set -eu

cd "$(dirname "$0")/.."

if [ -n "${1:-}" ]; then
    export JAVA_HOME="$1"
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA="$JAVA_HOME/bin/java"
else
    JAVAC="javac"
    JAVA="java"
fi

OUT="${TMPDIR:-/tmp}/aether-core"
TESTS="${TMPDIR:-/tmp}/aether-tests"
rm -rf "$OUT" "$TESTS"
mkdir -p "$OUT" "$TESTS"

echo "== compiling the Minecraft-free core =="
# `ui` is listed file by file because the rest of that package draws through GL.
{
    find src/main/java/dev/aether/animation src/main/java/dev/aether/config \
         src/main/java/dev/aether/cosmetic src/main/java/dev/aether/event \
         src/main/java/dev/aether/fairplay src/main/java/dev/aether/graphics \
         src/main/java/dev/aether/hud src/main/java/dev/aether/input \
         src/main/java/dev/aether/keybind src/main/java/dev/aether/module \
         src/main/java/dev/aether/platform src/main/java/dev/aether/rendering \
         src/main/java/dev/aether/runtime src/main/java/dev/aether/screenshot \
         src/main/java/dev/aether/theme src/main/java/dev/aether/waypoint \
         -name '*.java' 2>/dev/null
    echo src/main/java/dev/aether/ui/GuiSection.java
    echo src/main/java/dev/aether/ui/ModuleSearch.java
    echo src/main/java/dev/aether/ui/CommandPalette.java
    echo src/main/java/dev/aether/AetherClient.java
    echo src/main/java/dev/aether/performance/CullRules.java
    find src/main/java/dev/aether/video -name "*.java"
} > "$OUT/sources.txt"

# --release 8 is the project's real source level; older JDKs that lack it fall back.
if ! "$JAVAC" --release 8 -Xlint:-options -encoding UTF-8 -d "$OUT" "@$OUT/sources.txt" 2>"$OUT/javac.log"; then
    if grep -q "invalid flag: --release" "$OUT/javac.log"; then
        "$JAVAC" -source 1.8 -target 1.8 -Xlint:-options -encoding UTF-8 -d "$OUT" "@$OUT/sources.txt"
    else
        cat "$OUT/javac.log" >&2
        exit 1
    fi
fi

echo "== compiling the tests =="
find src/test/java -name '*.java' | grep -v '/forge189/' | grep -v '/gui/' > "$OUT/tests.txt"
"$JAVAC" --release 8 -Xlint:-options -encoding UTF-8 -cp "$OUT" -d "$TESTS" "@$OUT/tests.txt" 2>/dev/null \
    || "$JAVAC" -source 1.8 -target 1.8 -Xlint:-options -encoding UTF-8 -cp "$OUT" -d "$TESTS" "@$OUT/tests.txt"

echo "== running the self tests =="
FAILED=0
COUNT=0
for class in $(find "$TESTS" -name '*Test.class' | grep -v '\$' | sort); do
    name=$(echo "$class" | sed "s|^$TESTS/||; s|/|.|g; s|\.class$||")
    COUNT=$((COUNT + 1))
    if ! "$JAVA" -cp "$OUT:$TESTS" "$name"; then
        echo "FAILED: $name" >&2
        FAILED=1
    fi
done

if [ "$COUNT" -eq 0 ]; then
    echo "FAIL: no test classes were found" >&2
    exit 1
fi

if [ "$FAILED" -ne 0 ]; then
    echo "core-check: $COUNT test classes ran, at least one failed" >&2
    exit 1
fi

echo "core-check: $COUNT test classes passed"
