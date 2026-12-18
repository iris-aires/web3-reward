package com.web3.reward.service;

import com.web3.reward.dto.TokenInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.web3j.abi.datatypes.Address;
import org.web3j.abi.datatypes.Utf8String;
import org.web3j.abi.datatypes.generated.Uint8;
import org.web3j.abi.datatypes.generated.Uint256;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

/**
 * 读取项目奖励代币合约的 ERC20 信息。
 *
 * <p>链上数量以代币最小单位表示，在 Java 中保留为 {@link BigInteger}。
 * 返回给前端的显示数量由 {@link #formatAmount(BigInteger, int)} 按合约精度转换。
 */
@Service
public class Erc20Service {

    private final ContractCallService contractCallService;
    private final String rewardTokenContractAddress;

    /**
     * 将服务绑定到当前环境配置的奖励代币合约。
     *
     * @param contractCallService 负责 ABI 编解码和 JSON-RPC 请求的只读调用服务
     * @param rewardTokenContractAddress 当前链上 ERC20 奖励代币的合约地址
     */
    public Erc20Service(
            ContractCallService contractCallService,
            @Value("${web3.reward-token-contract-address}") String rewardTokenContractAddress
    ) {
        this.contractCallService = contractCallService;
        this.rewardTokenContractAddress = rewardTokenContractAddress;
    }

    /**
     * 调用 ERC20 的 {@code name()} 并读取代币全称。
     *
     * @return 合约返回的 UTF-8 代币名称，如 {@code Reward Token}
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public String name() throws IOException {
        return contractCallService.call(rewardTokenContractAddress, "name", List.of(), Utf8String.class).getValue();
    }

    /**
     * 调用 ERC20 的 {@code symbol()} 并读取代币符号。
     *
     * @return 合约返回的代币符号，如 {@code RWT}
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public String symbol() throws IOException {
        return contractCallService.call(rewardTokenContractAddress, "symbol", List.of(), Utf8String.class).getValue();
    }

    /**
     * 读取最小单位到显示单位的十进制精度。
     *
     * @return 由合约 {@code decimals()} 返回的精度，范围是 0 至 255
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public int decimals() throws IOException {
        return contractCallService.call(rewardTokenContractAddress, "decimals", List.of(), Uint8.class)
                .getValue().intValueExact();
    }

    /**
     * 调用 ERC20 的 {@code totalSupply()} 并读取当前总供应量。
     *
     * @return 以代币最小单位表示的无符号整数
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public BigInteger totalSupply() throws IOException {
        return contractCallService.call(rewardTokenContractAddress, "totalSupply", List.of(), Uint256.class).getValue();
    }

    /**
     * 读取指定用户在奖励代币合约中的余额。
     *
     * @param userAddress 被查询的钱包地址，用作 {@code balanceOf(address)} 的参数
     * @return 以代币最小单位表示的余额，允许为零
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public BigInteger balanceOf(String userAddress) throws IOException {
        return contractCallService.call(
                rewardTokenContractAddress, "balanceOf", List.of(new Address(userAddress)), Uint256.class
        ).getValue();
    }

    /**
     * 读取代币名称、符号、精度和总供应量，组装前端展示需要的信息。
     *
     * <p>每个字段分别查询最新区块。总供应量同时提供最小单位和显示单位的十进制字符串，
     * 供前端直接展示并保留完整精度。
     *
     * @return 当前奖励代币合约的信息
     * @throws IOException 任一 RPC 调用或返回值解码失败时抛出
     */
    public TokenInfo getTokenInfo() throws IOException {
        String name = name();
        String symbol = symbol();
        int decimals = decimals();
        BigInteger supply = totalSupply();
        return new TokenInfo(
                rewardTokenContractAddress, name, symbol, decimals, supply.toString(), formatAmount(supply, decimals)
        );
    }

    /**
     * 将代币最小单位换算为人类可读的金额。精度为 18 时，{@code 10^18} 个最小单位显示为 {@code 1}。
     *
     * @param amount 以代币最小单位表示的整数金额
     * @param decimals 奖励代币合约的十进制精度
     * @return 以普通十进制写法表示的精确金额，移除小数末尾多余的零
     */
    public static String formatAmount(BigInteger amount, int decimals) {
        return new BigDecimal(amount, decimals).stripTrailingZeros().toPlainString();
    }
}
