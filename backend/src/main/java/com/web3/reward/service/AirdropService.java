package com.web3.reward.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.web3j.abi.datatypes.Address;
import org.web3j.abi.datatypes.Bool;
import org.web3j.abi.datatypes.generated.Uint256;

import java.io.IOException;
import java.math.BigInteger;
import java.util.List;

/**
 * 查询空投合约记录的领取状态。
 *
 * <p>项目方签发 EIP-712 领取凭证，普通用户用自己的钱包发送领取交易。
 * 空投合约按用户地址和 nonce 记录成功领取的凭证，本服务通过 {@code eth_call} 读取该记录。
 */
@Service
public class AirdropService {

    private final ContractCallService contractCallService;
    private final String airdropContractAddress;

    /**
     * 将服务绑定到当前环境配置的空投合约。
     *
     * @param contractCallService 负责 ABI 编解码和 JSON-RPC 请求的只读调用服务
     * @param airdropContractAddress 当前链上保存奖励资金和领取记录的空投合约地址
     */
    public AirdropService(
            ContractCallService contractCallService,
            @Value("${web3.airdrop-contract-address}") String airdropContractAddress
    ) {
        this.contractCallService = contractCallService;
        this.airdropContractAddress = airdropContractAddress;
    }

    /**
     * 读取空投合约认可的项目方公钥地址。
     *
     * @return 链上 {@code authorizedSigner()} 的返回值
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public String projectAddress() throws IOException {
        return contractCallService.call(airdropContractAddress, "authorizedSigner", List.of(), Address.class)
                .getValue();
    }

    /**
     * 查询指定用户是否已经使用此 nonce 领取奖励。
     *
     * <p>读取空投合约的 {@code usedNonces(address,uint256)} 映射。同一个 nonce 可以分别用于不同用户。
     * 返回 {@code false} 时，签名、有效期和空投资金仍需在实际领取交易中通过合约校验。
     *
     * @param userAddress 领取凭证中指定的普通用户钱包地址
     * @param claimNonce 项目方在领取凭证里指定的 nonce，范围为 Solidity {@code uint256}
     * @return 最新区块中已记录该用户和 nonce 时返回 {@code true}，否则返回 {@code false}
     * @throws IOException RPC 调用或返回值解码失败时抛出
     */
    public boolean isNonceUsed(String userAddress, BigInteger claimNonce) throws IOException {
        return contractCallService.call(
                airdropContractAddress,
                "usedNonces",
                List.of(new Address(userAddress), new Uint256(claimNonce)),
                Bool.class
        ).getValue();
    }
}
