# Project Plan

Build SLMServer: a central local SLM manager and synchronous AIDL background server using llama.cpp bindings on Android. Includes AIDL contract, dynamic on-demand model loading/unloading, a foreground service with a multi-state notification (STOP/KILL) state machine, and a Jetpack Compose Material 3 UI for model picking, live stats, and a chat area.

## Project Brief

# Project Brief: SLMServer (MVP)

SLMServer is an on-device Small Language Model (SLM) manager and background service provider for Android. It allows users and external applications to run efficient, secure, and fully offline text-generation models (in GGUF format) locally on Android devices.

---

## Features

1. **AIDL Synchronous Background Service**  
   Provides an Android Interface Definition Language (AIDL) API interface allowing other client apps on the device to perform synchronous, high-throughput text generation queries using the loaded SLM.

2. **On-Device GGUF Inference (llama.cpp)**  
   Integrates low-level native `llama.cpp` bindings to load and execute quantized GGUF models on-device, maximizing CPU/GPU performance while remaining 100% offline.

3. **Dynamic Memory & Lifecycle Management**  
   Implements an intelligent idle timer to automatically unload heavy models from RAM when not in use, coupled with a persistent foreground service and a multi-action notification (STOP/KILL) for absolute control over model life cycles.

4. **Adaptive Monitoring & Chat Playground**  
   A comprehensive Material 3 dashboard showing live server stats (RAM, CPU, active model details) alongside a dedicated interactive playground to select, load, and test chat conversations in real-time.

---

## High-Level Tech Stack

* **Core Platform & Language**: Kotlin and Android NDK (C++) for running high-performance `llama.cpp` compilation bindings via JNI.
* **UI Framework**: Jetpack Compose following Material Design 3 (M3) specifications for an energetic, modern, and dark-mode-friendly UI.
* **Navigation Strategy**: **Jetpack Navigation 3**, enabling state-driven, declarative navigation between screens.
* **Adaptive Strategy**: **Compose Material Adaptive** layout library, ensuring a responsive user experience optimized across smartphones, foldables, and tablets (using dual-pane layouts for model list and details/chat playground where appropriate).
* **Asynchronous Execution**: Kotlin Coroutines & Flows for non-blocking UI updates, native log streams, and reactive state monitoring.
* **Background Processing**: Android Foreground Service to maintain active model memory and process AIDL-bound requests reliably.

## Implementation Steps

### Task_1_AIDL_And_Foreground_Service: Define the AIDL contract for SLM text generation, and implement a persistent Foreground Service with idle-unload timer and STOP/KILL actions in a custom notification.
- **Status:** COMPLETED
- **Acceptance Criteria:**
  - AIDL interface compiled and accessible
  - Foreground service starts and displays persistent notification
  - STOP and KILL buttons trigger correct service/process lifecycle states
  - Idle-unload timer unloads model on timeout
- **StartTime:** 2026-07-11 01:22:03 IST

### Task_2_Native_Llama_Cpp_JNI: Integrate llama.cpp via Android NDK and JNI. Set up CMakeLists.txt, load llama.cpp (or a lightweight binding), and implement Kotlin-JNI bridge methods to load, run inference, and unload GGUF models.
- **Status:** COMPLETED
- **Acceptance Criteria:**
  - CMake and C++ compilation completes successfully during Gradle build
  - JNI bridge is initialized and links successfully with Kotlin layer
  - Native llama.cpp context can be loaded, run, and unloaded without native memory leaks or crashes

### Task_3_Model_Management_And_Stats: Create model metadata tracking using Room/DataStore and implement system performance metrics (CPU, RAM usage) provider.
- **Status:** COMPLETED
- **Acceptance Criteria:**
  - Room database stores and queries GGUF model files metadata
  - GGUF model files can be imported from local storage
  - System API wrapper accurately measures CPU/RAM consumption and streams stats

### Task_4_Adaptive_M3_Playground_UI: Build Jetpack Compose Material 3 UI using Navigation 3 and Adaptive layouts, featuring full edge-to-edge display, system stats monitor, and chat playground.
- **Status:** COMPLETED
- **Acceptance Criteria:**
  - Dual-pane adaptive layout works on both phones and tablets
  - Chat playground supports real-time text generation from the service
  - Material 3 themes (light/dark) and edge-to-edge are fully integrated

### Task_5_Run_And_Verify: Run the compiled application, verify AIDL client interaction, test model loading/unloading, check performance under heavy loads, and run existing tests.
- **Status:** COMPLETED
- **Acceptance Criteria:**
  - Application builds and runs successfully on device/emulator
  - No crashes or leaks occur during heavy text generation workloads
  - AIDL interface verified via test client or internal playground
  - All existing tests pass


