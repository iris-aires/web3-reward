"use client";

import { useEffect, useState, type FormEvent } from "react";
import { ClaimPanel } from "./claim-panel";
import { useLocale } from "./locale-provider";
import { messages } from "./messages";
import { addressPattern, firstUserAddress } from "./wallet";

const anvilChainId = process.env.NEXT_PUBLIC_ANVIL_CHAIN_ID ?? "31337";
const anvilWalletChainId = `0x${BigInt(anvilChainId).toString(16)}`;

type TokenInfo = {
  address: string;
  name: string;
  symbol: string;
  decimals: number;
  totalSupply: string;
};

type TokenBalance = {
  address: string;
  balance: string;
};

type RequestError = number | "network";
type RequestState<T> = { data: T; error?: never } | { error: RequestError; data?: never };
type WalletError = "walletUnavailable" | "noWalletAccount" | "walletConnectionFailed";

function useTokenRequest<T>(path: string | null, revision = 0) {
  const [result, setResult] = useState<{
    path: string;
    revision: number;
    state: RequestState<T>;
  }>();

  useEffect(() => {
    if (!path) return;

    const controller = new AbortController();
    const currentPath = path;
    async function load() {
      let state: RequestState<T>;
      try {
        const response = await fetch(currentPath, {
          signal: controller.signal,
          cache: "no-store",
        });
        if (!response.ok) {
          state = { error: response.status };
        } else {
          state = { data: (await response.json()) as T };
        }
      } catch {
        state = { error: "network" };
      }
      if (!controller.signal.aborted) setResult({ path: currentPath, revision, state });
    }
    void load();
    return () => controller.abort();
  }, [path, revision]);

  return result && result.path === path && result.revision === revision ? result.state : null;
}

function shortAddress(address: string) {
  return `${address.slice(0, 6)}…${address.slice(-4)}`;
}

function formatAmount(amount: string) {
  const [whole, fraction] = amount.split(".");
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  return fraction ? `${grouped}.${fraction}` : grouped;
}

export default function RewardPage() {
  const { locale, changeLocale } = useLocale();
  const copy = messages[locale];

  function showRequestError(error: RequestError) {
    return error === "network" ? copy.networkError : copy.httpError(error);
  }

  const [connectedUserAddress, setConnectedUserAddress] = useState<string | null>(null);
  const [walletChainId, setWalletChainId] = useState<string | null>(null);
  const [connecting, setConnecting] = useState(false);
  const [walletError, setWalletError] = useState<WalletError | null>(null);
  const [userAddressInput, setUserAddressInput] = useState("");
  const [addressError, setAddressError] = useState(false);
  const [lookupUserAddress, setLookupUserAddress] = useState<string | null>(null);
  const [tokenRevision, setTokenRevision] = useState(0);
  const [balanceRevision, setBalanceRevision] = useState(0);

  const token = useTokenRequest<TokenInfo>("/api/token/info", tokenRevision);
  const balance = useTokenRequest<TokenBalance>(
    lookupUserAddress ? `/api/token/balance/${lookupUserAddress}` : null,
    balanceRevision,
  );

  const rewardTokenContractAddress = token?.data?.address;
  const queriedUserAddress = balance?.data?.address;

  useEffect(() => {
    const provider = window.ethereum;
    if (!provider) return;

    function updateAccounts(value: unknown) {
      const nextUserAddress = firstUserAddress(value);
      setConnectedUserAddress(nextUserAddress);
      if (nextUserAddress) {
        setUserAddressInput(nextUserAddress);
        setLookupUserAddress(nextUserAddress);
        setAddressError(false);
      }
    }

    function updateChain(value: unknown) {
      setWalletChainId(typeof value === "string" ? value.toLowerCase() : null);
    }

    provider.on("accountsChanged", updateAccounts);
    provider.on("chainChanged", updateChain);
    let active = true;
    void provider.request({ method: "eth_accounts" }).then(
      (value) => { if (active) updateAccounts(value); },
      () => {},
    );
    void provider.request({ method: "eth_chainId" }).then(
      (value) => { if (active) updateChain(value); },
      () => {},
    );

    return () => {
      active = false;
      provider.removeListener("accountsChanged", updateAccounts);
      provider.removeListener("chainChanged", updateChain);
    };
  }, []);

  async function connectWallet() {
    const provider = window.ethereum;
    if (!provider) {
      setWalletError("walletUnavailable");
      return;
    }

    setConnecting(true);
    setWalletError(null);
    try {
      const userAddress = firstUserAddress(await provider.request({ method: "eth_requestAccounts" }));
      if (!userAddress) {
        setWalletError("noWalletAccount");
        return;
      }
      setConnectedUserAddress(userAddress);
      setUserAddressInput(userAddress);
      setLookupUserAddress(userAddress);
      setAddressError(false);
    } catch {
      setWalletError("walletConnectionFailed");
    } finally {
      setConnecting(false);
    }
  }

  function searchBalance(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const userAddress = userAddressInput.trim();
    if (!addressPattern.test(userAddress)) {
      setAddressError(true);
      return;
    }
    setAddressError(false);
    setLookupUserAddress(userAddress);
    setBalanceRevision((revision) => revision + 1);
  }

  function refreshClaimedBalance(userAddress: string) {
    setUserAddressInput(userAddress);
    setLookupUserAddress(userAddress);
    setAddressError(false);
    setBalanceRevision((revision) => revision + 1);
  }

  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand"><span className="brand-mark">R</span> Web3 Reward</div>
          <div className="topbar-actions">
            <div className="language-switch" role="group" aria-label={copy.language}>
              <button type="button" lang="zh-CN" aria-pressed={locale === "zh-CN"} onClick={() => changeLocale("zh-CN")}>
                中文
              </button>
              <button type="button" lang="en" aria-pressed={locale === "en"} onClick={() => changeLocale("en")}>
                English
              </button>
            </div>
            <button
              className="wallet-button"
              type="button"
              onClick={connectWallet}
              disabled={connecting || !!connectedUserAddress}
              title={connectedUserAddress ?? undefined}
            >
              {connecting
                ? copy.connecting
                : connectedUserAddress
                  ? shortAddress(connectedUserAddress)
                  : copy.connectWallet}
            </button>
          </div>
        </div>
      </header>

      <main className="console">
        <div className="intro">
          <div className="network"><span /> Anvil · {anvilChainId}</div>
          <h1>{copy.heading}</h1>
          <p>{copy.description}</p>
          {walletError && <p className="notice" role="alert">{copy[walletError]}</p>}
          {connectedUserAddress && walletChainId && walletChainId !== anvilWalletChainId && (
            <p className="notice">{copy.otherNetwork}</p>
          )}
        </div>

        <ClaimPanel
          key={connectedUserAddress ?? "disconnected"}
          connectedUserAddress={connectedUserAddress}
          walletChainMatches={walletChainId === anvilWalletChainId}
          expectedWalletChainId={anvilWalletChainId}
          onConfirmed={refreshClaimedBalance}
        />

        <div className="panels">
          <section className="panel supply" aria-labelledby="supply-heading">
            <h2 id="supply-heading">{copy.tokenInfo}</h2>
            <div className="supply-content" aria-live="polite">
              {token?.data ? (
                <>
                  <p className="metric-label">{copy.totalSupply}</p>
                  <p className="metric">{formatAmount(token.data.totalSupply)} <span>{token.data.symbol}</span></p>
                  <dl className="facts">
                    <div><dt>{copy.tokenName}</dt><dd>{token.data.name}</dd></div>
                    <div><dt>{copy.decimals}</dt><dd>{token.data.decimals}</dd></div>
                    <div className="contract"><dt>{copy.contractAddress}</dt><dd><code>{rewardTokenContractAddress}</code></dd></div>
                  </dl>
                </>
              ) : token?.error ? (
                <>
                  <p className="feedback" role="alert">{showRequestError(token.error)}</p>
                  <button className="retry" type="button" onClick={() => setTokenRevision((revision) => revision + 1)}>
                    {copy.retry}
                  </button>
                </>
              ) : <p className="feedback">{copy.loadingToken}</p>}
            </div>
          </section>

          <section className="panel lookup" aria-labelledby="lookup-heading">
            <h2 id="lookup-heading">{copy.walletBalance}</h2>
            <form onSubmit={searchBalance}>
              <label htmlFor="wallet-address">{copy.walletAddress}</label>
              <div className="form-row">
                <input
                  id="wallet-address"
                  placeholder="0x…"
                  spellCheck={false}
                  autoComplete="off"
                  value={userAddressInput}
                  aria-invalid={addressError}
                  aria-describedby={addressError ? "address-error" : undefined}
                  onChange={(event) => {
                    setUserAddressInput(event.target.value);
                    setAddressError(false);
                  }}
                />
                <button className="query-button" type="submit">{copy.query}</button>
              </div>
              {addressError && <p className="feedback error" id="address-error" role="alert">{copy.invalidAddress}</p>}
            </form>

            <div className="balance-result" aria-live="polite">
              {balance?.data ? (
                <>
                  <p className="metric-label">{copy.currentBalance}</p>
                  <p className="metric">{formatAmount(balance.data.balance)} <span>{token?.data?.symbol ?? "RWT"}</span></p>
                  <code>{queriedUserAddress}</code>
                </>
              ) : balance?.error ? (
                <p className="feedback error" role="alert">{showRequestError(balance.error)}</p>
              ) : (
                <p className="feedback">{lookupUserAddress ? copy.loadingBalance : copy.balancePrompt}</p>
              )}
            </div>
          </section>
        </div>
      </main>
    </>
  );
}
