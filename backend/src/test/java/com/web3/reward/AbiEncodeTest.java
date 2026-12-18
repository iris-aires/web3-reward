package com.web3.reward;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.Address;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.abi.datatypes.generated.Uint256;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.core.methods.response.EthCall;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
@SpringBootTest
class AbiEncodeTest {
    @Autowired
    private Web3j web3j;
    @Value("${web3.reward-token-contract-address}")
    private String rewardTokenContractAddress;
    @Value("${USER_ALICE_ADDRESS}")
    private String aliceUserAddress;
    @Value("${web3.anvil-chain-id}")
    private BigInteger expectedChainId;

    @Test
    void testEncodeBalanceOf() throws IOException {

        // 1. 定义合约方法
        Function function = new Function(
                "balanceOf",
                List.of(new Address(aliceUserAddress)),
                List.of(new TypeReference<Uint256>() {})
        );

        // 2. ABI 编码
        String calldata = FunctionEncoder.encode(function);

        // 3. 打印结果
        System.out.println("Calldata: " + calldata);

        // 4. 对比 Cast 生成的结果
        assertEquals(
                "0x70a08231" + "0".repeat(24) + Numeric.cleanHexPrefix(aliceUserAddress).toLowerCase(Locale.ROOT),
                calldata
        );

        assertEquals(expectedChainId, web3j.ethChainId().send().getChainId());

        Transaction transaction = Transaction.createEthCallTransaction(
                null,
                rewardTokenContractAddress,
                calldata
        );
        EthCall response = web3j.ethCall(
                transaction,
                DefaultBlockParameterName.LATEST
        ).send();

        if (response.hasError()) {
            throw new RuntimeException(
                    response.getError().getMessage()
            );
        }

        String result = response.getValue();

        System.out.println("合约返回值：" + result);

        // 5. 对合约返回值进行 ABI 解码
        List<Type> decoded = FunctionReturnDecoder.decode(
                result,
                function.getOutputParameters()
        );

        assertEquals(1, decoded.size(), "Expected balanceOf data. Check the Anvil deployment and token address.");

        // 6. 获取余额
        BigInteger balance = (BigInteger) decoded.get(0).getValue();

        System.out.println("原始余额：" + balance);

        // 7. 根据代币精度转换余额
        BigDecimal tokenBalance = new BigDecimal(balance)
                .movePointLeft(18);

        System.out.println("RWT余额：" + tokenBalance.toPlainString());
    }
}
