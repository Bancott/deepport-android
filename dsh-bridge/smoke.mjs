#!/usr/bin/env node
/**
 * P0 冒烟测试：连中继，握手 initialize，拉 session/list，打印前几条。
 *
 *   node smoke.mjs --host 127.0.0.1 --port 17890 --token 123456
 */
import net from 'node:net'
import readline from 'node:readline'

const arg = (n, d) => {
  const i = process.argv.indexOf(`--${n}`)
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : d
}

const HOST = arg('host', '127.0.0.1')
const PORT = Number(arg('port', '17890'))
const TOKEN = arg('token', '')

const socket = net.connect(PORT, HOST, () => {
  socket.write(JSON.stringify({ token: TOKEN }) + '\n')
  // 等中继拉起 ACP 子进程后再发第一条 RPC
  setTimeout(() => {
    run().catch((e) => {
      console.error(e)
      process.exit(1)
    })
  }, 300)
})
socket.setEncoding('utf8')
const rl = readline.createInterface({ input: socket, crlfDelay: Infinity })

let nextId = 1
const pending = new Map()

function call(method, params) {
  const id = nextId++
  socket.write(JSON.stringify({ jsonrpc: '2.0', id, method, params }) + '\n')
  return new Promise((resolve) => pending.set(id, resolve))
}

rl.on('line', (line) => {
  let msg
  try { msg = JSON.parse(line) } catch { return console.log('[raw]', line) }
  if (msg.id && pending.has(msg.id)) {
    const resolve = pending.get(msg.id)
    pending.delete(msg.id)
    resolve(msg)
    return
  }
  if (msg.method === 'session/update') {
    const u = msg.params?.update || {}
    const kind = u.sessionUpdate
    const text = u.content?.text || u.text || ''
    console.log(`[update] ${kind}${text ? ' ' + JSON.stringify(text).slice(0, 60) : ''}`)
  }
})

const timeout = setTimeout(() => {
  console.error('超时：没有收到完整响应')
  process.exit(2)
}, 20000)

async function run() {
const init = await call('initialize', {
  protocolVersion: 1,
  clientCapabilities: {},
  clientInfo: { name: 'deep port smoke', version: '0.1.0' },
})
console.log('[initialize]', JSON.stringify(init).slice(0, 400))

const list = await call('session/list', {})
console.log('[session/list]', JSON.stringify(list).slice(0, 800))

clearTimeout(timeout)
socket.end()
process.exit(0)
}

