-- ============================================================
-- 1. USER SERVICE DB
-- ============================================================
CREATE DATABASE IF NOT EXISTS user_service_db;
USE user_service_db;

CREATE TABLE IF NOT EXISTS users (
    id CHAR(36) NOT NULL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) UNIQUE,
    kyc_status ENUM('PENDING', 'VERIFIED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS user_idempotency (
    idem_key VARCHAR(128) NOT NULL PRIMARY KEY,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================
-- 2. ACCOUNT SERVICE DB
-- ============================================================
CREATE DATABASE IF NOT EXISTS account_service_db;
USE account_service_db;

CREATE TABLE IF NOT EXISTS accounts (
    id CHAR(36) NOT NULL PRIMARY KEY,
    user_id CHAR(36) NOT NULL UNIQUE,
    account_number VARCHAR(20) NOT NULL UNIQUE,
    currency VARCHAR(3) NOT NULL,
    balance DECIMAL(18, 2) NOT NULL DEFAULT 0.00,
    reserved DECIMAL(18, 2) NOT NULL DEFAULT 0.00,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_accounts_user_id (user_id)
);

CREATE TABLE IF NOT EXISTS outbox (
    id CHAR(36) NOT NULL PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSON NOT NULL,
    status ENUM('PENDING', 'PUBLISHED', 'FAILED', 'DLQ') NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    last_attempt TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_account_outbox_status_created (status, created_at),
    INDEX idx_account_outbox_aggregate_id (aggregate_id)
);

CREATE TABLE IF NOT EXISTS account_idempotency (
    idem_key VARCHAR(128) NOT NULL PRIMARY KEY,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================
-- 3. LEDGER SERVICE DB
-- ============================================================
CREATE DATABASE IF NOT EXISTS ledger_service_db;
USE ledger_service_db;

CREATE TABLE IF NOT EXISTS ledger_entries (
    id CHAR(36) NOT NULL PRIMARY KEY,
    from_account CHAR(36) NULL,
    to_account CHAR(36) NULL,
    amount DECIMAL(18, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    entry_type ENUM('DEBIT', 'CREDIT', 'TRANSFER') NOT NULL,
    posted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    txn_processed ENUM('PROCESSED', 'FAILED', 'PENDING') NOT NULL DEFAULT 'PENDING',
    failed_reason TEXT NULL,
    INDEX idx_ledger_from_account (from_account),
    INDEX idx_ledger_to_account (to_account)
);

CREATE TABLE IF NOT EXISTS outbox (
    id CHAR(36) NOT NULL PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSON NOT NULL,
    status ENUM('PENDING', 'PUBLISHED', 'FAILED', 'DLQ') NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    last_attempt TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_ledger_outbox_status_created (status, created_at),
    INDEX idx_ledger_outbox_aggregate_id (aggregate_id)
);

CREATE TABLE IF NOT EXISTS ledger_idempotency (
    idem_key VARCHAR(128) NOT NULL PRIMARY KEY,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);