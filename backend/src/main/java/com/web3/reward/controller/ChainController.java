package com.web3.reward.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.response.EthBlockNumber;
import org.web3j.protocol.core.methods.response.EthChainId;
import org.web3j.protocol.core.methods.response.EthGetBalance;
import org.web3j.protocol.core.methods.response.Web3ClientVersion;
import org.web3j.utils.Convert;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * 提供以太坊节点信息和原生 ETH 余额的只读查询接口。
 *
 * <p>通过 Spring 配置的 Web3j 客户端调用当前节点。原生 ETH 余额来自节点的
 * {@code eth_getBalance} 接口，项目奖励代币 RWT 的余额由代币控制器读取。
 */
@RestController
@RequestMapping("/api/chain")
@RequiredArgsConstructor
public class ChainController {

    /** 由 Spring 注入、指向当前环境节点 RPC 的 Web3j 客户端。 */
    private final Web3j web3j;

    /**
     * 处理 {@code GET /api/chain}，查询当前连接节点的基本信息。
     *
     * <p>分别调用 {@code eth_chainId}、{@code eth_blockNumber} 和
     * {@code web3_clientVersion}。其中链 ID 用于确认当前网络，区块高度和客户端版本
     * 可用于排查本地 Anvil 是否启动并在正确的端口提供服务。
     *
     * @return 节点报告的链 ID、最新区块高度和客户端版本
     * @throws IOException 节点连接或传输失败时抛出
     * @throws RuntimeException 任一 JSON-RPC 响应携带业务错误时抛出
     */
    @GetMapping
    public ChainInfo getChainInfo() throws IOException {

        // 1. 查询链 ID
        EthChainId chainIdResponse = web3j.ethChainId().send();

        if (chainIdResponse.hasError()) {
            throw new RuntimeException(
                    chainIdResponse.getError().getMessage()
            );
        }

        // 2. 查询最新区块高度
        EthBlockNumber blockNumberResponse = web3j.ethBlockNumber().send();

        if (blockNumberResponse.hasError()) {
            throw new RuntimeException(
                    blockNumberResponse.getError().getMessage()
            );
        }

        // 3. 查询节点客户端版本
        Web3ClientVersion versionResponse =
                web3j.web3ClientVersion().send();

        if (versionResponse.hasError()) {
            throw new RuntimeException(
                    versionResponse.getError().getMessage()
            );
        }

        return new ChainInfo(
                chainIdResponse.getChainId(),
                blockNumberResponse.getBlockNumber(),
                versionResponse.getWeb3ClientVersion()
        );
    }

    /**
     * 处理 {@code GET /api/chain/balance/eth/{address}}，读取指定地址的原生 ETH 余额。
     *
     * <p>以 {@code latest} 区块为查询基准。节点返回的余额单位是 wei，控制器同时返回
     * wei 整数和按 {@code 1 ETH = 10^18 wei} 换算的十进制金额。
     *
     * @param address 要查询的以太坊地址，由路径参数提供
     * @return 用户地址以及 wei 和 ETH 两种单位表示的余额
     * @throws IOException 节点连接或传输失败时抛出
     * @throws RuntimeException 节点拒绝查询或返回 JSON-RPC 错误时抛出
     */
    @GetMapping("/balance/eth/{address}")
    public EthBalance getEthBalance(
            @PathVariable String address
    ) throws IOException {

        // 1. 查询账户余额
        EthGetBalance response = web3j.ethGetBalance(
                address,
                DefaultBlockParameterName.LATEST
        ).send();

        // 2. 检查 RPC 错误
        if (response.hasError()) {
            throw new RuntimeException(
                    response.getError().getMessage()
            );
        }

        // 3. 获取 Wei 单位的余额
        BigInteger wei = response.getBalance();

        // 用 BigDecimal 换算，保留 wei 到 ETH 的精确小数值。
        BigDecimal eth = Convert.fromWei(
                new BigDecimal(wei),
                Convert.Unit.ETHER
        );

        return new EthBalance(address, wei, eth);
    }

    /**
     * 原生 ETH 余额接口的响应。
     *
     * @param address 被查询的以太坊地址
     * @param wei 节点返回的余额，以 wei 为单位
     * @param eth 换算后的 ETH 余额，使用 BigDecimal 保留小数精度
     */
    public record EthBalance(
            String address,
            BigInteger wei,
            BigDecimal eth
    ) {
    }

    /**
     * 当前节点信息接口的响应。
     *
     * @param chainId 节点所在网络的链 ID，例如本地 Anvil 的 31337
     * @param blockNumber 节点查询时看到的最新区块高度
     * @param clientVersion 节点通过 JSON-RPC 报告的客户端版本
     */
    public record ChainInfo(
            BigInteger chainId,
            BigInteger blockNumber,
            String clientVersion
    ) {
    }
}