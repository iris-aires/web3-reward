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

@RestController
@RequestMapping("/api/chain")
@RequiredArgsConstructor
public class ChainController {

    private final Web3j web3j;

    /**
     * 查询区块链节点基本信息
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

        // 4. 将 Wei 转换为 ETH
        BigDecimal eth = Convert.fromWei(
                new BigDecimal(wei),
                Convert.Unit.ETHER
        );

        return new EthBalance(address, wei, eth);
    }

    public record EthBalance(
            String address,
            BigInteger wei,
            BigDecimal eth
    ) {
    }
    public record ChainInfo(
            BigInteger chainId,
            BigInteger blockNumber,
            String clientVersion
    ) {
    }
}