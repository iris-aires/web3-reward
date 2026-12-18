package com.web3.reward.service;

import org.springframework.stereotype.Service;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.core.methods.response.EthCall;

import java.io.IOException;
import java.util.List;

/**
 * 为链上的只读合约查询封装 Web3j 的 ABI 编解码和 JSON-RPC 交互。
 *
 * <p>业务服务提供合约地址和 ABI 类型。本服务将其编码为 calldata，通过
 * {@code eth_call} 在节点上执行，再将返回的十六进制数据解码为一个 Web3j ABI 类型。
 */
@Service
public class ContractCallService {

    private final Web3j web3j;

    /**
     * 创建使用指定以太坊节点连接的只读调用服务。
     *
     * @param web3j 由 Spring 配置的 Web3j 客户端，使用当前环境的节点 RPC 地址
     */
    public ContractCallService(Web3j web3j) {
        this.web3j = web3j;
    }

    /**
     * 在最新区块执行一次合约调用，解码单个 ABI 返回值。
     *
     * <p>参数按 Solidity ABI 中的顺序传入。查询当前项目的合约公开读取方法时，
     * 请求的发送者为空，节点模拟执行并返回数据，不广播交易，也不写入链上状态。
     *
     * @param contractAddress 被调用的链上合约地址
     * @param method Solidity 方法名，例如 {@code balanceOf}
     * @param inputs 方法的 ABI 参数，无参数时传入空列表
     * @param outputType 单个返回值的 ABI 类型，例如 {@code Uint256.class}
     * @param <T> Web3j ABI 返回值类型
     * @return 完成 ABI 解码的值，业务服务可通过 {@code getValue()} 读取 Java 值
     * @throws IOException 节点连接失败、RPC 返回错误、合约回退或返回数据无法解码时抛出
     */
    public <T extends Type<?>> T call(
            String contractAddress, String method, List<Type> inputs, Class<T> outputType
    ) throws IOException {
        Function function = new Function(method, inputs, List.of(TypeReference.create(outputType)));
        Transaction transaction = Transaction.createEthCallTransaction(
                null, contractAddress, FunctionEncoder.encode(function)
        );
        EthCall response = web3j.ethCall(transaction, DefaultBlockParameterName.LATEST).send();
        if (response.hasError()) {
            throw new IOException("eth_call " + method + " failed with RPC code " + response.getError().getCode());
        }
        if (response.isReverted()) {
            throw new IOException("eth_call " + method + " reverted");
        }

        String data = response.getValue();
        if (data == null || !data.startsWith("0x") || data.length() <= 2
                || (data.length() - 2) % 64 != 0) {
            throw new IOException("eth_call " + method + " returned no data or an invalid ABI payload");
        }

        List<Type> decoded;
        try {
            decoded = FunctionReturnDecoder.decode(data, function.getOutputParameters());
        } catch (RuntimeException exception) {
            throw new IOException("Could not decode eth_call " + method, exception);
        }
        if (decoded.size() != 1 || !outputType.isInstance(decoded.get(0))) {
            throw new IOException("eth_call " + method + " returned an unexpected ABI type");
        }
        return outputType.cast(decoded.get(0));
    }
}
