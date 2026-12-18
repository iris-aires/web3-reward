package com.web3.reward.controller;

import com.web3.reward.service.DiceGameService;
import com.web3.reward.service.DiceGameService.RoundResult;
import com.web3.reward.service.LocalAirdropVoucherService.ClaimVoucher;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.UUID;

/**
 * 提供本地 Anvil 的骰子回合和奖励凭证接口。
 *
 * <p>用户地址只用于定位回合和绑定领取人，投掷结果与奖励金额始终由后端确定。
 * 签发凭证后，用户通过自己的钱包将领取交易提交到空投合约。
 */
@RestController
@RequestMapping("/api/token/airdrop")
public class AirdropVoucherController {

    private static final String ADDRESS_FORMAT = "0x[0-9a-fA-F]{40}";
    private final DiceGameService diceGameService;

    /**
     * 注入管理骰子回合及对应奖励的服务。
     *
     * @param diceGameService 服务端骰子和凭证签发服务
     */
    public AirdropVoucherController(DiceGameService diceGameService) {
        this.diceGameService = diceGameService;
    }

    /**
     * 处理 {@code GET /api/token/airdrop/dice/{address}}，恢复当前钱包的最近一次投掷。
     *
     * @param userAddress 用户钱包地址
     * @return 回合及链上领奖状态；无回合时返回 HTTP 204
     * @throws IOException 无法读取当前链或领取状态
     */
    @GetMapping("/dice/{address}")
    public ResponseEntity<RoundResult> latest(@PathVariable("address") String userAddress) throws IOException {
        if (!userAddress.matches(ADDRESS_FORMAT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Ethereum address");
        }
        RoundResult round = diceGameService.latest(userAddress);
        if (round == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(round);
    }

    /**
     * 处理 {@code POST /api/token/airdrop/dice/rolls}，由服务器随机投掷并保留结果。
     *
     * @param request 当前钱包地址和用于重试的请求编号
     * @return 点数和奖励金额；存在未领取的中奖回合时返回该回合
     * @throws IOException 无法读取当前链或上一轮领取状态
     */
    @PostMapping("/dice/rolls")
    public ResponseEntity<RoundResult> roll(@Valid @RequestBody RollRequest request) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(diceGameService.roll(request.userAddress(), request.requestId()));
    }

    /**
     * 处理 {@code POST /api/token/airdrop/vouchers}，为服务器记录的中奖回合签发一次性领取凭证。
     *
     * <p>地址或回合编号无效时返回 HTTP 400，回合无可领取的奖励时返回 409，
     * 本地签发未启用或节点链 ID 不符时返回 503。
     *
     * @param request 用户的钱包地址和要领取的骰子回合编号
     * @return 领取人、最小单位金额、nonce、Unix 秒级截止时间和项目方签名
     * @throws IOException 无法校验项目方地址、读取链上状态或换取签名
     */
    @PostMapping("/vouchers")
    public ResponseEntity<ClaimVoucher> issue(@Valid @RequestBody VoucherRequest request) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(diceGameService.issue(request.userAddress(), request.roundId()));
    }

    /**
     * 将本地节点查询或签发失败转换为稳定的 HTTP 502 响应。
     *
     * @return 描述 Anvil 操作失败的问题详情
     */
    @ExceptionHandler(IOException.class)
    public ProblemDetail handleAnvilFailure() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Local Anvil could not process the dice reward");
    }

    /**
     * 投掷请求体。
     *
     * @param userAddress 当前钱包地址
     * @param requestId 前端生成的请求编号，网络重试时复用
     */
    public record RollRequest(@NotBlank @Pattern(regexp = ADDRESS_FORMAT) String userAddress, @NotNull UUID requestId) {
    }

    /**
     * 领取凭证请求体。
     *
     * @param userAddress 当前钱包地址
     * @param roundId 后端返回的骰子回合编号
     */
    public record VoucherRequest(@NotBlank @Pattern(regexp = ADDRESS_FORMAT) String userAddress, @NotNull UUID roundId) {
    }
}
