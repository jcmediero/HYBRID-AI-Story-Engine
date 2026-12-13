from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
checks = []
def check(name, condition):
    checks.append((name, bool(condition)))

manifest = (ROOT / "android-app/app/src/main/AndroidManifest.xml").read_text()
gradle = (ROOT / "android-app/app/build.gradle.kts").read_text()
cmake = (ROOT / "android-app/app/src/main/cpp/CMakeLists.txt").read_text()
native = (ROOT / "android-app/app/src/main/cpp/native-lib.cpp").read_text()
ui = (ROOT / "android-app/app/src/main/java/com/hybridai/storyengine/MainActivity.kt").read_text()

check("Manifest sin permiso INTERNET", "android.permission.INTERNET" not in manifest)
check("Backups Android desactivados", 'android:allowBackup="false"' in manifest)
check("ABI arm64-v8a", '"arm64-v8a"' in gradle)
check("Versionado runtime 1.1", '"1.1.0-alpha.1"' in gradle)
check("CMake enlaza llama.cpp local", 'add_subdirectory(llama.cpp' in cmake)
check("Sin descarga automática CMake", "FetchContent" not in cmake and "ExternalProject_Add" not in cmake)
check("CMake bloquea compilación sin runtime real", "FATAL_ERROR" in cmake and "diagnostic stub" not in cmake)
revision = (ROOT / "android-app/app/src/main/cpp/LLAMA_CPP_REVISION.txt").read_text()
check("Revisión upstream fijada", "1579b02545274244eb159d204218d8dfab37baf0" in revision)
check("Bootstrap Windows y Unix", (ROOT / "tools/bootstrap_llama_cpp.ps1").exists() and (ROOT / "tools/bootstrap_llama_cpp.sh").exists())
check("Workflow genera APK Android", (ROOT / ".github/workflows/android-apk.yml").exists())
check("UI permite importar y cargar modelos", "repository.import(uri)" in ui and "engine.loadModel" in ui)
check("UI permite probar generación", "engine.generate(testPrompt, EngineRole.NARRATOR)" in ui)
check("JNI limpia el contexto entre solicitudes", "llama_memory_clear(llama_get_memory(s.context), true)" in native)
check("JNI comprueba ventana de contexto", "tokens.size() + static_cast<size_t>(limit) > s.context_tokens" in native)

for name, ok in checks:
    print(("PASS" if ok else "FAIL") + "  " + name)

vendor = ROOT / "android-app/app/src/main/cpp/llama.cpp/CMakeLists.txt"
if not vendor.exists():
    print("PENDIENTE  Ejecuta tools/bootstrap_llama_cpp.ps1 o .sh para incorporar la revisión upstream fijada antes de compilar Android.")

failed = [name for name, ok in checks if not ok]
if failed:
    sys.exit(1)
