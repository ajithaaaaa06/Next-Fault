package com.nextfault.copilot.model;

public record Health(String phase, String message, boolean ready, String anomalyModel, String forecaster,
                     boolean llmRunning, boolean llmReady, String llmModel) { }
