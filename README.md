# NEXT FAULT

**Air-Gapped Predictive Copilot for Secure MPLS Operations**

NEXT FAULT is a local network operations demonstrator. A Java Swing desktop dashboard reads link telemetry and AI results from a local MySQL database and a Python Flask service. The service detects unusual telemetry, produces fault forecasts when its training data is sufficient, and answers operator questions with local Ollama inference or a built-in rules fallback.

![NEXT FAULT dashboard](docs/dashboard.png)

> **Lab scope:** The included Containerlab topology is a six-router Nokia SR Linux **Layer 3 ring**. It provides live counters and diagnostic ICMP probes, but it does not forward MPLS labels or generate representative user traffic. The dashboard and data model are designed for secure MPLS operations; the current lab is a telemetry demonstrator.

## What the project does

- Presents network overview, link directory, topology, live telemetry, predictions, alerts, incident history, copilot, and settings as separate dashboard pages.
- Shows bandwidth, latency, packet loss, jitter, link state, active anomalies, and forecast availability.
- Supports two telemetry sources:
  - `simulator`: Java-generated telemetry with repeatable fault scenarios.
  - `containerlab`: counters and bounded ping probes collected from the local SR Linux lab.
- Uses an Isolation Forest for anomaly scoring. The forecaster is a local Gradient Boosting model by default, with an optional Keras LSTM.
- Keeps Containerlab measurements and their derived alerts and predictions separate from simulator records.
- Uses Ollama and a locally installed Llama model when available; the rules copilot remains available when Ollama or the selected model is offline.

## Architecture at a glance

The desktop app and AI service communicate over localhost. MySQL is the shared source of telemetry and analysis history; Containerlab and Ollama are optional local integrations.

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart TD
    subgraph desktop["Desktop application"]
        operator["Network operator"]
        dashboard["Java Swing dashboard"]
        jdbc["JDBC telemetry access"]
        simulator["Optional Java simulator"]
    end
    subgraph service["Local AI service"]
        api["Python Flask REST API"]
        worker["Collector and analysis worker"]
        models["Anomaly and forecast models"]
        copilot["Rules and local LLM copilot"]
        collector["Containerlab telemetry collector"]
    end
    subgraph storage["Data storage"]
        mysql[("MySQL")]
    end
    subgraph local["Local integrations"]
        lab["Containerlab on WSL"]
        routers["Six Nokia SR Linux routers"]
        ollama["Optional Ollama and Llama 3"]
        publicdns["Public DNS reachability targets"]
    end

    operator -->|"operates"| dashboard
    dashboard -->|"HTTP JSON requests"| api
    api -->|"status and chat responses"| dashboard
    dashboard -->|"reads chart samples"| jdbc
    simulator -->|"writes simulated samples"| jdbc
    jdbc -->|"reads or writes telemetry"| mysql
    api -->|"requests retraining"| models
    worker -->|"publishes in-memory status"| api
    worker -->|"trains and scores"| models
    worker -->|"stores telemetry and results"| mysql
    worker -->|"requests live collection"| collector
    collector -->|"uses gNMI and diagnostic pings"| routers
    lab -->|"hosts the lab nodes"| routers
    collector -->|"returns live measurements"| worker
    api -->|"routes operator questions"| copilot
    copilot -->|"reads telemetry and incidents"| mysql
    copilot -->|"optional local inference"| ollama
    dashboard -->|"checks TCP reachability only"| publicdns
```

See the [detailed architecture and component relationships](.github/modernize/assessment/engines/facts/architecture-diagram.md) for layer descriptions and component responsibilities.

## Technology stack

| Layer | Technology | Version | Purpose |
|---|---|---:|---|
| Desktop | Java and Swing | Java 17+ | Multi-page operator dashboard |
| Charts | JFreeChart | 1.5.5 | Live telemetry visualizations |
| Desktop REST client | Java HttpClient and Gson | Gson 2.10.1 | Local Flask API communication |
| Desktop persistence | MySQL Connector/J | 8.3.0 | Simulator writes and chart reads |
| AI service | Python and Flask | Python 3.9-3.12; Flask 3+ | Local HTTP API and background analysis |
| Anomaly detection | scikit-learn Isolation Forest | scikit-learn 1.4+ | Outlier scoring |
| Forecasting | scikit-learn Gradient Boosting | scikit-learn 1.4+ | Default local 15/30-minute forecaster |
| Optional forecasting | TensorFlow and Keras | Optional | LSTM forecaster |
| Telemetry lab | Containerlab and Nokia SR Linux | SR Linux 24.10 image | Six-node Layer 3 lab |
| Local copilot | Ollama and Llama 3 | Optional | On-device natural-language responses |
| Storage | MySQL | Local instance | Links, telemetry, anomalies, predictions, and query log |

Python dependency ranges are listed in [`ai_engine/requirements.txt`](ai_engine/requirements.txt); the optional TensorFlow dependencies are in [`ai_engine/requirements-lstm.txt`](ai_engine/requirements-lstm.txt). Maven dependencies and the Java entry point are defined in [`pom.xml`](pom.xml).

## Data flow and model behavior

1. In `simulator` mode, the Java telemetry simulator writes samples directly to MySQL. The Python service can create initial simulator history and train the demo models from it.
2. In `containerlab` mode, the Python collector reads SR Linux interface counters over gNMI and runs bounded diagnostic pings. The worker stores source-tagged samples in MySQL and analyzes only that source.
3. The worker scores telemetry with Isolation Forest and writes anomaly and prediction history. The Swing dashboard polls the Flask API for status, incidents, prediction history, and copilot answers; it reads chart samples from MySQL through JDBC.
4. Copilot answers use current network context. Requests go to local Ollama when the configured model is available; otherwise the local rules engine answers.

Containerlab forecasts are not trained from simulator data. A real-lab forecast stays unavailable until there are enough normal and fault-labeled windows, including multiple distinct fault episodes. The 15- and 30-minute labels use timestamps, not a presumed probe interval. During warm-up the UI displays an unavailable state rather than a synthetic or zero-risk forecast.

The schema is in [`database/schema.sql`](database/schema.sql). The Python service applies source-attribution migrations at startup. Existing records receive the simulator source by default; newly collected Containerlab records are explicitly tagged.

## Requirements

- JDK 17 or newer and Maven.
- Python 3.9-3.12.
- A local MySQL server.
- For live lab mode: WSL 2, Ubuntu-20.04, a native Docker Engine in that distribution, and Containerlab.
- Optional: Ollama with the configured model available locally.

Initial dependency and container-image downloads require network access. Runtime telemetry, database access, model inference, and Ollama requests are local. The dashboard's air-gap indicator separately attempts TCP connections to `1.1.1.1:53` and `8.8.8.8:53` every 15 seconds to check reachability. It sends no telemetry or chat content, but strict environments should account for those outbound connection attempts.

## Configure

1. Copy [`config.properties.example`](config.properties.example) to `config.properties`.
2. Set `db.user` and `db.password` for your local MySQL instance.
3. For Containerlab, keep `telemetry.source=containerlab` and set `containerlab.gnmi_password` locally. The Python service also accepts `MPLS_CONTAINERLAB_GNMI_PASSWORD` as an environment override.
4. For simulator mode, set `telemetry.source=simulator`. Containerlab and gNMI credentials are not needed in this mode.
5. Keep `config.properties` private. It is intentionally ignored by Git.

The example selects Containerlab by default. The dashboard and Python service both read `config.properties`; start them from this project directory so the file is found.

## Run on Windows

1. Start MySQL and confirm the credentials in `config.properties`.
2. For `containerlab` mode, run `run-containerlab.bat`. It deploys the lab in WSL Ubuntu-20.04. Use `stop-containerlab.bat` to stop it.
3. Start the Python service with the VS Code task **1. Start AI engine** or `run-ai-engine.bat`. The first run creates a virtual environment and installs Python dependencies. Wait for the health state to become ready; Containerlab model warm-up may continue after the service is ready.
4. Start the Swing dashboard with the VS Code task **2. Start dashboard** or `run-dashboard.bat`.

For simulator mode, skip Containerlab deployment. The Java simulator starts with the dashboard and the Python engine prepares simulator history on first startup.

### Run from terminals

```powershell
# Build the desktop application
mvn clean package

# Start the Python AI service
.\run-ai-engine.bat

# Start the Java desktop dashboard in another terminal
.\run-dashboard.bat
```

On Linux or macOS, use `./run-ai-engine.sh` and `./run-dashboard.sh` after configuring MySQL and the selected telemetry source. Live Containerlab deployment scripts are Windows/WSL-oriented.

## Dashboard pages and interactions

| Page | Purpose |
|---|---|
| Network overview | Network KPIs and current service state |
| MPLS links | Link selection and link directory |
| Network topology | Interactive six-router lab view and link state |
| Live telemetry | Bandwidth, latency, packet loss, and jitter charts |
| Predictive analytics | 15/30-minute outlook, trend, and recommendations |
| Anomaly alerts | Recent detections and status |
| Incident history | Grouped incident history |
| AI operations copilot | Questions with selected-link context |
| System settings | Runtime endpoints and configuration summary |

In simulator mode, use **Inject link fault** to create a demo scenario. Containerlab fault scenarios must be introduced in the lab; there is no native MPLS forwarding control in the current topology.

## Local API

The Python service listens on `http://127.0.0.1:5000` by default:

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/health` | Service, model, and LLM readiness |
| `GET` | `/api/status` | Current link snapshot and KPIs |
| `GET` | `/api/anomalies` | Incident feed |
| `GET` | `/api/predictions/history` | Prediction trend for a link |
| `POST` | `/api/ask` | Ask the local copilot |
| `POST` | `/api/retrain` | Request model retraining from the configured source |

These endpoints are intended for the local desktop client and are not an authentication layer for exposing the service to a network.

## Troubleshooting

| Symptom | Check |
|---|---|
| MySQL connection error | Start MySQL and verify `db.host`, `db.port`, `db.user`, and `db.password`. |
| AI engine offline in the dashboard | Start the Flask service and check `http://127.0.0.1:5000/api/health`. |
| Containerlab telemetry unavailable | Confirm the WSL distribution, Docker Engine, deployed lab, gNMI port mappings, and local gNMI password. |
| Forecast unavailable in Containerlab mode | This is expected during warm-up. Live fault and normal examples are required; simulator history is deliberately excluded. |
| LLM rules fallback | Start Ollama and ensure the configured model is installed locally. Rules fallback is expected otherwise. |
| `mvn` command not found | Install Maven or launch through the VS Code Java task. |
| Database or link page has no samples | Confirm the selected `telemetry.source` matches the running telemetry producer. |

## Project layout

```text
ai_engine/       Flask API, collector, model engine, copilot, and tests
containerlab/    Containerlab topology and deployment scripts
database/        MySQL schema
docs/            Dashboard image
src/main/java/   Swing UI, charts, JDBC, REST client, and simulator
config.properties.example
                 Safe template for local configuration
```

## Known limitations

- The included SR Linux topology is a Layer 3 ring, not an MPLS label-forwarding lab. A licensed MPLS-capable router image is not included.
- The current traffic is bounded ICMP diagnostic probing, not application-like user traffic.
- Real Containerlab forecasting requires enough real normal and fault episodes before a supervised forecaster can be trained. Anomaly detection and telemetry display can become available earlier.
- Model metrics from simulator mode describe generated scenarios, not a production network.

## Tests

Run the Python tests with:

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s ai_engine -p "test_*.py"
```

Build the desktop project with `mvn clean package`.
