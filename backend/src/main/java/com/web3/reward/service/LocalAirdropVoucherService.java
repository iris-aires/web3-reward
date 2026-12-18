package com.web3.reward.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.methods.response.EthChainId;
import org.web3j.protocol.core.methods.response.EthSign;
import org.web3j.protocol.http.HttpService;

import java.io.IOException;
import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 为本地 Anvil 演示领取签发 EIP-712 凭证。
 *
 * <p>奖励数量和 nonce 由服务器生成的骰子回合决定，空投合约按地址和 nonce 防止重复领取。
 */
@Service
public class LocalAirdropVoucherService {

    private static final BigInteger LOCAL_CHAIN_ID = BigInteger.valueOf(31337);
    private static final BigInteger RWT_UNIT = BigInteger.TEN.pow(18);
    private static final long VOUCHER_LIFETIME_SECONDS = 3600;
    private static final Pattern LOCAL_RPC = Pattern.compile("http://(?:127\\.0\\.0\\.1|localhost):[0-9]+/?");
    private static final Pattern SIGNATURE = Pattern.compile("0x[0-9a-fA-F]{130}");
    private static final Map<String, List<Map<String, String>>> CLAIM_TYPES = Map.of(
            "EIP712Domain", List.of(
                    field("name", "string"),
                    field("version", "string"),
                    field("chainId", "uint256"),
                    field("verifyingContract", "address")
            ),
            "Claim", List.of(
                    field("recipient", "address"),
                    field("amount", "uint256"),
                    field("nonce", "uint256"),
                    field("deadline", "uint256")
            )
    );

    private final Web3j web3j;
    private final HttpService web3jRpc;
    private final AirdropService airdropService;
    private final String projectAddress;
    private final String airdropContractAddress;
    private final boolean localVoucherIssuanceEnabled;

    public LocalAirdropVoucherService(
            Web3j web3j,
            HttpService web3jRpc,
            AirdropService airdropService,
            @Value("${web3.anvil-rpc-url}") String anvilRpcUrl,
            @Value("${web3.project-address}") String projectAddress,
            @Value("${web3.airdrop-contract-address}") String airdropContractAddress,
            @Value("${web3.local-vouchers-enabled}") boolean localVouchersEnabled
    ) {
        this.web3j = web3j;
        this.web3jRpc = web3jRpc;
        this.airdropService = airdropService;
        this.projectAddress = projectAddress;
        this.airdropContractAddress = airdropContractAddress;
        this.localVoucherIssuanceEnabled = localVouchersEnabled && LOCAL_RPC.matcher(anvilRpcUrl).matches();
    }

    /**
     * 由 Anvil 中的项目方账户签发一份有效期为一小时的网页领取凭证。
     *
     * @param userAddress 已通过格式校验的用户钱包地址，合约将奖励发给该地址
     * @param rewardRwt 服务端记录的中奖点数，表示要发放的整数 RWT
     * @param claimNonce 服务器为本轮奖励派生的链上 nonce
     * @return 传给前端的领取凭证，全部整数以十进制字符串表示
     * @throws IOException 节点请求失败、项目方地址与合约配置不同或节点未返回有效签名
     * @throws ResponseStatusException 本地签发未启用、链 ID 不符或该地址已经领取时抛出
     */
    public ClaimVoucher issue(String userAddress, int rewardRwt, BigInteger claimNonce) throws IOException {
        verifyLocalChain();
        if (rewardRwt < 4 || rewardRwt > 6) {
            throw new IllegalArgumentException("Invalid dice reward");
        }
        BigInteger rewardAmount = RWT_UNIT.multiply(BigInteger.valueOf(rewardRwt));

        if (!projectAddress.equalsIgnoreCase(airdropService.projectAddress())) {
            throw new IOException("Configured project address does not match the airdrop signer");
        }
        if (airdropService.isNonceUsed(userAddress, claimNonce)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Wallet has already claimed this dice reward");
        }

        long deadline = Instant.now().getEpochSecond() + VOUCHER_LIFETIME_SECONDS;
        Map<String, Object> typedData = Map.of(
                "types", CLAIM_TYPES,
                "primaryType", "Claim",
                "domain", Map.of(
                        "name", "Airdrop",
                        "version", "1",
                        "chainId", LOCAL_CHAIN_ID,
                        "verifyingContract", airdropContractAddress
                ),
                "message", Map.of(
                        "recipient", userAddress,
                        "amount", rewardAmount.toString(),
                        "nonce", claimNonce.toString(),
                        "deadline", deadline
                )
        );

        EthSign signed = new Request<>(
                "eth_signTypedData_v4", List.of(projectAddress, typedData), web3jRpc, EthSign.class
        ).send();
        String signature = signed.getSignature();
        if (signed.hasError() || signature == null || !SIGNATURE.matcher(signature).matches()) {
            throw new IOException("Local Anvil did not return a valid project signature");
        }
        return new ClaimVoucher(
                userAddress, rewardAmount.toString(), claimNonce.toString(), Long.toString(deadline), signature
        );
    }

    /**
     * 确认本地游戏已开启，且 RPC 节点报告的链 ID 与 Anvil 演示网络一致。
     *
     * @throws IOException 无法从节点读取链 ID
     * @throws ResponseStatusException 游戏未启用或 RPC 链 ID 不符
     */
    public void verifyLocalChain() throws IOException {
        if (!localVoucherIssuanceEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Local voucher issuance is disabled");
        }

        EthChainId chain = web3j.ethChainId().send();
        if (chain.hasError() || chain.getResult() == null) {
            throw new IOException("Could not verify the voucher issuer chain");
        }
        if (!LOCAL_CHAIN_ID.equals(chain.getChainId())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Voucher issuance requires Anvil chain 31337");
        }
    }

    private static Map<String, String> field(String name, String type) {
        return Map.of("name", name, "type", type);
    }

    /** 空投合约调用所需的签名和领取参数。 */
    public record ClaimVoucher(String recipient, String amount, String nonce, String deadline, String signature) {
    }
}
