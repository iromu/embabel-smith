import { createServer } from 'node:http'
import { CopilotKitIntelligence, CopilotRuntime } from '@copilotkit/runtime/v2'
import { createCopilotNodeListener } from '@copilotkit/runtime/v2/node'
import { HttpAgent } from '@ag-ui/client'

// The runtime-a2ui Spring app serves the agent's run route; its port follows SERVER_PORT (default 18029).
const agentUrl = process.env.AGENT_URL ?? 'http://localhost:18029/api/agui/agent/default/run'

// The engine sends no CORS headers, so the chat reads its goal list through this proxy.
const engineBase = process.env.ENGINE_URL ?? new URL(agentUrl).origin

const intelligence = new CopilotKitIntelligence({
  apiKey: process.env.CPK_INTELLIGENCE_API_KEY!,
})

const runtime = new CopilotRuntime({
  agents: {
    default: new HttpAgent({ url: agentUrl }),
  },
  intelligence,
  // Local single-user placeholder; production must resolve a verified session or token here.
  identifyUser: async () => ({ id: 'local-dev-user', name: 'Local user' }),
})

const port = Number(process.env.PORT ?? 8200)

const listener = createCopilotNodeListener({
  runtime,
  basePath: '/api/copilotkit',
  // The Vite app on 5173 calls this origin directly; the node listener is CORS-off by default.
  cors: true,
})

createServer(async (req, res) => {
  if (req.method === 'GET' && req.url?.split('?')[0] === '/api/goals') {
    try {
      const upstream = await fetch(`${engineBase}/api/goals`)
      res.writeHead(upstream.status, {
        'content-type': 'application/json',
        'access-control-allow-origin': '*',
      })
      res.end(await upstream.text())
    }
    catch {
      res.writeHead(502, { 'content-type': 'application/json' })
      res.end(JSON.stringify({ error: `the engine at ${engineBase} is unreachable` }))
    }
    return
  }
  listener(req, res)
}).listen(port, () => {
  console.log(`Copilot Runtime listening at http://localhost:${port}/api/copilotkit`)
})
