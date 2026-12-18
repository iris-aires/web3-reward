#!/bin/sh
set -eu

project_dir=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
    printf 'Usage: %s <user-wallet-address> [amount-in-RWT]\n' "$0" >&2
    exit 1
fi

user_address=$1
if ! printf '%s\n' "$user_address" | grep -Eq '^0x[0-9a-fA-F]{40}$'; then
    printf '%s\n' 'Enter the full Ethereum address shown in the connected wallet.' >&2
    exit 1
fi

. "$project_dir/contracts/.env"

if ! printf '%s\n' "$ANVIL_RPC_URL" | grep -Eq '^http://(127[.]0[.]0[.]1|localhost):[0-9]+/?$'; then
    printf '%s\n' 'This script only signs claims through a local Anvil node.' >&2
    exit 1
fi

live_chain_id=$(cast chain-id --rpc-url "$ANVIL_RPC_URL")
if [ "$live_chain_id" != "$ANVIL_CHAIN_ID" ]; then
    printf '%s\n' 'The Anvil RPC chain ID does not match ANVIL_CHAIN_ID.' >&2
    exit 1
fi

authorized_project_address=$(cast call "$AIRDROP_CONTRACT_ADDRESS" 'authorizedSigner()(address)' \
    --rpc-url "$ANVIL_RPC_URL")
if [ "$(printf '%s' "$PROJECT_ADDRESS" | tr '[:upper:]' '[:lower:]')" != \
     "$(printf '%s' "$authorized_project_address" | tr '[:upper:]' '[:lower:]')" ]; then
    printf '%s\n' 'PROJECT_ADDRESS does not match the signer configured in the airdrop contract.' >&2
    exit 1
fi

raw_amount=$(cast to-wei "${2:-10}" ether)
if ! printf '%s\n' "$raw_amount" | grep -Eq '^[1-9][0-9]*$'; then
    printf '%s\n' 'The claim amount must be greater than zero.' >&2
    exit 1
fi

deadline=$(($(date +%s) + 3600))
used=$(cast call "$AIRDROP_CONTRACT_ADDRESS" 'usedNonces(address,uint256)(bool)' \
    "$user_address" "$CLAIM_NONCE" --rpc-url "$ANVIL_RPC_URL")
if [ "$used" != "false" ]; then
    printf '%s\n' 'This nonce is already used. Run the script again to generate a new nonce.' >&2
    exit 1
fi

request=$(jq -c \
    --arg signer "$PROJECT_ADDRESS" --arg recipient "$user_address" \
    --arg contract "$AIRDROP_CONTRACT_ADDRESS" --arg amount "$raw_amount" \
    --argjson chain "$ANVIL_CHAIN_ID" --argjson nonce "$CLAIM_NONCE" --argjson deadline "$deadline" \
    '.domain.verifyingContract = $contract
     | .domain.chainId = $chain
     | .message = {recipient: $recipient, amount: $amount, nonce: $nonce, deadline: $deadline}
     | {jsonrpc: "2.0", id: 1, method: "eth_signTypedData_v4", params: [$signer, .]}' \
    "$project_dir/contracts/claim.json")

response=$(curl -fsS "$ANVIL_RPC_URL" -H 'Content-Type: application/json' --data "$request")
signature=$(printf '%s' "$response" | jq -er 'if .error then error(.error.message) else .result end')

jq -n --arg recipient "$user_address" --arg amount "$raw_amount" \
    --arg nonce "$CLAIM_NONCE" --arg deadline "$deadline" --arg signature "$signature" \
    '{recipient: $recipient, amount: $amount, nonce: $nonce, deadline: $deadline, signature: $signature}'
