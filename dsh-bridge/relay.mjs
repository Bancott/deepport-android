#!/usr/bin/env node
/**
 * DeepPort DSH relay —— 把 ACP（stdio JSON-RPC）转成局域网 TCP。
 *
 *   node relay.mjs --port 17890 --token 123456 --dsh "dsh --profile acp"
 *
 * 手机连上后先发一行：{"token":"123456"}\n
 * 之后这条 TCP 连接就是 ACP 的 stdio 透传：一行一个 JSON-RPC 消息。
 *
 * 不依赖任何 npm 包，Windows / macOS / Linux 通用。
 */
import net from 'node:net'
import { spawn } from 'node:child_process'
import readline from 'node:readline'

function arg(name, fallback) {
  const i = process.argv.indexOf(`--${name}`)
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback
}

const PORT = Number(arg('port', '17890'))
const TOKEN = arg('token', '')
const DSH = arg('dsh', process.platform === 'win32' ? 'dsh.cmd' : 'dsh')
const PROFILE = arg('profile', 'acp')
const HOST = arg('host', '::')

if (!TOKEN) {
  console.error('必须提供 --token，例如 --token 123456')
  process.exit(1)
}

const server = net.createServer((socket) => {
  socket.setEncoding('utf8')
  const rl = readline.createInterface({ input: socket, crlfDelay: Infinity })
  let authed = false
  let child = null

  const fail = (msg) => {
    try { socket.write(JSON.stringify({ type: 'error', message: msg }) + '\n') } catch {}
    socket.destroy()
  }

  rl.on('error', () => {})
  socket.on('end', () => {})
  rl.on('line', (line) => {
    // 浏览器打开 http://[ipv6]:17890 时给一个纯文本健康检查，方便判断网络是否通
    if (!authed && /^GET\s/i.test(line)) {
      socket.write('HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\n\r\nDSH relay ok\n')
      socket.end()
      return
    }
    console.log('[dsh-relay] client line:', line.slice(0, 120))
    if (!authed) {
      let token = ''
      try { token = JSON.parse(line).token || '' } catch {}
      if (token !== TOKEN) return fail('unauthorized')
      authed = true
      console.log('[dsh-relay] authorized')
      return start()
    }
    // 透传给 ACP 子进程（保留换行）
    if (child && !child.stdin.destroyed) {
      child.stdin.on('error', () => {})
      child.stdin.write(line + '\n')
      console.log('[dsh-relay] -> acp:', line.slice(0, 80))
    }
  })

  function start() {
    child = spawn(DSH, ['--profile', PROFILE], {
      stdio: ['pipe', 'pipe', 'pipe'],
      shell: process.platform === 'win32',
    })

    child.stdout.setEncoding('utf8')
    const out = readline.createInterface({ input: child.stdout, crlfDelay: Infinity })
    out.on('line', (line) => {
      console.log('[dsh-relay] <- acp:', line.slice(0, 80))
      if (!socket.destroyed) socket.write(line + '\n')
    })

    child.on('spawn', () => console.log('[dsh-relay] child spawned'))
    child.on('error', (e) => console.error('[dsh-relay] spawn error', e))
    child.stderr.on('data', (d) => console.error('[dsh-relay] child stderr', String(d).slice(0, 300)))

    child.on('exit', (code) => {
      if (!socket.destroyed) {
        socket.write(JSON.stringify({ type: 'bridge', event: 'exit', code }) + '\n')
        socket.end()
      }
    })

    socket.on('close', () => {
      if (child && !child.killed) child.kill()
    })
  }

  socket.on('error', () => {
    if (child && !child.killed) child.kill()
  })
})

server.listen(PORT, HOST, () => {
  console.log(`[dsh-relay] listening ${HOST}:${PORT}, profile=${PROFILE}`)
  console.log(`[dsh-relay] 配对令牌：${TOKEN}`)
})
