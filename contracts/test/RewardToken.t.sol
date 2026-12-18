// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import {Test} from "forge-std/Test.sol";
import {IERC20Errors} from "@openzeppelin/contracts/interfaces/draft-IERC6093.sol";
import {RewardToken} from "../src/RewardToken.sol";

contract RewardTokenTest is Test {
    RewardToken internal token;

    // 测试账户
    address internal initialReceiver;
    address internal recipient;
    address internal spender;

    // 代币精度和预期发行总量
    uint256 internal constant UNIT = 1e18;
    uint256 internal constant EXPECTED_SUPPLY = 1_000_000 * UNIT;

    // 每个测试用例执行前初始化
    function setUp() public {
        initialReceiver = makeAddr("initialReceiver");
        recipient = makeAddr("recipient");
        spender = makeAddr("spender");

        token = new RewardToken(initialReceiver);
    }

    // 1. 测试代币名称
    function test_Name() public view {
        assertEq(token.name(), "Reward Token");
    }

    // 2. 测试代币符号
    function test_Symbol() public view {
        assertEq(token.symbol(), "RWT");
    }

    // 3. 测试代币精度
    function test_Decimals() public view {
        assertEq(token.decimals(), 18);
    }

    // 4. 测试发行总量
    function test_TotalSupply() public view {
        assertEq(token.INITIAL_SUPPLY(), EXPECTED_SUPPLY);
        assertEq(token.totalSupply(), EXPECTED_SUPPLY);
    }

    // 5. 测试初始余额
    function test_InitialBalance() public view {
        assertEq(token.balanceOf(initialReceiver), EXPECTED_SUPPLY);
        assertEq(token.balanceOf(address(this)), 0);
        assertEq(token.balanceOf(recipient), 0);
    }

    // 6. 测试正常转账
    function test_Transfer() public {
        uint256 amount = 100 * UNIT;

        // 模拟 initialReceiver 发起转账
        vm.prank(initialReceiver);

        bool success = token.transfer(recipient, amount);

        assertTrue(success);
        assertEq(token.balanceOf(initialReceiver), EXPECTED_SUPPLY - amount);
        assertEq(token.balanceOf(recipient), amount);
        assertEq(token.totalSupply(), EXPECTED_SUPPLY);
    }

    // 7. 测试余额不足时交易回退
    function test_RevertWhen_InsufficientBalance() public {
        uint256 amount = EXPECTED_SUPPLY + 1;

        // 预期抛出余额不足异常
        vm.expectRevert(
            abi.encodeWithSelector(
                IERC20Errors.ERC20InsufficientBalance.selector, initialReceiver, EXPECTED_SUPPLY, amount
            )
        );

        vm.prank(initialReceiver);
        token.transfer(recipient, amount);

        // 验证交易回退后余额不变
        assertEq(token.balanceOf(initialReceiver), EXPECTED_SUPPLY);
        assertEq(token.balanceOf(recipient), 0);
    }

    // 8. 测试初始接收地址为零地址
    function test_RevertWhen_ZeroReceiver() public {
        vm.expectRevert(abi.encodeWithSelector(IERC20Errors.ERC20InvalidReceiver.selector, address(0)));

        new RewardToken(address(0));
    }

    // 9. 测试授权
    function test_Approve() public {
        uint256 amount = 100 * UNIT;

        // 初始授权额度为0
        assertEq(token.allowance(initialReceiver, spender), 0);

        vm.prank(initialReceiver);
        bool success = token.approve(spender, amount);

        assertTrue(success);

        // 验证授权额度
        assertEq(token.allowance(initialReceiver, spender), amount);

        // 授权不会直接转移代币
        assertEq(token.balanceOf(initialReceiver), EXPECTED_SUPPLY);
        assertEq(token.balanceOf(spender), 0);
    }

    // 10. 测试授权转账
    function test_TransferFrom() public {
        uint256 approveAmount = 100 * UNIT;
        uint256 transferAmount = 40 * UNIT;

        // initialReceiver 授权 spender 使用100 RWT
        vm.prank(initialReceiver);
        token.approve(spender, approveAmount);

        // spender 将其中40 RWT转给recipient
        vm.prank(spender);
        bool success = token.transferFrom(initialReceiver, recipient, transferAmount);

        assertTrue(success);

        // 验证剩余授权额度为60 RWT
        assertEq(token.allowance(initialReceiver, spender), approveAmount - transferAmount);

        // 验证各账户余额
        assertEq(token.balanceOf(initialReceiver), EXPECTED_SUPPLY - transferAmount);

        assertEq(token.balanceOf(recipient), transferAmount);
        assertEq(token.balanceOf(spender), 0);

        // 验证发行总量不变
        assertEq(token.totalSupply(), EXPECTED_SUPPLY);
    }
}
