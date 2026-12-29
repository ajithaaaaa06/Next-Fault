package com.nextfault.copilot.model;

import java.util.List;

/** Static description of one MPLS link (same catalogue as the Python engine). */
public record Link(String id, String alias, String name, String shortName,
                   int capacityMbps, double baseLatencyMs, double baseUtil, double faultProneness) {

    public static final List<Link> ALL = List.of(
        new Link("LK-101", "A", "ISTRAC Bengaluru - SDSC SHAR Sriharikota", "Bengaluru - Sriharikota", 1000, 14.0, 0.40, 0.0042),
        new Link("LK-102", "B", "ISTRAC Bengaluru - VSSC Thiruvananthapuram", "Bengaluru - Thiruvananthapuram", 1000, 12.0, 0.36, 0.0034),
        new Link("LK-103", "C", "ISTRAC Bengaluru - SAC Ahmedabad", "Bengaluru - Ahmedabad", 622, 28.0, 0.46, 0.0050),
        new Link("LK-104", "D", "ISTRAC Bengaluru - NRSC Hyderabad", "Bengaluru - Hyderabad", 1000, 16.0, 0.38, 0.0038),
        new Link("LK-105", "E", "VSSC Thiruvananthapuram - IPRC Mahendragiri", "Thiruvananthapuram - Mahendragiri", 622, 18.0, 0.42, 0.0044),
        new Link("LK-106", "F", "SDSC SHAR Sriharikota - NRSC Hyderabad", "Sriharikota - Hyderabad", 1000, 15.0, 0.34, 0.0036));

    public static Link byId(String id) {
        for (Link l : ALL) if (l.id.equals(id)) return l;
        return null;
    }
}
