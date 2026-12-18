import { existsSync, readFileSync } from "node:fs";
import { resolve } from "node:path";
import type { NextConfig } from "next";

const localEnvPath = resolve(process.cwd(), "../contracts/.env");
const localEnv = existsSync(localEnvPath) ? readFileSync(localEnvPath, "utf8") : "";

function readLocalSetting(name: "ANVIL_CHAIN_ID" | "BACKEND_API_BASE_URL" | "AIRDROP_CONTRACT_ADDRESS") {
  const assignment = new RegExp(`^[ \\t]*(?:export[ \\t]+)?${name}=(.*)$`, "m");
  return localEnv.match(assignment)?.[1].trim().replace(/^(['"])(.*)\1$/, "$2");
}

const previousBackendOrigin = process.env.REWARD_BACKEND_URL;
const backendApiBaseUrl = process.env.BACKEND_API_BASE_URL
  ?? (previousBackendOrigin ? new URL("/api/", previousBackendOrigin).href : undefined)
  ?? readLocalSetting("BACKEND_API_BASE_URL")
  ?? "http://127.0.0.1:8080/api";

const backendApiBase = new URL(backendApiBaseUrl);
if (!backendApiBase.pathname.endsWith("/")) backendApiBase.pathname += "/";

const anvilChainId = process.env.ANVIL_CHAIN_ID ?? readLocalSetting("ANVIL_CHAIN_ID") ?? "31337";
if (!/^[1-9][0-9]*$/.test(anvilChainId)) {
  throw new Error("ANVIL_CHAIN_ID must be a positive decimal chain ID.");
}

const airdropContractAddress = process.env.AIRDROP_CONTRACT_ADDRESS
  ?? readLocalSetting("AIRDROP_CONTRACT_ADDRESS")
  ?? "";

const nextConfig: NextConfig = {
  allowedDevOrigins: ["127.0.0.1"],
  env: {
    NEXT_PUBLIC_ANVIL_CHAIN_ID: anvilChainId,
    NEXT_PUBLIC_AIRDROP_CONTRACT_ADDRESS: airdropContractAddress,
  },
  async rewrites() {
    return [
      {
        source: "/api/token/:path*",
        destination: new URL("token/:path*", backendApiBase).toString(),
      },
    ];
  },
};

export default nextConfig;
