package com.web3.reward.controller;

import com.web3.reward.dto.TokenInfo;
import com.web3.reward.service.AirdropService;
import com.web3.reward.service.Erc20Service;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigInteger;
import java.util.regex.Pattern;

/**
 * 提供奖励代币和空投领取状态的只读 HTTP 接口。
 *
 * <p>控制器负责校验地址和 nonce，并将链上查询交给对应的服务。
 * 代币数量按十进制字符串传输，前端可以直接展示并保留最小单位精度。
 */
@RestController
@RequestMapping("/api/token")
public class TokenController {

    /** HTTP 路径里接受的以太坊地址格式，十六进制字母允许大小写。 */
    private static final Pattern ADDRESS = Pattern.compile("0x[0-9a-fA-F]{40}");

    private final Erc20Service erc20Service;
    private final AirdropService airdropService;

    /**
     * 注入奖励代币查询服务和空投状态查询服务。
     *
     * @param erc20Service 读取 ERC20 元数据、总供应量及余额
     * @param airdropService 按用户地址和 nonce 读取空投领取状态
     */
    public TokenController(Erc20Service erc20Service, AirdropService airdropService) {
        this.erc20Service = erc20Service;
        this.airdropService = airdropService;
    }

    /**
     * 处理 {@code GET /api/token/info}，查询当前环境配置的奖励代币。
     *
     * @return 代币合约地址、名称、符号、精度，以及原始和换算后的总供应量字符串
     * @throws IOException 节点查询或 ABI 返回值解码失败时抛出，由本控制器转换为 502
     */
    @GetMapping("/info")
    public TokenInfo getTokenInfo() throws IOException {
        return erc20Service.getTokenInfo();
    }

    /**
     * 处理 {@code GET /api/token/balance/{address}}，查询指定用户的 RWT 余额。
     *
     * <p>先校验路径中的地址，再读取 ERC20 的原始余额和精度。
     * 例如合约精度为 18 时，原始余额 {@code 1000000000000000000} 对应 {@code 1} RWT。
     *
     * @param userAddress 被查询的钱包地址，以 {@code 0x} 开头，后跟 40 个十六进制字符
     * @return 用户地址、以最小单位表示的原始余额、以及按代币精度换算的余额
     * @throws ResponseStatusException 地址格式无效时抛出，HTTP 状态为 400
     * @throws IOException 节点查询或 ABI 返回值解码失败时抛出，由本控制器转换为 502
     */
    @GetMapping("/balance/{address}")
    public TokenBalance getTokenBalance(@PathVariable("address") String userAddress) throws IOException {
        validateAddress(userAddress);
        // balanceOf 返回 ERC20 最小单位。后面的 decimals() 决定前端看到的小数位。
        BigInteger balance = erc20Service.balanceOf(userAddress);
        int decimals = erc20Service.decimals();
        return new TokenBalance(userAddress, balance.toString(), Erc20Service.formatAmount(balance, decimals));
    }

    /**
     * 处理 {@code GET /api/token/airdrop/nonces/{address}/{nonce}}，查询某次领取是否已使用。
     *
     * <p>空投合约以用户地址和 nonce 为组合键。{@code used=true} 表示该用户已使用这个 nonce，
     * {@code used=false} 仅表示链上还没有对应的使用记录，实际领取时仍需通过签名和有效期校验。
     *
     * @param userAddress 领取凭证对应的用户钱包地址
     * @param claimNonce 待查询的 nonce，必须在 Solidity {@code uint256} 的范围内
     * @return 用户地址、十进制 nonce 字符串和是否已使用的布尔值
     * @throws ResponseStatusException 地址无效或 nonce 超出范围时抛出，HTTP 状态为 400
     * @throws IOException 节点查询或 ABI 返回值解码失败时抛出，由本控制器转换为 502
     */
    @GetMapping("/airdrop/nonces/{address}/{nonce}")
    public NonceStatus getNonceStatus(
            @PathVariable("address") String userAddress,
            @PathVariable("nonce") BigInteger claimNonce
    ) throws IOException {
        validateAddress(userAddress);
        // 在编码 ABI 之前拒绝负数和超过 256 位的整数，让输入错误返回 HTTP 400。
        if (claimNonce.signum() < 0 || claimNonce.bitLength() > 256) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nonce must fit in uint256");
        }
        return new NonceStatus(userAddress, claimNonce.toString(), airdropService.isNonceUsed(userAddress, claimNonce));
    }

    /**
     * 将控制器中的链上读失败统一映射为 HTTP 502。
     *
     * @return 表示上游节点数据暂时无法读取的问题详情
     */
    @ExceptionHandler(IOException.class)
    public ProblemDetail handleContractCallFailure() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "Could not read contract data"
        );
    }

    /**
     * 检查路径参数是否满足以太坊地址的基本格式。
     *
     * @param userAddress 待校验的用户地址
     * @throws ResponseStatusException 地址格式无效时抛出，HTTP 状态为 400
     */
    private static void validateAddress(String userAddress) {
        if (!ADDRESS.matcher(userAddress).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Ethereum address");
        }
    }

    /**
     * 奖励代币余额接口的响应。
     *
     * @param address 被查询的用户地址
     * @param balanceRaw 以代币最小单位表示的余额，按十进制字符串传输
     * @param balance 按代币精度换算后的余额，按普通十进制字符串传输
     */
    public record TokenBalance(String address, String balanceRaw, String balance) {
    }

    /**
     * 空投 nonce 状态接口的响应。
     *
     * @param address 领取凭证对应的用户地址
     * @param nonce 待查询的 nonce，按十进制字符串传输，保留 uint256 精度
     * @param used 链上是否已记录该用户使用此 nonce 领取
     */
    public record NonceStatus(String address, String nonce, boolean used) {
    }
}
