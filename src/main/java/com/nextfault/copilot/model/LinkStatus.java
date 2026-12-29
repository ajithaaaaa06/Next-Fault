package com.nextfault.copilot.model;

/** Live status of one link as reported by the AI engine. */
public record LinkStatus(String linkId, String alias, String shortName, String name, int capacity,
                         String status, boolean forecastAvailable, double p15, double p30, String risk,
                         double bandwidth, double latency, double loss, double jitter, double util,
                         String activeSeverity, String anomalyType) { }
