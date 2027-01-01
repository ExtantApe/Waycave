// The K1076 rune ring preview (/cavepreview rune), on one throwaway Paper server on 127.0.0.1 with a made-up bot:
//   - placing a ring makes twelve rune displays plus a label, and /cavepreview rune off removes them all,
//   - far away no rune is lit; closer, some light; within two blocks all twelve are lit,
//   - the calm switch answers. Label text and particles are not read back here.
// Bots can't judge looks. Usage: node test/rune-preview.mjs 26.3
// Needs the same env as test/preview.mjs: WAYCAVE_TEST_JARS, WAYCAVE_TEST_JAVA, WAYCAVE_TEST_EULA=accept, WAYCAVE_TEST_PORT.
import { spawn, execSync } from 'node:child_process'
import { copyFileSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import mineflayer from 'mineflayer'

const V = process.argv[2] ?? '26.3'
const JARS = process.env.WAYCAVE_TEST_JARS, JAVA = process.env.WAYCAVE_TEST_JAVA ?? 'java', PORT = Number(process.env.WAYCAVE_TEST_PORT)
if (!JARS || !PORT) throw new Error('Set WAYCAVE_TEST_JARS and WAYCAVE_TEST_PORT')
if (process.env.WAYCAVE_TEST_EULA !== 'accept') throw new Error('Set WAYCAVE_TEST_EULA=accept')
const ROOT = new URL('../', import.meta.url).pathname
const libs = path.join(ROOT, 'build/libs'), built = readdirSync(libs).filter(f => /^Waycave-.*\.jar$/.test(f))
if (built.length !== 1) throw new Error('Run ./gradlew clean shadowJar first')
const sleep = ms => new Promise(r => setTimeout(r, ms))
const TMP = mkdtempSync(path.join(os.tmpdir(), 'waycave-rune-test-'))
const DIR = path.join(TMP, 'server')
let proc = null
function cleanUp() {
  if (proc && proc.exitCode === null) proc.kill('SIGKILL')
  if (TMP.includes('waycave-rune-test-')) rmSync(TMP, { recursive: true, force: true, maxRetries: 5, retryDelay: 500 })
}
process.on('exit', cleanUp)
process.on('SIGINT', () => process.exit(130))

mkdirSync(path.join(DIR, 'plugins'), { recursive: true })
execSync(`cp -c "${path.join(JARS, `paper-${V}.jar`)}" "${path.join(DIR, 'paper.jar')}" 2>/dev/null || cp "${path.join(JARS, `paper-${V}.jar`)}" "${path.join(DIR, 'paper.jar')}"`)
copyFileSync(path.join(libs, built[0]), path.join(DIR, 'plugins/Waycave.jar'))
for (const f of readdirSync(path.join(JARS, 'plugins')).filter(f => /^Via(Version|Backwards)-.*\.jar$/.test(f))) copyFileSync(path.join(JARS, 'plugins', f), path.join(DIR, 'plugins', f))
writeFileSync(path.join(DIR, 'eula.txt'), 'eula=true\n')
writeFileSync(path.join(DIR, 'waycave-throwaway-server'), 'A throwaway test server.\n')
writeFileSync(path.join(DIR, 'server.properties'), ['server-ip=127.0.0.1', `server-port=${PORT}`, 'online-mode=false', 'level-type=minecraft\\:flat',
  'spawn-protection=0', 'allow-flight=true', 'view-distance=8', 'simulation-distance=6', 'difficulty=peaceful', 'white-list=false'].join('\n') + '\n')

const log = []
proc = spawn(JAVA, ['-Xms2G', '-Xmx2G', '-Dterminal.jline=false', '-Dterminal.ansi=false', '-Dwaycave.preview.admins=rune_bot', '-jar', 'paper.jar', 'nogui'], { cwd: DIR, stdio: ['pipe', 'pipe', 'pipe'] })
const add = d => { for (const l of d.toString().split('\n')) if (l.trim()) log.push(l) }
proc.stdout.on('data', add); proc.stderr.on('data', add)
async function waitFor(re, ms, from = 0) {
  const end = Date.now() + ms
  while (Date.now() < end) { const hit = log.slice(from).find(l => re.test(l)); if (hit) return hit; await sleep(200) }
  throw new Error('Timed out waiting for ' + re)
}
const send = c => proc.stdin.write(c + '\n')
async function ask(cmd, re, ms = 8000) { const from = log.length; send(cmd); return waitFor(re, ms, from) }
const results = []
function check(name, ok, detail = '') { results.push({ name, ok }); console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  (' + detail + ')' : ''}`) }
const count = async sel => { const l = await ask(`execute if entity ${sel}`, /Test (passed|failed)/); if (process.env.DEBUG_RUNE) console.log('  ' + sel + ' -> ' + l); return Number(/count: (\d+)/i.exec(l)?.[1] ?? 0) }
const textOf = async sel => (await ask(`data get entity ${sel} text`, /entity data|No entity|Found no/)).replace(/^.*?(has the following entity data: )?/, '')

try {
  await waitFor(/Done \(\d/, 240000)
  const b = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username: 'rune_bot', auth: 'offline', version: '26.1', physicsEnabled: false })
  // As in test/preview.mjs: on 26.2 and 26.3 a 26.1 bot that moves is disconnected, so it stands still and answers teleports only.
  const write = b._client.write.bind(b._client)
  let answering = false
  b._client.write = (n, d) => {
    if (n === 'teleport_confirm') answering = true
    else if (/^(position|position_look|look|flying)$/.test(n)) {
      if (!(answering && n === 'position_look')) return
      answering = false
    }
    return write(n, d)
  }
  const said = []
  b.on('messagestr', m => said.push(m))
  b.on('kicked', r => console.log('  kicked: ' + JSON.stringify(r)))
  await new Promise((res, rej) => { b.once('spawn', res); setTimeout(() => rej(new Error('spawn timeout')), 60000) })
  await sleep(3000)
  send('op rune_bot'); await sleep(500)
  send('tp rune_bot 0.5 -60 0.5 0 0'); await sleep(1500)
  b.chat('/cavepreview rune ember'); await waitFor(/Rune ring placed/, 5000).catch(() => {})
  await sleep(1500)
  const T = 'minecraft:text_display'
  check('a ring makes twelve runes and one label', await count(`@e[type=${T}]`) === 13)
  // the ring is 14 blocks ahead (south, yaw 0), so standing at z=0 is 14 away
  await sleep(1200)
  const lit = async () => await count(`@e[type=${T},nbt={text:{color:"#FFC46B"}}]`)
  check('14 blocks away no rune is lit', await lit() === 0, `${await lit()} lit`)
  send('tp rune_bot 0.5 -60 8.5 0 0'); await sleep(1500)
  const mid = await lit()
  check('6 blocks from the ring some runes are lit, not all', mid > 0 && mid < 12, `${mid} lit`)
  send('tp rune_bot 0.5 -60 12.5 0 0'); await sleep(1500)
  check('2 blocks from the ring all twelve runes are lit', await lit() === 12, `${await lit()} lit`)
  b.chat('/cavepreview rune calm'); await waitFor(/particles off/, 5000).catch(() => {})
  check('the calm switch answers', said.some(m => /particles off/.test(m)))
  b.chat('/cavepreview rune off'); await sleep(1500)
  check('rune off removes every display', await count(`@e[type=${T}]`) === 0)
  check('no errors in the server log', !log.some(l => /ERROR|Exception/.test(l) && /Waycave|rune/i.test(l)))
} catch (e) {
  console.log('FAIL  the run stopped: ' + e.message); results.push({ name: 'run', ok: false })
} finally {
  const failed = results.filter(r => !r.ok)
  console.log(`${results.length - failed.length} of ${results.length} passed`)
  try { send("stop") } catch {}
  await sleep(4000)
  process.exitCode = failed.length ? 1 : 0
}
