package com.web3.reward.repository;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** 默认本地演示使用的内存存储，便于在未设置 Neon 凭据时运行。 */
@Repository
@Profile("!neon")
public class InMemoryDiceRoundStore implements DiceRoundStore {

    private final ConcurrentMap<String, WalletRounds> wallets = new ConcurrentHashMap<>();

    @Override
    public Optional<DiceRound> latest(String walletAddress) {
        WalletRounds wallet = wallets.get(walletAddress);
        if (wallet == null) {
            return Optional.empty();
        }
        synchronized (wallet) {
            return Optional.ofNullable(wallet.latest);
        }
    }

    @Override
    public DiceRound findOrCreate(String walletAddress, UUID requestId, RoundSelector chooseRound) throws IOException {
        WalletRounds wallet = wallets.computeIfAbsent(walletAddress, address -> new WalletRounds());
        synchronized (wallet) {
            DiceRound previousResult = wallet.requests.get(requestId);
            if (previousResult != null) {
                return previousResult;
            }
            DiceRound result = chooseRound.choose(Optional.ofNullable(wallet.latest));
            wallet.latest = result;
            wallet.requests.put(requestId, result);
            return result;
        }
    }

    private static final class WalletRounds {
        private final Map<UUID, DiceRound> requests = new HashMap<>();
        private DiceRound latest;
    }
}
