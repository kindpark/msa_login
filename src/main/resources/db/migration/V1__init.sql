create table outbox(
    id BIGINT NOT NULL AUTO_INCREMENT,
        event_id VARCHAR(36) NOT NULL,
        type VARCHAR(100) NOT NULL,
        payload JSON NOT NULL,
        status VARCHAR(20) NOT NULL,
        attempts INT NOT NULL,
        created_at DATETIME(6) NOT NULL,
        sent_at DATETIME(6),
        primary key (id),
        constraint uk_outbox_event_id unique (event_id),
        index idx_status_id (status, id)
)ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

create table users(
        id BIGINT NOT NULL AUTO_INCREMENT,
        email VARCHAR(100) NOT NULL,
        password_hash VARCHAR(255) NOT NULL,
        nickname VARCHAR(50) NOT NULL,
        role VARCHAR(20) NOT NULL,
        profile_image_url VARCHAR(500),
        bio VARCHAR(255),
        handle VARCHAR(15),
        banner_image_url VARCHAR(500),
        created_at DATETIME(6) not null,
        updated_at DATETIME(6),
        deleted_at DATETIME(6),
        primary key (id),
        constraint uk_users_email unique (email),
        CONSTRAINT uk_users_handle UNIQUE (handle)
)ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE external_accounts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    provider VARCHAR(20) NOT NULL,
    username VARCHAR(100) NOT NULL,
    access_token VARCHAR(1000),
    refresh_token VARCHAR(1000),
    token_expires_at DATETIME(6),
    external_user_id VARCHAR(30),
    PRIMARY KEY (id),
    CONSTRAINT uk_external_account_user_provider UNIQUE (user_id, provider)
)ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE follows (
    id BIGINT NOT NULL AUTO_INCREMENT,
    follower_id BIGINT NOT NULL,
    following_id BIGINT NOT NULL,
    created_at DATETIME(6) not null,
    PRIMARY KEY (id),
    CONSTRAINT uk_follower_following UNIQUE (follower_id, following_id),
    INDEX idx_following_id (following_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;