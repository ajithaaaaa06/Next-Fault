-- NEXT FAULT - MySQL schema
-- (created automatically by both the Java app and the Python engine,
--  you do NOT have to run this manually - it is here for reference / MySQL Workbench)

CREATE DATABASE IF NOT EXISTS mpls_copilot CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE mpls_copilot;

CREATE TABLE IF NOT EXISTS links (
    link_id         VARCHAR(16)  NOT NULL PRIMARY KEY,
    alias           VARCHAR(4)   NOT NULL,
    name            VARCHAR(120) NOT NULL,
    short_name      VARCHAR(60)  NOT NULL,
    capacity_mbps   INT          NOT NULL,
    base_latency_ms DOUBLE       NOT NULL
);

CREATE TABLE IF NOT EXISTS telemetry (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    link_id          VARCHAR(16) NOT NULL,
    source           VARCHAR(32) NOT NULL DEFAULT 'simulator',
    ts               DATETIME    NOT NULL,
    bandwidth_mbps   DOUBLE      NOT NULL,
    latency_ms       DOUBLE      NOT NULL,
    packet_loss_pct  DOUBLE      NOT NULL,
    jitter_ms        DOUBLE      NOT NULL,
    INDEX idx_link_ts (link_id, ts),
    INDEX idx_source_link_ts (source, link_id, ts),
    INDEX idx_ts (ts)
);

CREATE TABLE IF NOT EXISTS anomalies (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    link_id       VARCHAR(16) NOT NULL,
    source        VARCHAR(32) NOT NULL DEFAULT 'simulator',
    ts            DATETIME    NOT NULL,
    anomaly_type  VARCHAR(40) NOT NULL,
    severity      VARCHAR(10) NOT NULL,
    score         DOUBLE      NOT NULL,
    details       VARCHAR(255),
    UNIQUE KEY uq_anom_source (link_id, source, ts),
    INDEX idx_anom_ts (ts)
);

CREATE TABLE IF NOT EXISTS predictions (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    link_id   VARCHAR(16) NOT NULL,
    source    VARCHAR(32) NOT NULL DEFAULT 'simulator',
    ts        DATETIME    NOT NULL,
    p15       DOUBLE      NOT NULL,
    p30       DOUBLE      NOT NULL,
    risk      VARCHAR(10) NOT NULL,
    model     VARCHAR(40),
    UNIQUE KEY uq_pred_source (link_id, source, ts),
    INDEX idx_pred_ts (ts)
);

CREATE TABLE IF NOT EXISTS query_log (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    asked_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    question  TEXT,
    answer    MEDIUMTEXT,
    engine    VARCHAR(60)
);
