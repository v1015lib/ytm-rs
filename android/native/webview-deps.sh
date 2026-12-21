#!/usr/bin/env bash
set -euo pipefail
mkdir -p "$1"
cd "$1"

# The preview uses the SDK tools directly. Pin and verify the Maven artifacts
# before passing any classes to javac or D8, including on cached builds.
artifact() {
    local file=$1 path=$2 digest=$3
    if [[ ! -f "$file" ]]; then
        curl -fsSL --retry 3 -o "$file.part" "https://dl.google.com/dl/android/maven2/androidx/$path"
        printf '%s  %s\n' "$digest" "$file.part" | sha256sum -c -
        mv "$file.part" "$file"
    else
        printf '%s  %s\n' "$digest" "$file" | sha256sum -c -
    fi
}

artifact webkit.aar webkit/webkit/1.15.0/webkit-1.15.0.aar \
    241c90aac937b6562592976da5cc73100538bf255000f490ed37296da1773960
artifact core.aar core/core/1.1.0/core-1.1.0.aar \
    76c7cfbe596fe3c09a6983bf1c89e889299c08ac9a3b52ce5182a088d056647e
artifact annotation.jar annotation/annotation-jvm/1.8.1/annotation-jvm-1.8.1.jar \
    9aab326d9492800991854360ac248f493ce7f7c3183519309b78ace9e240f6f6
unzip -p webkit.aar classes.jar > webkit.jar
unzip -p core.aar classes.jar > core.jar
