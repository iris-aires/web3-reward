"use client";

import { useEffect, useRef, useState } from "react";
import { AnimatedDie } from "./animated-die";
import { encodeFunctionData, maxUint256, type Hex } from "viem";
import { useLocale } from "./locale-provider";
import { messages } from "./messages";
import { addressPattern, firstUserAddress, type EthereumProvider } from "./wallet";

const airdropContractAddress = process.env.NEXT_PUBLIC_AIRDROP_CONTRACT_ADDRESS ?? "";
const signaturePattern = /^0x[0-9a-fA-F]{130}$/;
const hashPattern = /^0x[0-9a-fA-F]{64}$/;
const claimAbi = [{
  type: "function",
  name: "claim",
  stateMutability: "nonpayable",
  inputs: [
    { name: "amount", type: "uint256" },
    { name: "nonce", type: "uint256" },
    { name: "deadline", type: "uint256" },
    { name: "signature", type: "bytes" },
  ],
  outputs: [],
}] as const;

type ClaimError =
  | "diceError"
  | "claimVoucherRequestFailed"
  | "claimIssuerUnavailable"
  | "claimAlreadyUsed"
  | "claimInvalidVoucher"
  | "claimWrongRecipient"
  | "claimExpired"
  | "claimNoGas"
  | "claimPreflightFailed"
  | "claimRejected"
  | "claimSubmissionFailed";

type DiceRound = {
  id: string;
  point: number;
  rewardRwt: number;
  claimed: boolean;
};

type Submission = {
  hash: string;
  roundId: string;
  userAddress: string;
  phase: "pending" | "confirmed" | "reverted";
};

function parseRound(value: unknown): DiceRound {
  if (!value || typeof value !== "object") throw new Error("Expected a dice round");
  const { id, point, rewardRwt, claimed } = value as Record<string, unknown>;
  if (typeof id !== "string" || !/^[0-9a-f-]{36}$/i.test(id)
    || typeof point !== "number" || !Number.isInteger(point) || point < 1 || point > 6
    || rewardRwt !== (point > 3 ? point : 0) || typeof claimed !== "boolean") {
    throw new Error("Invalid dice round");
  }
  return { id, point, rewardRwt, claimed };
}

async function fetchLatestRound(userAddress: string, signal?: AbortSignal): Promise<DiceRound | null> {
  const response = await fetch(`/api/token/airdrop/dice/${userAddress}`, {
    cache: "no-store",
    signal,
  });
  if (!response.ok) throw new Error("Could not load dice round");
  return response.status === 204 ? null : parseRound(await response.json());
}

function parseUint256(value: unknown): bigint {
  if (typeof value !== "string" || !/^(0|[1-9][0-9]{0,77})$/.test(value)) {
    throw new Error("Expected a decimal uint256 string");
  }
  const parsed = BigInt(value);
  if (parsed > maxUint256) throw new Error("Value exceeds uint256");
  return parsed;
}

function parseVoucher(input: string) {
  const voucher: unknown = JSON.parse(input);
  if (!voucher || typeof voucher !== "object" || Array.isArray(voucher)) {
    throw new Error("Expected a claim voucher object");
  }
  const { recipient, amount, nonce, deadline, signature } = voucher as Record<string, unknown>;
  if (typeof recipient !== "string" || !addressPattern.test(recipient)
    || typeof signature !== "string" || !signaturePattern.test(signature)) {
    throw new Error("Invalid recipient or signature");
  }
  const rawAmount = parseUint256(amount);
  if (!rawAmount) throw new Error("Claim amount must be positive");
  return {
    recipient,
    amount: rawAmount,
    nonce: parseUint256(nonce),
    deadline: parseUint256(deadline),
    signature: signature as Hex,
  };
}

function isWalletRejection(error: unknown) {
  return !!error && typeof error === "object" && "code" in error && error.code === 4001;
}

export function ClaimPanel({
  connectedUserAddress,
  walletChainMatches,
  expectedWalletChainId,
  onConfirmed,
}: {
  connectedUserAddress: string | null;
  walletChainMatches: boolean;
  expectedWalletChainId: string;
  onConfirmed: (userAddress: string) => void;
}) {
  const { locale } = useLocale();
  const copy = messages[locale];
  const [round, setRound] = useState<DiceRound | null>(null);
  const [roundLoaded, setRoundLoaded] = useState(false);
  const [rolling, setRolling] = useState(false);
  const rollRequestId = useRef<string | null>(null);
  const [walletPending, setWalletPending] = useState(false);
  const [checkingReceipt, setCheckingReceipt] = useState(false);
  const [error, setError] = useState<ClaimError | null>(null);
  const [submission, setSubmission] = useState<Submission | null>(null);
  const contractConfigured = addressPattern.test(airdropContractAddress);

  useEffect(() => {
    if (!connectedUserAddress || !walletChainMatches) return;
    setRoundLoaded(false);
    const controller = new AbortController();
    const loadRecentRound = async () => {
      try {
        const recentRound = await fetchLatestRound(connectedUserAddress, controller.signal);
        if (!controller.signal.aborted) setRound(recentRound);
      } catch {
        if (!controller.signal.aborted) setError("diceError");
      } finally {
        if (!controller.signal.aborted) setRoundLoaded(true);
      }
    };
    void loadRecentRound();
    return () => controller.abort();
  }, [connectedUserAddress, walletChainMatches]);

  async function rollDice() {
    if (!connectedUserAddress || !walletChainMatches || !roundLoaded || rolling || walletPending
      || submission?.phase === "pending") return;

    setRolling(true);
    setSubmission(null);
    setError(null);
    const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const animation = new Promise((resolve) => setTimeout(resolve, reduceMotion ? 0 : 950));
    try {
      const requestId = rollRequestId.current ?? window.crypto.randomUUID();
      rollRequestId.current = requestId;
      const response = await fetch("/api/token/airdrop/dice/rolls", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ userAddress: connectedUserAddress, requestId }),
        signal: AbortSignal.timeout(12000),
      });
      if (!response.ok) throw new Error("Dice roll failed");
      const result = parseRound(await response.json());
      await animation;
      rollRequestId.current = null;
      setRound(result);
    } catch {
      await animation;
      setError("diceError");
    } finally {
      setRolling(false);
    }
  }

  async function checkReceipt(provider: EthereumProvider, pending: Submission) {
    setCheckingReceipt(true);
    try {
      for (let attempt = 0; attempt < 12; attempt++) {
        if (await provider.request({ method: "eth_chainId" }) !== expectedWalletChainId) return;
        const receipt = await provider.request({
          method: "eth_getTransactionReceipt",
          params: [pending.hash],
        });
        if (receipt && typeof receipt === "object" && "status" in receipt) {
          if (receipt.status === "0x1") {
            setSubmission({ ...pending, phase: "confirmed" });
            setRound((current) => current?.id === pending.roundId ? { ...current, claimed: true } : current);
            onConfirmed(pending.userAddress);
            return;
          }
          if (receipt.status === "0x0") {
            setSubmission({ ...pending, phase: "reverted" });
            return;
          }
        }
        await new Promise((resolve) => setTimeout(resolve, 1000));
      }
    } catch {
      // 交易已提交时保留哈希，允许在钱包恢复连接后再次查回执。
    } finally {
      setCheckingReceipt(false);
    }
  }

  async function submitClaim() {
    const provider = window.ethereum;
    if (!provider || !connectedUserAddress || !walletChainMatches || !contractConfigured
      || !round || !round.rewardRwt || round.claimed || rolling || walletPending
      || submission?.phase === "pending") return;

    setError(null);
    setSubmission(null);
    setWalletPending(true);
    let failure: ClaimError = "claimVoucherRequestFailed";
    try {
      const response = await fetch("/api/token/airdrop/vouchers", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ userAddress: connectedUserAddress, roundId: round.id }),
        signal: AbortSignal.timeout(12000),
      });
      if (response.status === 409) {
        setError("claimAlreadyUsed");
        const latest = await fetchLatestRound(connectedUserAddress, AbortSignal.timeout(8000))
          .catch(() => round);
        setRound(latest);
        return;
      }
      if (!response.ok) {
        setError(response.status === 503 ? "claimIssuerUnavailable" : "claimVoucherRequestFailed");
        return;
      }

      let voucher: ReturnType<typeof parseVoucher>;
      try {
        voucher = parseVoucher(await response.text());
        if (voucher.amount !== BigInt(round.rewardRwt) * 10n ** 18n) throw new Error("Unexpected reward");
      } catch {
        setError("claimInvalidVoucher");
        return;
      }
      if (voucher.recipient.toLowerCase() !== connectedUserAddress.toLowerCase()) {
        setError("claimWrongRecipient");
        return;
      }
      if (voucher.deadline < BigInt(Math.floor(Date.now() / 1000))) {
        setError("claimExpired");
        return;
      }

      failure = "claimPreflightFailed";
      const data = encodeFunctionData({
        abi: claimAbi,
        functionName: "claim",
        args: [voucher.amount, voucher.nonce, voucher.deadline, voucher.signature],
      });
      const transaction = { from: connectedUserAddress, to: airdropContractAddress, data };
      const walletMatches = async () => {
        const account = firstUserAddress(await provider.request({ method: "eth_accounts" }));
        const chain = await provider.request({ method: "eth_chainId" });
        return account?.toLowerCase() === voucher.recipient.toLowerCase() && chain === expectedWalletChainId;
      };

      if (!(await walletMatches())) {
        setError("claimPreflightFailed");
        return;
      }
      const gasBalance = await provider.request({
        method: "eth_getBalance",
        params: [connectedUserAddress, "latest"],
      });
      if (gasBalance === "0x0") {
        setError("claimNoGas");
        return;
      }

      try {
        const code = await provider.request({ method: "eth_getCode", params: [airdropContractAddress, "latest"] });
        if (typeof code !== "string" || code === "0x") throw new Error("Missing airdrop contract");
        await provider.request({ method: "eth_call", params: [transaction, "latest"] });
      } catch {
        setError("claimPreflightFailed");
        return;
      }
      if (!(await walletMatches())) {
        setError("claimPreflightFailed");
        return;
      }

      failure = "claimSubmissionFailed";
      const hash = await provider.request({ method: "eth_sendTransaction", params: [transaction] });
      if (typeof hash !== "string" || !hashPattern.test(hash)) throw new Error("Invalid transaction hash");

      const pending: Submission = {
        hash, roundId: round.id, userAddress: connectedUserAddress, phase: "pending",
      };
      setSubmission(pending);
      setWalletPending(false);
      await checkReceipt(provider, pending);
    } catch (caught) {
      setError(isWalletRejection(caught) ? "claimRejected" : failure);
    } finally {
      setWalletPending(false);
    }
  }

  const pendingReward = !!round?.rewardRwt && !round.claimed;
  const restoring = !!connectedUserAddress && walletChainMatches && !roundLoaded;
  const busy = rolling || walletPending || submission?.phase === "pending";
  let resultText = copy.diceReady;
  if (rolling) resultText = copy.diceRolling;
  else if (restoring) resultText = copy.diceRestoring;
  else if (round?.claimed) resultText = copy.diceClaimed(round.rewardRwt);
  else if (round) resultText = round.rewardRwt ? copy.diceWin(round.point) : copy.diceMiss(round.point);

  return (
    <section className="panel dice-game" aria-labelledby="dice-heading">
      <AnimatedDie point={round?.point ?? 1} rolling={rolling} />

      <div className="dice-game-copy">
        <p className="dice-mode">{copy.diceMode}</p>
        <h2 id="dice-heading">{copy.diceHeading}</h2>
        <p className="dice-rules">{copy.diceRules}</p>
        <p className="dice-lead" aria-live="polite">{resultText}</p>

        {pendingReward ? (
          <button
            type="button"
            className="query-button"
            disabled={!contractConfigured || !connectedUserAddress || !walletChainMatches || busy}
            onClick={submitClaim}
          >
            {walletPending ? copy.claimCheckWallet : copy.diceClaim}
          </button>
        ) : (
          <button
            type="button"
            className="query-button"
            disabled={!connectedUserAddress || !walletChainMatches || restoring || busy}
            onClick={rollDice}
          >
            {rolling ? copy.diceRolling : round ? copy.diceRollAgain : copy.diceRoll}
          </button>
        )}

        {!connectedUserAddress && <p className="feedback">{copy.claimConnectWallet}</p>}
        {connectedUserAddress && !walletChainMatches && <p className="feedback">{copy.claimSwitchNetwork}</p>}
        {pendingReward && !contractConfigured && <p className="feedback error">{copy.claimMissingContract}</p>}
        {error && <p className="feedback error" role="alert">{copy[error]}</p>}
        {submission && (
          <div className="claim-result" aria-live="polite">
            <p>{submission.phase === "confirmed"
              ? copy.claimConfirmed
              : submission.phase === "reverted"
                ? copy.claimReverted
                : copy.claimPending}</p>
            <code>{submission.hash}</code>
            {submission.phase === "pending" && !checkingReceipt && (
              <button
                type="button"
                className="retry"
                disabled={!walletChainMatches}
                onClick={() => {
                  if (window.ethereum) void checkReceipt(window.ethereum, submission);
                }}
              >
                {copy.claimCheckReceipt}
              </button>
            )}
          </div>
        )}
      </div>
    </section>
  );
}
