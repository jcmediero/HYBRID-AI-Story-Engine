from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def test_manifest_is_offline_and_backup_disabled():
    manifest = (ROOT / "android-app/app/src/main/AndroidManifest.xml").read_text()
    assert "android.permission.INTERNET" not in manifest
    assert 'android:allowBackup="false"' in manifest


def test_android_beta_targets_arm64_and_version_1():
    gradle = (ROOT / "android-app/app/build.gradle.kts").read_text()
    assert '"arm64-v8a"' in gradle
    assert '"1.1.0-alpha.1"' in gradle


def test_ui_exposes_import_load_and_local_generation():
    ui = (ROOT / "android-app/app/src/main/java/com/hybridai/storyengine/MainActivity.kt").read_text()
    assert "repository.import(uri)" in ui
    assert "engine.loadModel" in ui
    assert "engine.generate(testPrompt, EngineRole.NARRATOR)" in ui
    assert "engine.unloadModel" in ui


def test_native_bridge_clears_context_and_checks_capacity():
    native = (ROOT / "android-app/app/src/main/cpp/native-lib.cpp").read_text()
    assert "llama_memory_clear(llama_get_memory(s.context), true)" in native
    assert "llama_n_ctx(session->context)" in native
    assert "llama_n_batch(s.context)" in native


def test_cmake_never_downloads_upstream_dependencies():
    cmake = (ROOT / "android-app/app/src/main/cpp/CMakeLists.txt").read_text()
    assert "FetchContent" not in cmake
    assert "ExternalProject_Add" not in cmake
    assert 'add_subdirectory(llama.cpp EXCLUDE_FROM_ALL)' in cmake


def test_llama_cpp_revision_is_pinned_and_bootstrap_scripts_exist():
    revision = (ROOT / "android-app/app/src/main/cpp/LLAMA_CPP_REVISION.txt").read_text()
    assert "1579b02545274244eb159d204218d8dfab37baf0" in revision
    assert (ROOT / "tools/bootstrap_llama_cpp.ps1").is_file()
    assert (ROOT / "tools/bootstrap_llama_cpp.sh").is_file()


def test_cmake_fails_closed_without_real_llama_runtime():
    cmake = (ROOT / "android-app/app/src/main/cpp/CMakeLists.txt").read_text()
    assert "FATAL_ERROR" in cmake
    assert "diagnostic stub" not in cmake


def test_ci_builds_and_uploads_android_apk():
    workflow = (ROOT / ".github/workflows/android-apk.yml").read_text()
    assert "assembleDebug" in workflow
    assert "upload-artifact@v4" in workflow
    assert "1579b02545274244eb159d204218d8dfab37baf0" in workflow
