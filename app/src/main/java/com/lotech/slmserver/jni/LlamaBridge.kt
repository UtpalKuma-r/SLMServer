package com.lotech.slmserver.jni

interface TokenCallback {
    fun onToken(token: String)
}

object LlamaBridge {
    init {
        System.loadLibrary("llama-jni")
    }

    /**
     * Initializes the native llama context and returns a pointer (as Long) to the context.
     * Returns 0 if initialization fails.
     */
    external fun initContext(modelPath: String): Long

    /**
     * Runs text generation using the native llama context and streams tokens back to the callback.
     * Returns the full generated response string.
     */
    external fun generate(contextPtr: Long, prompt: String, callback: TokenCallback?): String

    /**
     * Frees the native llama context.
     */
    external fun freeContext(contextPtr: Long)

    /**
     * Retrieves the active LLM backend and GPU utilization status from native layer.
     */
    external fun getBackendInfo(): String
}
