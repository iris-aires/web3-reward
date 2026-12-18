// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import {Test} from "forge-std/Test.sol";
import {ECDSA} from "@openzeppelin/contracts/utils/cryptography/ECDSA.sol";
import {Airdrop} from "../src/Airdrop.sol";
import {RewardToken} from "../src/RewardToken.sol";

contract AirdropTest is Test {
    RewardToken internal token;
    Airdrop internal drop;
    address internal projectAddress;
    uint256 internal projectSigningKey;
    address internal alice;
    address internal bob;
    uint256 internal deadline;
    uint256 internal constant REWARD = 100 * 1e18;
    uint256 internal constant POOL = 1000 * 1e18;
    uint256 internal constant NONCE = 10001;

    event Claimed(address indexed recipient, uint256 amount, uint256 indexed nonce);

    function setUp() public {
        // 项目方只负责签发领取凭证。初始代币由部署者（测试合约）持有。
        (projectAddress, projectSigningKey) = makeAddrAndKey("platform-test-only");
        alice = makeAddr("alice");
        bob = makeAddr("bob");
        token = new RewardToken(address(this));
        drop = new Airdrop(address(token), projectAddress);
        token.transfer(address(drop), POOL);
        deadline = block.timestamp + 1 days;
    }

    // 模拟后端：独立构造 EIP-712 Domain 和 Claim，签名格式为 r || s || v。
    function _sign(address recipient, uint256 amount, uint256 nonce) internal view returns (bytes memory) {
        bytes32 domain = keccak256(
            abi.encode(
                keccak256("EIP712Domain(string name,string version,uint256 chainId,address verifyingContract)"),
                keccak256("Airdrop"),
                keccak256("1"),
                block.chainid,
                address(drop)
            )
        );
        bytes32 structHash = keccak256(
            abi.encode(
                keccak256("Claim(address recipient,uint256 amount,uint256 nonce,uint256 deadline)"),
                recipient,
                amount,
                nonce,
                deadline
            )
        );
        bytes32 digest = keccak256(abi.encodePacked(hex"1901", domain, structHash));
        (uint8 v, bytes32 r, bytes32 s) = vm.sign(projectSigningKey, digest);
        return abi.encodePacked(r, s, v);
    }

    function _aliceSignature() internal view returns (bytes memory) {
        return _sign(alice, REWARD, NONCE);
    }

    function test_Deployment() public view {
        assertEq(address(drop.token()), address(token));
        assertEq(drop.authorizedSigner(), projectAddress);
        assertEq(token.balanceOf(address(drop)), POOL);
        assertFalse(drop.usedNonces(alice, NONCE));
    }

    function test_RevertWhen_ZeroToken() public {
        vm.expectRevert(Airdrop.ZeroAddress.selector);
        new Airdrop(address(0), projectAddress);
    }

    function test_RevertWhen_ZeroSigner() public {
        vm.expectRevert(abi.encodeWithSelector(Airdrop.InvalidSigner.selector, address(0)));
        new Airdrop(address(token), address(0));
    }

    function test_RevertWhen_TokenHasNoCode() public {
        vm.expectRevert(abi.encodeWithSelector(Airdrop.InvalidTokenContract.selector, alice));
        new Airdrop(alice, projectAddress);
    }

    function test_Claim_TransfersAndEmits() public {
        bytes memory sig = _aliceSignature();
        vm.expectEmit(true, true, false, true, address(drop));
        emit Claimed(alice, REWARD, NONCE);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        assertTrue(drop.usedNonces(alice, NONCE));
        assertEq(token.balanceOf(alice), REWARD);
        assertEq(token.balanceOf(address(drop)), POOL - REWARD);
        assertEq(token.balanceOf(projectAddress), 0);
    }

    function test_RevertWhen_AmountZero() public {
        vm.expectRevert(Airdrop.InvalidAmount.selector);
        vm.prank(alice);
        drop.claim(0, NONCE, deadline, "");
    }

    function test_Claim_ExactlyAtDeadline() public {
        bytes memory sig = _aliceSignature();
        vm.warp(deadline);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        assertEq(token.balanceOf(alice), REWARD);
    }

    function test_RevertWhen_Expired() public {
        bytes memory sig = _aliceSignature();
        vm.warp(deadline + 1);
        vm.expectRevert(abi.encodeWithSelector(Airdrop.SignatureExpired.selector, deadline));
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        assertFalse(drop.usedNonces(alice, NONCE));
    }

    function test_RevertWhen_Replayed() public {
        bytes memory sig = _aliceSignature();
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        vm.expectRevert(abi.encodeWithSelector(Airdrop.AlreadyClaimed.selector, alice, NONCE));
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        assertEq(token.balanceOf(alice), REWARD);
    }

    function test_DifferentUsersCanUseSameNonce() public {
        bytes memory a = _aliceSignature();
        bytes memory b = _sign(bob, REWARD, NONCE);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, a);
        vm.prank(bob);
        drop.claim(REWARD, NONCE, deadline, b);
        assertEq(token.balanceOf(alice), REWARD);
        assertEq(token.balanceOf(bob), REWARD);
    }

    function test_RevertWhen_WrongCaller() public {
        bytes memory sig = _aliceSignature();
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(bob);
        drop.claim(REWARD, NONCE, deadline, sig);
    }

    function test_RevertWhen_AmountChanged() public {
        bytes memory sig = _aliceSignature();
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        drop.claim(REWARD + 1, NONCE, deadline, sig);
    }

    function test_RevertWhen_NonceChanged() public {
        bytes memory sig = _aliceSignature();
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        drop.claim(REWARD, NONCE + 1, deadline, sig);
    }

    function test_RevertWhen_DeadlineChanged() public {
        bytes memory sig = _aliceSignature();
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline + 1, sig);
    }

    function test_RevertWhen_UnauthorizedSigner() public {
        (, projectSigningKey) = makeAddrAndKey("untrusted-test-only");
        bytes memory sig = _aliceSignature();
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
    }

    function test_RevertWhen_MalformedSignature() public {
        // recover 自身会先抛错，控制流不会到达 Airdrop.InvalidSignature。
        vm.expectRevert(abi.encodeWithSelector(ECDSA.ECDSAInvalidSignatureLength.selector, uint256(2)));
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, hex"1234");
    }

    function test_RevertWhen_ChainChanged() public {
        bytes memory sig = _aliceSignature();
        vm.chainId(block.chainid + 1);
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
    }

    function test_RevertWhen_VerifyingContractChanged() public {
        bytes memory sig = _aliceSignature();
        Airdrop other = new Airdrop(address(token), projectAddress);
        token.transfer(address(other), POOL);
        vm.expectRevert(Airdrop.InvalidSignature.selector);
        vm.prank(alice);
        other.claim(REWARD, NONCE, deadline, sig);
    }

    function test_InsufficientPoolThenRetry() public {
        // 奖励池恰好缺一个最小单位。补齐后，原授权可以重试。
        uint256 amount = POOL + 1;
        bytes memory sig = _sign(alice, amount, NONCE);
        vm.expectRevert(abi.encodeWithSelector(Airdrop.InsufficientRewardBalance.selector, POOL, amount));
        vm.prank(alice);
        drop.claim(amount, NONCE, deadline, sig);
        assertFalse(drop.usedNonces(alice, NONCE));
        assertEq(token.balanceOf(alice), 0);
        token.transfer(address(drop), 1);
        vm.prank(alice);
        drop.claim(amount, NONCE, deadline, sig);
        assertTrue(drop.usedNonces(alice, NONCE));
        assertEq(token.balanceOf(alice), amount);
        assertEq(token.balanceOf(address(drop)), 0);
    }

    function test_TransferRevertRollsBackNonce() public {
        // 模拟外部转账回退，覆盖写入 nonce 之后的失败路径。
        bytes memory sig = _aliceSignature();
        bytes memory reason = abi.encodeWithSignature("Error(string)", "transfer blocked");
        vm.mockCallRevert(address(token), abi.encodeWithSignature("transfer(address,uint256)", alice, REWARD), reason);
        vm.expectRevert(reason);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, sig);
        vm.clearMockedCalls();
        assertFalse(drop.usedNonces(alice, NONCE));
        assertEq(token.balanceOf(address(drop)), POOL);
        assertEq(token.balanceOf(alice), 0);
    }

    // 记录当前业务边界：同一天两份不同 nonce 的合法授权都能使用，金额由平台决定。
    function test_TwoAuthorizationsSameDay() public {
        bytes memory a = _aliceSignature();
        bytes memory b = _sign(alice, 2 * REWARD, NONCE + 1);
        vm.prank(alice);
        drop.claim(REWARD, NONCE, deadline, a);
        vm.prank(alice);
        drop.claim(2 * REWARD, NONCE + 1, deadline, b);
        assertEq(token.balanceOf(alice), 3 * REWARD);
    }
}
