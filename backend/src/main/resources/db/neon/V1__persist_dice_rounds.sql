CREATE TABLE reward_dice_round (
    round_number bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    id uuid PRIMARY KEY,
    chain_id bigint NOT NULL,
    airdrop_address varchar(42) NOT NULL,
    wallet_address varchar(42) NOT NULL,
    point smallint NOT NULL CHECK (point BETWEEN 1 AND 6),
    reward_rwt smallint GENERATED ALWAYS AS (
        CASE WHEN point > 3 THEN point ELSE 0 END
    ) STORED,
    claim_nonce numeric(78, 0) NOT NULL CHECK (claim_nonce >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (chain_id, airdrop_address, wallet_address, claim_nonce)
);

CREATE INDEX reward_dice_round_latest_idx
    ON reward_dice_round (chain_id, airdrop_address, wallet_address, round_number DESC);

-- 同一个请求可能返回已有的未领取回合。记录映射，保证重试不会再次投掷。
CREATE TABLE reward_dice_roll_request (
    chain_id bigint NOT NULL,
    airdrop_address varchar(42) NOT NULL,
    wallet_address varchar(42) NOT NULL,
    request_id uuid NOT NULL,
    round_id uuid NOT NULL REFERENCES reward_dice_round (id),
    PRIMARY KEY (chain_id, airdrop_address, wallet_address, request_id)
);
