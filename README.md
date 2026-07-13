# SLMServer for Android

**SLMServer** is a high-performance, on-device Small Language Model (SLM) manager and background inference service provider for Android devices. Powered by native `llama.cpp` JNI bindings with **Vulkan GPU acceleration**, SLMServer allows users and external Android client applications to run quantized GGUF language models completely offline, with maximum throughput and minimal power consumption.

---

## Key Features

1. **Vulkan GPU & APU Hardware Acceleration**
   - Built on `llama.cpp` with `GGML_VULKAN=ON` via the Android NDK.
   - Offloads matrix math to on-device GPUs (e.g., ARM Mali-G68 on MediaTek Dimensity 1080, Qualcomm Adreno GPUs), boosting generation speed from `< 1 token/sec` on pure CPU to **15+ tokens/sec** on supported hardware.
   - Automatically falls back to multi-threaded CPU execution when GPU offloading is not supported.

2. **Synchronous AIDL Background Service (`ISlmService`)**
   - Exposes an Android Interface Definition Language (AIDL) contract for third-party or local client apps on the same device.
   - Client applications can bind to `com.lotech.slmserver.service.SlmService` and perform high-speed, synchronous text generation (`generateText`) with full model parameter control.

3. **Dynamic Memory & Lifecycle Control**
   - **Idle-Unload Timer**: Automatically unloads heavy GGUF models from system RAM after a configurable period of inactivity to prevent battery and memory drain.
   - **Persistent Foreground Service**: Keeps the inference engine active across background operations with a custom multi-action notification (`STOP` / `KILL`) for immediate lifecycle management.

4. **Real-Time System Resource Monitoring**
   - **Live CPU Usage**: Measures actual system CPU utilization in real-time by parsing `/proc/stat`.
   - **Live RAM Consumption**: Tracks active memory footprint and system RAM availability using `Debug.getMemoryInfo()` and model memory estimation overhead.

5. **Jetpack Compose Material 3 Dashboard & Playground**
   - Modern, edge-to-edge dark-mode UI built with **Jetpack Compose Material 3** and **Navigation 3**.
   - **Adaptive Layouts**: Uses `Material 3 Adaptive` dual-pane layouts optimized for both smartphones and large-screen devices/tablets.
   - **Interactive Chat Playground**: Select, load, and test chat models in real-time with customizable system prompts and generation parameters.

---

## Tech Stack

- **Core & Native Layer**: Kotlin, Android NDK (C++17), and `llama.cpp` Vulkan/JNI bindings (`CMake`).
- **Shader Compiler**: Dynamic Vulkan `glslc` SPIR-V shader compilation via Android NDK shader-tools.
- **UI Framework**: Jetpack Compose Material 3, Navigation 3, and Material 3 Adaptive.
- **Asynchronous & Concurrency**: Kotlin Coroutines & `StateFlow` for reactive UI updates and log streaming.
- **Persistence**: Room Database & DataStore for GGUF model metadata and settings.

---

## How to Use

### 1. Prerequisites
- **Android Studio**: Ladybug / Meerkat (or newer) recommended.
- **Android NDK**: Version `28.0+` (Side by side) installed via SDK Manager (`NDK/shader-tools` required for Vulkan shader compilation).
- **Min SDK**: API Level 28 (`Android 9.0 Pie`) or higher (required for `vkGetPhysicalDeviceFeatures2`).

### 2. Cloning the Repository
This project uses Git submodules (`llama.cpp`, `Vulkan-Headers`, `SPIRV-Headers`). Clone the repository recursively:

```bash
git clone --recursive https://github.com/UtpalKumar/SLMServer.git
cd SLMServer
```

*If you already cloned without `--recursive`, initialize and fetch submodules:*
```bash
git submodule update --init --recursive
```

### 3. Building and Running
1. Open the project in **Android Studio**.
2. Sync Gradle dependencies. Android Studio will automatically invoke CMake and compile `libllama-jni.so` alongside the Vulkan shaders.
3. Build using Gradle CLI or run directly on a physical Android device or emulator (`arm64-v8a` or `x86_64`):
   ```bash
   ./gradlew assembleDebug
   ```
4. Install the generated APK (`app/build/outputs/apk/debug/app-debug.apk`) on your target Android device.

### 4. Loading & Testing Models
1. Download a quantized GGUF model file to your Android device (e.g., `gemma-2-2b-it-Q4_K_M.gguf`, `qwen2.5-1.5b-instruct-q4_k_m.gguf`).
2. Open **SLMServer** on your device and navigate to **Models -> Import GGUF**.
3. Select the `.gguf` file from your local storage.
4. Tap **Load Model** to initialize the Vulkan engine (using `n_gpu_layers = 99` by default for maximum GPU offloading).
5. Switch to the **Playground** tab to interact with your loaded model in real-time.

### 5. Integrating with External Client Apps via AIDL
To call `SLMServer` from another Android application on the same device:

1. Copy `ISlmService.aidl` from `app/src/main/aidl/com/lotech/slmserver/aidl/ISlmService.aidl` into your client project under `src/main/aidl/com/lotech/slmserver/aidl/ISlmService.aidl`.
2. Bind to the service explicitly:
   ```kotlin
   val intent = Intent().apply {
       setClassName("com.lotech.slmserver", "com.lotech.slmserver.service.SlmService")
   }
   bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
   ```
3. Invoke `generateText` synchronously across the IPC boundary:
   ```kotlin
   val response = slmService?.generateText("Explain quantum computing in one sentence.", 128, 0.7f)
   ```

---

## How to Contribute

We welcome contributions from developers, researchers, and AI enthusiasts! To contribute:

1. **Fork the Repository** and clone your fork locally (`--recursive`).
2. **Create a Feature Branch**:
   ```bash
   git checkout -b feature/amazing-new-feature
   ```
3. **Make Your Changes**:
   - Ensure all new Kotlin code follows official Android guidelines and idioms.
   - For C++/JNI changes, ensure memory allocations and JNI references are cleaned up properly to prevent native leaks.
4. **Run Verification & Tests**:
   - Verify that your changes build cleanly without CMake warnings or linkage errors (`./gradlew assembleDebug`).
   - Test model loading, inference stability, and service lifecycle actions (`STOP`/`KILL`) on a physical device if touching native code.
5. **Commit and Push**:
   ```bash
   git commit -m "feat: add support for custom Vulkan layer selection"
   git push origin feature/amazing-new-feature
   ```
6. **Open a Pull Request** against the `main` branch with a clear description of the problem solved and testing steps performed.

---

## AI Contribution Rules

To ensure long-term architectural stability and high performance, human developers using coding agents (or autonomous AI assistants such as Antigravity, Claude, Copilot, or Cursor) MUST adhere to the following **AI Contribution Rules** when submitting code:

1. **Architectural Separation of Concerns**
   - **Do not bypass the AIDL Service Layer**: UI components and external modules must interact with the inference engine through `LlamaManager` or `SlmService`. Never invoke raw JNI methods directly from Jetpack Compose composables or ViewModels.
   - Maintain the clear boundary: `C++ (llama.cpp)` &harr; `JNI (llama-jni.cpp)` &harr; `Kotlin (LlamaManager.kt)` &harr; `Service (SlmService.kt)` &harr; `UI (Compose) / AIDL Clients`.

2. **JNI & Native Memory Safety**
   - Every JNI string or array allocated (`GetStringUTFChars`, `NewStringUTF`, etc.) **MUST** have a corresponding release call (`ReleaseStringUTFChars`, `DeleteLocalRef`).
   - Never leak native memory or `llama_context` / `llama_model` pointers. Always ensure `ggml_free` and model unload routines execute cleanly during service destruction or model switching.

3. **Vulkan & CMake Dynamic Build Compatibility**
   - Do not hardcode absolute host machine paths (e.g., `/Users/username/...` or `/home/utpal/...`) inside `CMakeLists.txt` or `.gradle.kts` files.
   - Always use dynamic NDK variable resolution (`CMAKE_ANDROID_NDK` or `ENV{ANDROID_NDK_ROOT}`) when referencing build tools such as `glslc` or Vulkan SDK headers.
   - Ensure compatibility across both `arm64-v8a` and `x86_64` ABIs.

4. **Jetpack Compose UI & Adaptive Best Practices**
   - Always use Material 3 design tokens (`MaterialTheme.colorScheme.*`, `MaterialTheme.typography.*`) instead of hardcoded hex colors or non-standard typography.
   - Maintain edge-to-edge support (`Scaffold` inner padding and system window insets).
   - Ensure layouts work seamlessly across dual-pane / adaptive breakpoints (`WindowSizeClass`), avoiding hardcoded widths or heights that break foldable or tablet views.

5. **Documentation Integrity & Minimal Diffs**
   - Preserve all existing comments, docstrings, and copyright notices unless specifically modifying the underlying logic they describe.
   - Keep pull requests and automated refactors strictly focused on the requested task without introducing unnecessary style changes across unrelated files.

---

## License

This project is licensed under the **MIT License**. See the [LICENSE](LICENSE) file for full details.
