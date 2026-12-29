# NEXT FAULT

**Air-Gapped Predictive Copilot for Secure MPLS Operations**

A fully **local** AI copilot for MPLS network operations. It watches live link telemetry,
**detects anomalies** (Isolation Forest), **predicts faults 15 / 30 minutes ahead** (LSTM) and lets the
operator **ask questions in plain English** (Llama 3 through Ollama). No cloud, no internet, no data leaves the PC.

![dashboard](docs/dashboard.png)

## How it matches your presentation

| Layer (from the slides) | What is in this project |
|---|---|
| Layer 1 - Data | A six-router Nokia SR Linux ring in `containerlab/` supplies live interface counters and active link probes to **MySQL**; the Java simulator remains available as a standalone mode |
| Layer 2 - AI engine | `ai_engine/` - Python **Flask REST API on localhost:5000**, **Isolation Forest** (scikit-learn), **LSTM** (Keras/TensorFlow), models exported with joblib / .keras |
| Layer 3 - Presentation | Java **Swing** dashboard + **JFreeChart** live graphs, fault-probability gauges, anomaly table, natural-language chat |
| NL queries | `ai_engine/copilot.py` -> **Ollama + Llama 3**, with selected-link context and a built-in rules fallback that reports why local inference was unavailable |
| Air-gap demo | The header badge tries to reach the internet; turn Wi-Fi off and it turns green **AIR-GAPPED** while everything keeps working |

## What you need installed (one time)

1. **JDK 17 or newer**  (check: `java -version`)
2. **Maven**  (check: `mvn -v`)  - or just use the VS Code "Extension Pack for Java", which can build Maven projects
3. **Python 3.9 - 3.12**  (check: `python --version`)
4. **MySQL Server** running on `localhost:3306`
5. **WSL 2 Ubuntu-20.04**, native Docker Engine and Containerlab (not Docker Desktop's engine)
6. *(optional)* **Ollama** + Llama 3:  install Ollama, then run `ollama pull llama3`

> The first run needs internet only to download Maven / pip packages. After that the app never needs it.

## MySQL configuration

Copy `config.properties.example` to `config.properties`, then set the local database and Containerlab
credentials. Both the Java dashboard and Python engine read the local file; `.gitignore` keeps it out
of Git. Never commit credentials.

The database `mpls_copilot` and all tables are created automatically on first start (`database/schema.sql` is just for reference).

## Run it

1. Open this folder in VS Code (`File > Open Folder`). Install the suggested extensions if asked.
2. Double-click `run-containerlab.bat` to deploy the SR Linux lab using Ubuntu-20.04 in WSL.
   The first deploy pulls the SR Linux image. Containerlab gNMI ports are bound to localhost.
   Use `stop-containerlab.bat` to stop the lab.
3. **Start the AI engine** - Terminal > Run Task > **1. Start AI engine**
   (or double-click `run-ai-engine.bat` on Windows / run `./run-ai-engine.sh`).
   In simulator mode, first start creates a Python virtual environment, installs packages, generates initial
   training history, and trains the models. In Containerlab mode, it does not seed synthetic telemetry and
   waits for live samples before fitting the anomaly detector.
4. **Start the dashboard** - Terminal > Run Task > **2. Start dashboard**
   (or `run-dashboard.bat` / `./run-dashboard.sh`, or open `Main.java` and press the **Run** button).

## Demo script (2 minutes)

1. Select links A-F and watch live router interface counters and ping probes update.
2. Take down an interface in SR Linux to observe the link probe loss and alerts, then restore it.
3. Ask the copilot: **"Why is Link A degrading?"**  or **"Show me top anomalies for the last 6 hours"**.
4. **Turn Wi-Fi off** - the badge turns green `AIR-GAPPED` and nothing stops working. That is your differentiator.

Link aliases: Link A = LK-101 ... Link F = LK-106. The standalone simulator can be selected with
`telemetry.source=simulator`; its `sim.tick_seconds` and `sim.minutes_per_tick` settings apply only in that mode.

## Optional upgrades

* **Real LSTM**: the engine runs without TensorFlow using a Gradient-Boosting forecaster (shown in the sidebar as
  "LSTM fallback"). To switch to the Keras LSTM: `pip install -r ai_engine/requirements-lstm.txt` inside `.venv`, restart the engine.
* **Llama 3**: start Ollama (`ollama serve`) and `ollama pull llama3`. The header badge shows `LLM llama3` when ready.
  Change the model in `config.properties` (`ollama.model`).
* Re-train on fresh data: `POST http://localhost:5000/api/retrain`.

## Folder map

```
config.properties        <- MySQL login + ports (shared by Java and Python)
containerlab/            <- six-node Nokia SR Linux ring topology
run-containerlab.bat     <- deploy Containerlab from Ubuntu-20.04 in WSL
stop-containerlab.bat    <- stop the Containerlab lab
pom.xml                  <- Maven (JDBC, JFreeChart, Gson)
database/schema.sql      <- tables: links, telemetry, anomalies, predictions, query_log
src/main/java/...        <- Swing dashboard, telemetry simulator, JDBC layer, REST client
ai_engine/               <- Flask API, Isolation Forest, LSTM, copilot, data seeding
.vscode/                 <- run tasks + launch configs
```

## Troubleshooting

* **"Could not connect to MySQL"** - start MySQL, and check `db.user` / `db.password` in `config.properties`.
* **Header shows `AI ENGINE offline`** - the Python engine is not running (step 2) or still training.
* **`mvn` not found** - install Maven, or in VS Code open `Main.java` and use the Run button (Java extension handles Maven).
* **Port 5000 busy** - change `ai.port` in `config.properties`.
* **TensorFlow install fails** - ignore it; the Gradient-Boosting fallback needs no TensorFlow.
* **Containerlab deploy fails** - deploy from Ubuntu-20.04 using its native Docker Engine, not Docker Desktop's WSL integration.

## Honest notes

* In standalone simulator mode, telemetry is **simulated** (normal -> early warning -> fault -> recovery). Model metrics in
  `ai_engine/models/meta.json` then describe the simulation, not a real network.
* Containerlab mode polls live SR Linux counters and active pings from a six-node L3 ring; it is not configured for MPLS label forwarding.
  Each link probe sends 120 full-size (1400-byte) ICMP packets at a 10 ms interval, creating a bounded active-probe load of about
  1.1 Mbps per link during the burst; time-averaged counter readings are lower and depend on the collection cadence. This is diagnostic
  probe traffic, not representative user traffic. Containerlab telemetry, anomaly results, and prediction history are source-tagged
  and isolated from simulator history. The Containerlab forecaster remains unavailable until enough real fault and normal examples
  have been observed; 15 / 30-minute labels use telemetry timestamps rather than assuming a fixed probe interval. It does not train
  from synthetic history or report an untrained zero-risk forecast.
