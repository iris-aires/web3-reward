package com.web3.reward.repository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 通过 PostgreSQL 保存骰子回合，按链、空投合约和钱包区分记录。
 *
 * <p>投掷和请求映射在同一个数据库事务内保存。使用事务级锁让多个后端实例
 * 处理同一个钱包的投掷时依次执行。
 */
@Repository
@Profile("neon")
public class JdbcDiceRoundStore implements DiceRoundStore {

    private static final RowMapper<DiceRound> ROUND_MAPPER = (row, rowNumber) -> new DiceRound(
            row.getObject("id", UUID.class),
            row.getInt("point"),
            row.getBigDecimal("claim_nonce").toBigIntegerExact()
    );

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final long chainId;
    private final String airdropAddress;

    public JdbcDiceRoundStore(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            @Value("${web3.anvil-chain-id}") long chainId,
            @Value("${web3.airdrop-contract-address}") String airdropAddress
    ) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.chainId = chainId;
        this.airdropAddress = airdropAddress.toLowerCase(Locale.ROOT);
    }

    @Override
    public Optional<DiceRound> latest(String walletAddress) {
        return jdbc.query("""
                SELECT id, point, claim_nonce
                FROM reward_dice_round
                WHERE chain_id = ? AND airdrop_address = ? AND wallet_address = ?
                ORDER BY round_number DESC
                LIMIT 1
                """, ROUND_MAPPER, chainId, airdropAddress, walletAddress).stream().findFirst();
    }

    @Override
    public DiceRound findOrCreate(String walletAddress, UUID requestId, RoundSelector chooseRound) throws IOException {
        try {
            return Objects.requireNonNull(transaction.execute(status -> {
                String lockKey = chainId + ":" + airdropAddress + ":" + walletAddress;
                jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                        (row, rowNumber) -> true, lockKey);

                Optional<DiceRound> replay = findRequest(walletAddress, requestId);
                if (replay.isPresent()) {
                    return replay.get();
                }

                Optional<DiceRound> previous = latest(walletAddress);
                DiceRound round;
                try {
                    round = chooseRound.choose(previous);
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }

                if (previous.isEmpty() || !previous.get().id().equals(round.id())) {
                    jdbc.update("""
                            INSERT INTO reward_dice_round
                                (id, chain_id, airdrop_address, wallet_address, point, claim_nonce)
                            VALUES (?, ?, ?, ?, ?, ?)
                            """, round.id(), chainId, airdropAddress, walletAddress, round.point(),
                            new BigDecimal(round.nonce()));
                }
                jdbc.update("""
                        INSERT INTO reward_dice_roll_request
                            (chain_id, airdrop_address, wallet_address, request_id, round_id)
                        VALUES (?, ?, ?, ?, ?)
                        """, chainId, airdropAddress, walletAddress, requestId, round.id());
                return round;
            }));
        } catch (UncheckedIOException error) {
            throw error.getCause();
        }
    }

    private Optional<DiceRound> findRequest(String walletAddress, UUID requestId) {
        return jdbc.query("""
                SELECT round.id, round.point, round.claim_nonce
                FROM reward_dice_roll_request request
                JOIN reward_dice_round round ON round.id = request.round_id
                WHERE request.chain_id = ? AND request.airdrop_address = ?
                  AND request.wallet_address = ? AND request.request_id = ?
                """, ROUND_MAPPER, chainId, airdropAddress, walletAddress, requestId).stream().findFirst();
    }
}
