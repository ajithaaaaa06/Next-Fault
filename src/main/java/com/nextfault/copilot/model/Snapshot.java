package com.nextfault.copilot.model;

import java.util.List;

public record Snapshot(String phase, String simTime, List<LinkStatus> links,
                       int total, int healthy, int activeAnomalies, double maxRisk, String maxRiskLink,
                       double avgLatency, double throughput) { }
