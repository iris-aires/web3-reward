// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import {ERC20} from "@openzeppelin/contracts/token/ERC20/ERC20.sol";

/// @title RewardToken
/// @notice 用于用户签到及任务奖励的固定供应量 ERC20 代币
contract RewardToken is ERC20 {
    //  1: 定义固定发行总量
    uint256 public constant INITIAL_SUPPLY = 1_000_000 * 10 ** 18;

    /// @notice : 构造函数
    /// @param initialReceiver 初始代币接收地址
    constructor(address initialReceiver) ERC20("Reward Token", "RWT") {
        _mint(initialReceiver, INITIAL_SUPPLY);
    }
}
