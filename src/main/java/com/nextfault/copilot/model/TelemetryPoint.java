package com.nextfault.copilot.model;

import java.time.LocalDateTime;

public record TelemetryPoint(String linkId, LocalDateTime ts, double bandwidthMbps, double latencyMs,
                             double packetLossPct, double jitterMs) { }
