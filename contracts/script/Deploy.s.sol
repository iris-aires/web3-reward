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
        address deployer = vm.envAddress("DEPLOYER_ADDRESS");
        address signer = vm.envAddress("SIGNER_ADDRESS");

        // 2. 限制只能部署到本地链
        require(block.chainid == 31337, "Local network only");

        console.log("========== Deployment Start ==========");
        console.log("Chain ID:", block.chainid);
        console.log("Deployer:", deployer);
        console.log("Authorized Signer:", signer);

        // 3. 开始记录需要广播的交易
        vm.startBroadcast(deployer);

        // 4. 部署 ERC20 代币合约
        RewardToken token = new RewardToken(deployer);

        // 5. 部署空投合约
        Airdrop airdrop = new Airdrop(address(token), signer);

        // 6. 向空投合约转入 10 万枚 RWT
        bool success = token.transfer(address(airdrop), AIRDROP_AMOUNT);

        require(success, "Transfer failed");

        // 7. 停止记录交易
        vm.stopBroadcast();

        // 8. 打印部署结果
        console.log("========== Deployment Result ==========");

        console.log("RewardToken Address:", address(token));
        console.log("Airdrop Address:", address(airdrop));
        console.log("Authorized Signer:", airdrop.authorizedSigner());

        console.log("Total Supply (RWT):", token.totalSupply() / 1e18);

        console.log("Deployer Balance (RWT):", token.balanceOf(deployer) / 1e18);

        console.log("Airdrop Balance (RWT):", token.balanceOf(address(airdrop)) / 1e18);

        console.log("========== Deployment End ==========");
    }
}
