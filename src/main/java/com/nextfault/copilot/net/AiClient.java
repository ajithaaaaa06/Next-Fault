package com.nextfault.copilot.net;

import com.nextfault.copilot.Config;
import com.nextfault.copilot.model.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Talks to the Python Flask engine on localhost only. */
public final class AiClient {
    private final String base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public AiClient(Config cfg) {
        this.base = "http://" + cfg.aiHost + ":" + cfg.aiPort;
    }

    private JsonElement get(String path, int timeoutSec) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(timeoutSec)).GET().build();
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());
        return JsonParser.parseString(r.body());
    }

    public Health health() throws IOException, InterruptedException {
        JsonObject o = get("/api/health", 3).getAsJsonObject();
        JsonObject llm = o.getAsJsonObject("llm");
        return new Health(str(o, "phase"), str(o, "message"), o.get("ready").getAsBoolean(),
                str(o, "anomaly_model"), str(o, "forecaster"),
                llm.get("running").getAsBoolean(), llm.get("model_ready").getAsBoolean(), str(llm, "model"));
    }

    public Snapshot status() throws IOException, InterruptedException {
        JsonObject o = get("/api/status", 4).getAsJsonObject();
        List<LinkStatus> links = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("links")) {
            JsonObject l = e.getAsJsonObject();
            JsonObject lat = l.getAsJsonObject("latest");
            links.add(new LinkStatus(str(l, "link_id"), str(l, "alias"), str(l, "short_name"), str(l, "name"),
                    l.get("capacity_mbps").getAsInt(), str(l, "status"),
                    l.has("forecast_available") && l.get("forecast_available").getAsBoolean(),
                    num(l, "p15"), num(l, "p30"), str(l, "risk"),
                    num(lat, "bandwidth_mbps"), num(lat, "latency_ms"), num(lat, "packet_loss_pct"),
                    num(lat, "jitter_ms"), num(lat, "utilisation"),
                    l.get("active_severity") == null || l.get("active_severity").isJsonNull() ? null : str(l, "active_severity"),
                    l.get("anomaly_type") == null || l.get("anomaly_type").isJsonNull() ? null : str(l, "anomaly_type")));
        }
        JsonObject k = o.getAsJsonObject("kpis");
        return new Snapshot(str(o, "phase"), str(o, "sim_time"), links,
                k.get("links_total").getAsInt(), k.get("links_healthy").getAsInt(), k.get("active_anomalies").getAsInt(),
                num(k, "max_risk"), str(k, "max_risk_link"), num(k, "avg_latency_ms"), num(k, "total_throughput_mbps"));
    }

    public List<Incident> incidents(int minutes, int limit) throws IOException, InterruptedException {
        JsonArray a = get("/api/anomalies?minutes=" + minutes + "&limit=" + limit, 6).getAsJsonArray();
        List<Incident> out = new ArrayList<>();
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            out.add(new Incident(str(o, "link_id"), str(o, "link"), str(o, "start"), str(o, "end"), str(o, "type"),
                    str(o, "severity"), o.get("samples").getAsInt(), o.get("active").getAsBoolean()));
        }
        return out;
    }

    /** Predicted 15-minute risk history of a link, oldest first. */
    public double[] riskHistory(String linkId, int points) throws IOException, InterruptedException {
        JsonArray a = get("/api/predictions/history?link=" + URLEncoder.encode(linkId, StandardCharsets.UTF_8)
                + "&points=" + points, 6).getAsJsonArray();
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = num(a.get(i).getAsJsonObject(), "p15");
        return out;
    }

    public AskResult ask(String question, String contextLink, int timeoutSec) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("question", question);
        if (contextLink != null && !contextLink.isBlank()) body.addProperty("link_id", contextLink);
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/ask"))
                .timeout(Duration.ofSeconds(timeoutSec))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());
        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
        return new AskResult(str(o, "answer"), str(o, "engine"), o.has("seconds") ? num(o, "seconds") : 0);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static double num(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? 0 : e.getAsDouble();
    }
}
