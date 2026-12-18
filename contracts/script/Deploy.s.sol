// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import {Script} from "forge-std/Script.sol";
import {console} from "forge-std/console.sol";

import {RewardToken} from "../src/RewardToken.sol";
import {Airdrop} from "../src/Airdrop.sol";

contract Deploy is Script {
    // 空投合约初始奖励资金池
    uint256 public constant AIRDROP_AMOUNT = 100_000 * 10 ** 18;

    function run() external {
        // 1. 读取环境变量
        address deployerEoaAddress = vm.envAddress("DEPLOYER_EOA_ADDRESS");
        address projectAddress = vm.envAddress("PROJECT_ADDRESS");

        // 2. 限制只能部署到本地链
        require(block.chainid == 31337, "Local network only");

        console.log("========== Deployment Start ==========");
        console.log("Chain ID:", block.chainid);
        console.log("Deployer EOA:", deployerEoaAddress);
        console.log("Project Address:", projectAddress);

        // 3. 开始记录需要广播的交易
        vm.startBroadcast(deployerEoaAddress);

        // 4. 部署 ERC20 代币合约
        RewardToken rewardTokenContract = new RewardToken(deployerEoaAddress);

        // 5. 部署空投合约
        Airdrop airdropContract = new Airdrop(address(rewardTokenContract), projectAddress);

        // 6. 向空投合约转入 10 万枚 RWT
        bool success = rewardTokenContract.transfer(address(airdropContract), AIRDROP_AMOUNT);

        require(success, "Transfer failed");

        // 7. 停止记录交易
        vm.stopBroadcast();

        // 8. 打印部署结果
        console.log("========== Deployment Result ==========");

        console.log("RewardToken Address:", address(rewardTokenContract));
        console.log("Airdrop Address:", address(airdropContract));
        console.log("Project Address:", airdropContract.authorizedSigner());

        console.log("Total Supply (RWT):", rewardTokenContract.totalSupply() / 1e18);

        console.log("Deployer Balance (RWT):", rewardTokenContract.balanceOf(deployerEoaAddress) / 1e18);

        console.log("Airdrop Balance (RWT):", rewardTokenContract.balanceOf(address(airdropContract)) / 1e18);

        console.log("========== Deployment End ==========");
    }
}
