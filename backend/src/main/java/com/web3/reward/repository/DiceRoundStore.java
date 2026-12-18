package com.web3.reward.repository;

import java.io.IOException;
import java.math.BigInteger;
import java.util.Optional;
import java.util.UUID;

/** 保存骰子回合及投掷请求的对应关系。链上的领取状态由合约提供。 */
public interface DiceRoundStore {

    /**
     * 读取钱包最近生成的骰子回合。
     *
     * @param walletAddress 统一为小写的用户钱包地址
     * @return 最近的回合，尚未投掷时为空
     */
    Optional<DiceRound> latest(String walletAddress);

    /**
     * 按钱包串行处理投掷。重试返回同一个请求原先对应的回合。
     *
     * @param walletAddress 统一为小写的用户钱包地址
     * @param requestId 前端为本次投掷创建的请求编号
     * @param chooseRound 为新请求决定延用最近一轮或创建新一轮
     * @return 此请求对应的回合
     * @throws IOException 无法检查已有回合的链上领取状态
     */
    DiceRound findOrCreate(String walletAddress, UUID requestId, RoundSelector chooseRound) throws IOException;

    @FunctionalInterface
    interface RoundSelector {
        DiceRound choose(Optional<DiceRound> previous) throws IOException;
    }

    /** 已生成的回合。点数和领取 nonce 在创建后固定。 */
    record DiceRound(UUID id, int point, BigInteger nonce) {
        public int rewardRwt() {
            return point > 3 ? point : 0;
        }
    }
}
