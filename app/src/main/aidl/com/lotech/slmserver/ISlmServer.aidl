package com.lotech.slmserver;

interface ISlmServer {
    String generateResponse(String prompt);
    List<String> listAvailableModels();
    String getDefaultModel();
    boolean loadModel(String modelName);
    String generateResponseWithModel(String prompt, String modelName);
}
