package com.web3.reward.dto;

/**
 * 奖励代币的只读信息。
 *
 * @param address 奖励代币合约地址
 * @param name 代币全称
 * @param symbol 代币符号
 * @param decimals 代币的小数精度
 * @param totalSupplyRaw 以最小单位表示的总供应量，按十进制字符串传输
 * @param totalSupply 按代币精度换算后的总供应量，按十进制字符串传输
 */
public record TokenInfo(
        String address,
        String name,
        String symbol,
        int decimals,
        String totalSupplyRaw,
        String totalSupply
) {
}
