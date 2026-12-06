#!/usr/bin/env python3
"""Offline static sanity checks for the AutoMind Android project."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
errors = []

def require(condition, message):
    if not condition:
        errors.append(message)

for xml_file in ROOT.rglob('*.xml'):
    try:
        ET.parse(xml_file)
    except ET.ParseError as exc:
        errors.append(f"Invalid XML {xml_file.relative_to(ROOT)}: {exc}")

app_gradle = (ROOT / 'app/build.gradle.kts').read_text()
manifest = (ROOT / 'app/src/main/AndroidManifest.xml').read_text()
proguard = (ROOT / 'app/proguard-rules.pro').read_text()
workflow = (ROOT / '.github/workflows/build-apk.yml').read_text()
cmake = (ROOT / 'app/src/main/cpp/CMakeLists.txt').read_text()
native = (ROOT / 'app/src/main/cpp/llama-jni.cpp').read_text()

for flag in (
    '-DANDROID_STL=c++_shared', '-DLLAMA_BUILD_TESTS=OFF',
    '-DLLAMA_BUILD_EXAMPLES=OFF', '-DLLAMA_BUILD_SERVER=OFF',
    '-DLLAMA_CURL=OFF', '-DGGML_OPENMP=OFF', '-DBUILD_SHARED_LIBS=OFF'
):
    require(flag in app_gradle, f"Missing CMake argument: {flag}")

require('android:largeHeap="true"' in manifest, 'Application largeHeap is not enabled')
require('-keep class com.automind.offlineai.engine.NativeLlama' in proguard, 'NativeLlama keep rule missing')
require('-keep class com.automind.offlineai.engine.NativeGenerationCallback' in proguard, 'NativeGenerationCallback keep rule missing')
require("gradle-version: '8.7'" in workflow, 'Gradle 8.7 setup missing')
require('gradle assembleRelease' in workflow, 'Gradle build command missing')
require('--branch b4510' in workflow, 'Pinned llama.cpp tag missing')
require('llama_kv_cache_clear(g_ctx)' in native, 'KV cache reset missing before prompt evaluation')
require('CMAKE_BUILD_TYPE' in cmake, 'Native engine must be forced to an optimised build')
require('validateGguf' in (ROOT / 'app/src/main/java/com/automind/offlineai/data/ModelRepository.kt').read_text(), 'GGUF validation missing')
require('onDeleteSession' in (ROOT / 'app/src/main/java/com/automind/offlineai/ui/ChatScreen.kt').read_text(), 'Chat deletion UI missing')
require('onRegenerate' in (ROOT / 'app/src/main/java/com/automind/offlineai/ui/ChatScreen.kt').read_text(), 'Regenerate UI missing')
require('contextSize' in (ROOT / 'app/src/main/java/com/automind/offlineai/AutoMindViewModel.kt').read_text(), 'Context-size setting missing')
require('add_subdirectory("${LLAMA_CPP_DIR}"' in cmake, 'llama.cpp CMake subdirectory missing')

for source in ROOT.rglob('*.kt'):
    text = source.read_text()
    require(bool(text.strip()), f'Empty Kotlin source: {source.relative_to(ROOT)}')
    require(not any(marker in text for marker in ('<<<<<<<', '=======', '>>>>>>>')), f'Conflict marker in {source.relative_to(ROOT)}')

if errors:
    print('\n'.join('ERROR: ' + error for error in errors), file=sys.stderr)
    raise SystemExit(1)

print(f'PASS: parsed {len(list(ROOT.rglob("*.xml")))} XML files')
print(f'PASS: checked {len(list(ROOT.rglob("*.kt")))} Kotlin source files for emptiness/conflict markers')
print('PASS: required Gradle, CMake, manifest, R8, JNI, and feature invariants')
print('NOTE: Full Gradle/NDK compilation and device inference must still run in CI/on hardware.')
