# Architecture Diagram

NEXT FAULT is a local Java desktop application backed by a Python AI service and MySQL. Containerlab supplies live lab telemetry when selected; Ollama is an optional local copilot runtime.

## Application Architecture

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart TD
    subgraph aDesktop["Desktop application"]
        aOperator["Network operator"]
        aDashboard["Java Swing dashboard"]
        aJDBC["JDBC telemetry access"]
        aSimulator["Optional Java simulator"]
    end
    subgraph aService["Local AI service"]
        aAPI["Python Flask REST API"]
        aWorker["Collector and analysis worker"]
        aCollector["Containerlab telemetry collector"]
        aModels["Isolation Forest and forecast models"]
        aCopilot["Rules and local LLM copilot"]
    end
    subgraph aStorage["Data storage"]
        aMySQL[("MySQL")]
    end
    subgraph aIntegrations["Local integrations"]
        aContainerlab["Containerlab on WSL"]
        aRouters["Six Nokia SR Linux routers"]
        aOllama["Optional Ollama with Llama 3"]
        aDNS["Public DNS reachability targets"]
    end

    aOperator -->|"operates"| aDashboard
    aDashboard -->|"HTTP JSON requests"| aAPI
    aAPI -->|"status and chat responses"| aDashboard
    aDashboard -->|"polls chart samples"| aJDBC
    aSimulator -->|"writes synthetic telemetry"| aJDBC
    aJDBC -->|"reads or writes telemetry"| aMySQL
    aAPI -->|"requests retraining"| aModels
    aWorker -->|"publishes in-memory status"| aAPI
    aWorker -->|"trains and scores"| aModels
    aWorker -->|"stores telemetry and results"| aMySQL
    aWorker -->|"requests live collection"| aCollector
    aCollector -->|"uses gNMI and diagnostic pings"| aRouters
    aContainerlab -->|"hosts the lab nodes"| aRouters
    aCollector -->|"returns live measurements"| aWorker
    aAPI -->|"routes operator questions"| aCopilot
    aCopilot -->|"reads telemetry and incidents"| aMySQL
    aCopilot -->|"optional local inference"| aOllama
    aDashboard -->|"checks TCP reachability only"| aDNS
```

### Technology Stack Summary

| Layer | Technology | Version | Purpose |
|---|---|---:|---|
| Desktop | Java and Swing | Java 17+ | Operator pages, link selection, and status display |
| Charts | JFreeChart | 1.5.5 | Time-series telemetry panels |
| Desktop data access | MySQL Connector/J | 8.3.0 | JDBC reads and simulator writes |
| Desktop API client | Java HttpClient and Gson | Gson 2.10.1 | Local REST communication |
| AI API | Python and Flask | Python 3.9-3.12; Flask 3+ | Local REST endpoints and service health |
| Anomaly model | scikit-learn Isolation Forest | scikit-learn 1.4+ | Network telemetry outlier scoring |
| Forecast model | scikit-learn Gradient Boosting | scikit-learn 1.4+ | Default local 15/30-minute forecasting |
| Optional forecast model | TensorFlow and Keras | Optional | LSTM forecaster |
| Database | MySQL | Local deployment | Link catalogue and source-tagged telemetry and analysis |
| Lab | Containerlab and Nokia SR Linux | SR Linux 24.10 image | Six-router Layer 3 telemetry environment |
| Local copilot | Ollama and Llama 3 | Optional | Local natural-language inference |

### Data Storage & External Services

MySQL stores the link catalogue, telemetry, anomaly records, forecast history, and copilot query log. Telemetry, anomalies, and predictions include a source value so simulator and Containerlab data remain isolated. The Java dashboard reads chart points with JDBC; the Flask service reads and writes analysis data. Ollama is optional and is accessed locally. The dashboard also performs a TCP reachability check against public DNS addresses for its air-gap indicator; this check does not send telemetry or copilot content.

### Key Architectural Decisions

- Keep the Swing desktop UI, Python analysis service, and MySQL responsibilities separate, communicating over local JDBC and HTTP.
- Make telemetry source explicit and prevent Containerlab models and endpoints from using simulator history.
- Show forecast warm-up instead of presenting an untrained real-lab model as zero risk; use rules when local LLM inference is unavailable.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart LR
    subgraph cPresentation["Presentation"]
        cUser["Network operator"]
        cSwing["Swing dashboard pages"]
        cRESTClient["Java REST client"]
        cJDBC["Java JDBC access"]
        cSimulator["Telemetry simulator"]
    end
    subgraph cServices["Python service components"]
        cRoutes["Flask API routes"]
        cWorker["Background worker"]
        cCollector["Containerlab collector"]
        cModelEngine["Model engine"]
        cCopilot["Copilot service"]
        cRules["Rules fallback"]
    end
    subgraph cData["Data access"]
        cMySQL[("MySQL database")]
    end
    subgraph cLocal["Local integrations"]
        cLab["Containerlab runtime"]
        cSRLinux["SR Linux nodes"]
        cOllama["Ollama runtime"]
        cConfig["Shared properties file"]
        cDNS["Public DNS reachability targets"]
    end

    cUser -->|"operates"| cSwing
    cSwing -->|"calls"| cRESTClient
    cRESTClient -->|"HTTP JSON"| cRoutes
    cSwing -->|"loads chart points"| cJDBC
    cSimulator -->|"writes simulator samples"| cJDBC
    cJDBC -->|"queries or inserts"| cMySQL
    cRoutes -->|"requests retraining"| cModelEngine
    cWorker -->|"publishes status snapshots"| cRoutes
    cWorker -->|"trains and scores"| cModelEngine
    cWorker -->|"reads and stores source-tagged records"| cMySQL
    cWorker -->|"requests collection"| cCollector
    cCollector -->|"uses gNMI and ping probes"| cSRLinux
    cLab -->|"starts nodes"| cSRLinux
    cCollector -->|"returns measurements"| cWorker
    cRoutes -->|"routes questions"| cCopilot
    cCopilot -->|"queries current facts"| cMySQL
    cCopilot -->|"uses when Ollama is unavailable"| cRules
    cCopilot -->|"optional local inference"| cOllama
    cConfig -->|"configures"| cSwing
    cConfig -->|"configures"| cWorker
    cSwing -->|"TCP reachability check"| cDNS
```

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| Swing dashboard pages | Presentation | Desktop UI | Navigation, KPIs, link status, charts, predictions, alerts, and copilot UI |
| Java REST client | Presentation | HTTP client | Polls health and status; requests incidents, forecasts, and copilot answers |
| Java JDBC access | Data access | JDBC adapter | Reads chart telemetry and stores Java simulator samples |
| Telemetry simulator | Data generation | Simulator | Produces controlled normal and fault scenarios in simulator mode |
| Flask API routes | Service interface | REST API | Exposes health, status, anomaly, prediction, ask, and retrain endpoints |
| Background worker | Service orchestration | Worker | Initializes schema, collects telemetry, trains models, and computes results |
| Containerlab collector | Integration | Telemetry adapter | Reads gNMI counters and measures links with diagnostic ICMP probes |
| Model engine | Analytics | ML component | Fits Isolation Forest and time-based 15/30-minute forecasters from the selected source |
| Copilot service | AI service | Context builder | Combines selected-link and network facts for local inference or rules |
| Rules fallback | AI service | Deterministic responder | Answers supported operational questions when the configured LLM is unavailable |
| MySQL database | Persistence | Relational database | Stores links, source-tagged telemetry, anomalies, predictions, and query history |
| Containerlab runtime | Lab integration | Container runtime | Hosts the six-node SR Linux Layer 3 topology in WSL |
| Ollama runtime | Local AI integration | LLM server | Serves the configured local model; optional |
| Shared properties file | Configuration | Local configuration | Supplies Java and Python database, API, model, and telemetry settings |
