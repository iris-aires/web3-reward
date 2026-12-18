export const addressPattern = /^0x[0-9a-fA-F]{40}$/;

type WalletEvent = "accountsChanged" | "chainChanged";

export type EthereumProvider = {
  request(args: { method: string; params?: readonly unknown[] }): Promise<unknown>;
  on(event: WalletEvent, listener: (value: unknown) => void): void;
  removeListener(event: WalletEvent, listener: (value: unknown) => void): void;
};

declare global {
  interface Window {
    ethereum?: EthereumProvider;
  }
}

export function firstUserAddress(value: unknown): string | null {
  const walletAccount: unknown = Array.isArray(value) ? value[0] : null;
  return typeof walletAccount === "string" && addressPattern.test(walletAccount) ? walletAccount : null;
}
