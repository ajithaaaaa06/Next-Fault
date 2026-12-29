package com.nextfault.copilot.model;

public record Incident(String linkId, String link, String start, String end, String type,
                       String severity, int samples, boolean active) { }
