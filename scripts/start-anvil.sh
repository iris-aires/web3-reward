#!/bin/sh
set -eu

project_dir=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
env_file="$project_dir/contracts/.env"
env_template="$project_dir/contracts/.env.example"

if [ ! -f "$env_file" ]; then
    cp -n "$env_template" "$env_file"
else
    while IFS= read -r entry; do
        case "$entry" in
            ''|'#'*) continue ;;
        esac
        key=${entry%%=*}
        if ! grep -Eq "^[[:space:]]*(export[[:space:]]+)?${key}=" "$env_file"; then
            printf '\n%s\n' "$entry" >> "$env_file"
        fi
    done < "$env_template"
fi
. "$env_file"

case "$ANVIL_RPC_URL" in
    http://127.0.0.1:*|http://localhost:*)
        rpc_port=${ANVIL_RPC_URL##*:}
        ;;
    *)
        printf '%s\n' 'Set ANVIL_RPC_URL in contracts/.env to http://127.0.0.1:<port> or http://localhost:<port>.' >&2
        exit 1
        ;;
esac

exec anvil --host 127.0.0.1 --port "$rpc_port" --chain-id "$ANVIL_CHAIN_ID" \
    --load-state "$project_dir/contracts/anvil-state.json"
