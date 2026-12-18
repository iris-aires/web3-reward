// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import {IERC20} from "@openzeppelin/contracts/token/ERC20/IERC20.sol";

import {
    SafeERC20
} from "@openzeppelin/contracts/token/ERC20/utils/SafeERC20.sol";

import {ECDSA} from "@openzeppelin/contracts/utils/cryptography/ECDSA.sol";

import {EIP712} from "@openzeppelin/contracts/utils/cryptography/EIP712.sol";

import {
    ReentrancyGuard
} from "@openzeppelin/contracts/utils/ReentrancyGuard.sol";

contract Airdrop is EIP712, ReentrancyGuard {
    using SafeERC20 for IERC20;

    bytes32 public constant CLAIM_TYPEHASH =
        keccak256(
            "Claim(address recipient,uint256 amount,uint256 nonce,uint256 deadline)"
        );

    IERC20 public immutable token;

    /// @notice 项目方地址，用于验证领取凭证的 EIP-712 签名。
    address public immutable authorizedSigner;

    mapping(address => mapping(uint256 => bool)) public usedNonces;

    error ZeroAddress();

    error InvalidTokenContract(address token);

    error InvalidSigner(address signer);

    error InvalidAmount();
    error SignatureExpired(uint256 deadline);
    error AlreadyClaimed(address user, uint256 nonce);
    error InvalidSignature();
    error InsufficientRewardBalance(uint256 available, uint256 required);

    event Claimed(
        address indexed recipient,
        uint256 amount,
        uint256 indexed nonce
    );

    constructor(address rewardTokenContractAddress, address projectAddress) EIP712("Airdrop", "1") {
        // 领取代币地址不能为0地址
        if (rewardTokenContractAddress == address(0)) {
            revert ZeroAddress();
        }

        if (projectAddress == address(0)) {
            revert InvalidSigner(projectAddress);
        }

        if (rewardTokenContractAddress.code.length == 0) {
            revert InvalidTokenContract(rewardTokenContractAddress);
        }

        token = IERC20(rewardTokenContractAddress);
        authorizedSigner = projectAddress;
    }

    function claim(
        uint256 amount,
        uint256 nonce,
        uint256 deadline,
        bytes calldata signature
    ) external nonReentrant {
        if (amount == 0) {
            revert InvalidAmount();
        }

        if (deadline < block.timestamp) {
            revert SignatureExpired(deadline);
        }

        if (usedNonces[msg.sender][nonce]) {
            revert AlreadyClaimed(msg.sender, nonce);
        }

        bytes32 structHash = keccak256(
            abi.encode(CLAIM_TYPEHASH, msg.sender, amount, nonce, deadline)
        );
        bytes32 digest = _hashTypedDataV4(structHash);
        address recoveredSigner = ECDSA.recover(digest, signature);
        if (recoveredSigner != authorizedSigner) {
            revert InvalidSignature();
        }

        uint256 airDropTokenBalance = token.balanceOf(address(this));
        if (airDropTokenBalance < amount) {
            revert InsufficientRewardBalance(airDropTokenBalance, amount);
        }

        usedNonces[msg.sender][nonce] = true;

        token.safeTransfer(msg.sender, amount);

        emit Claimed(msg.sender, amount, nonce);
    }
}
