CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100),
    email VARCHAR(255) NOT NULL,
    mobile_number VARCHAR(20),
    birth_date DATE,
    password VARCHAR(255) NOT NULL,
    role ENUM('ADMIN', 'USER') NOT NULL,
    created_at DATETIME(6),
    updated_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_mobile UNIQUE (mobile_number)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS wallets (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    balance DECIMAL(19, 2) NOT NULL,
    status ENUM('ACTIVE', 'FROZEN'),
    created_at DATETIME(6),
    version BIGINT,
    PRIMARY KEY (id),
    CONSTRAINT uk_wallets_user_id UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS wallet_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reference_id VARCHAR(36),
    from_wallet_id BIGINT,
    to_wallet_id BIGINT,
    sender_name VARCHAR(100),
    sender_email VARCHAR(255),
    recipient_name VARCHAR(100),
    recipient_email VARCHAR(255),
    amount DECIMAL(19, 2) NOT NULL,
    from_balance_after DECIMAL(19, 2),
    to_balance_after DECIMAL(19, 2),
    type ENUM('ADD', 'TRANSFER', 'WITHDRAW') NOT NULL,
    status ENUM('FAILED', 'SUCCESS') NOT NULL,
    description VARCHAR(255),
    owner_user_id BIGINT NOT NULL,
    operation VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_idempotency_operation UNIQUE (owner_user_id, operation, idempotency_key),
    CONSTRAINT uk_transaction_reference UNIQUE (reference_id),
    INDEX idx_tx_created_at (created_at),
    CONSTRAINT fk_tx_from_wallet FOREIGN KEY (from_wallet_id) REFERENCES wallets (id),
    CONSTRAINT fk_tx_to_wallet FOREIGN KEY (to_wallet_id) REFERENCES wallets (id)
) ENGINE=InnoDB;
