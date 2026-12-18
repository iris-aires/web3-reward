package com.web3.reward.service;

import com.web3.reward.repository.DiceRoundStore;
import com.web3.reward.repository.DiceRoundStore.DiceRound;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * 管理本地骰子活动的回合。服务器生成点数，并以当前钱包的回合记录作为发奖依据。
 *
 * <p>未领取的中奖轮会被保留，领奖完成后即可再次投掷。回合由配置的存储实现保存，
 * 空投合约独立记录已经领取的 nonce。
 */
@Service
public class DiceGameService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AirdropService airdropService;
    private final LocalAirdropVoucherService voucherService;
    private final IntSupplier rollDie;
    private final DiceRoundStore rounds;

    @Autowired
    public DiceGameService(
            AirdropService airdropService, LocalAirdropVoucherService voucherService, DiceRoundStore rounds
    ) {
        this(airdropService, voucherService, rounds, () -> RANDOM.nextInt(1, 7));
    }

    DiceGameService(
            AirdropService airdropService, LocalAirdropVoucherService voucherService,
            DiceRoundStore rounds, IntSupplier rollDie
    ) {
        this.airdropService = airdropService;
        this.voucherService = voucherService;
        this.rounds = rounds;
        this.rollDie = rollDie;
    }

    /**
     * 返回当前钱包最近一轮的点数和领奖状态，供刷新页面后恢复画面。
     *
     * @param userAddress 格式已校验的普通用户钱包地址
     * @return 存储中最近的回合，尚未投掷时返回 {@code null}
     * @throws IOException 无法读取本地链或领取状态
     */
    public RoundResult latest(String userAddress) throws IOException {
        voucherService.verifyLocalChain();
        String recipient = userAddress.toLowerCase(Locale.ROOT);
        DiceRound round = rounds.latest(recipient).orElse(null);
        return round == null ? null : new RoundResult(round.id(), round.point(), round.rewardRwt(), isClaimed(recipient, round));
    }

    /**
     * 在后端投掷一次六面骰子。并发请求按钱包串行更新；重试保留同一请求的已生成结果。
     *
     * @param userAddress 格式已校验的普通用户钱包地址
     * @param requestId 前端生成的本次投掷标识，用于识别网络重试
     * @return 新投掷结果，或当前钱包尚未领奖的上一轮结果
     * @throws IOException 无法读取本地链或上一轮是否已领取
     */
    public RoundResult roll(String userAddress, UUID requestId) throws IOException {
        voucherService.verifyLocalChain();
        String recipient = userAddress.toLowerCase(Locale.ROOT);
        DiceRound round = rounds.findOrCreate(recipient, requestId, previous -> {
            if (previous.isPresent()) {
                DiceRound current = previous.get();
                if (current.rewardRwt() > 0 && !isClaimed(recipient, current)) {
                    return current;
                }
            }
            UUID id = UUID.randomUUID();
            // 第 192 位用于区分骰子回合和之前的手工/固定领取 nonce。
            BigInteger nonce = new BigInteger(id.toString().replace("-", ""), 16).setBit(192);
            return new DiceRound(id, rollDie.getAsInt(), nonce);
        });
        return new RoundResult(round.id(), round.point(), round.rewardRwt(), isClaimed(recipient, round));
    }

    /**
     * 仅为当前钱包最近一次中奖的指定回合签发凭证。奖励数值来自后端点数。
     *
     * @param userAddress 凭证的领取地址
     * @param roundId 前端收到的回合编号
     * @return 绑定该钱包、奖励和 nonce 的 EIP-712 凭证
     * @throws IOException 无法核验链上领取状态或签发凭证
     * @throws ResponseStatusException 回合不属于该钱包、未中奖或已领取时抛出
     */
    public LocalAirdropVoucherService.ClaimVoucher issue(String userAddress, UUID roundId) throws IOException {
        String recipient = userAddress.toLowerCase(Locale.ROOT);
        DiceRound round = rounds.latest(recipient).orElse(null);
        if (round == null || !round.id().equals(roundId) || round.rewardRwt() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dice round has no reward for this wallet");
        }
        return voucherService.issue(recipient, round.rewardRwt(), round.nonce());
    }

    private boolean isClaimed(String recipient, DiceRound round) throws IOException {
        return round.rewardRwt() > 0 && airdropService.isNonceUsed(recipient, round.nonce());
    }

    /**
     * 网页展示的骰子结果。金额使用完整 RWT 单位，凭证签发时才换算成最小单位。
     *
     * @param id 回合编号
     * @param point 服务端投掷出的点数
     * @param rewardRwt 当前回合的奖励，未中奖时为 0
     * @param claimed 当前回合的奖励是否已在链上领取
     */
    public record RoundResult(UUID id, int point, int rewardRwt, boolean claimed) {
    }
}
