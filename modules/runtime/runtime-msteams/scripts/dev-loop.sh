#!/usr/bin/env bash
# The MS Teams local loop: the Microsoft 365 Agents Playground against the running surface.
# The Playground emulates the Teams client and the Bot Framework service with mock data — no
# tenant, no app registration, no tunnel. Start the module first (make run-msteams), then this:
# it installs the Playground into the module's gitignored dev state and serves the tester.
# expectReplies is the delivery mode under which the Playground renders the reply the module
# echoes on the HTTP response; without it the echoed reply is silently dropped.
set -euo pipefail

DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
cd "$DIR/.."

# The endpoint has to name the port the module actually booted on; make run-msteams honours
# SERVER_PORT the same way.
PORT="${SERVER_PORT:-18031}"

npm install @microsoft/m365agentsplayground
exec npx teamsapptester start --app-endpoint "http://localhost:${PORT}/api/messages" --delivery-mode expectReplies
