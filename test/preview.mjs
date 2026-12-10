// The cave preview, on one throwaway Paper server on 127.0.0.1 with made-up worlds and made-up players:
//   - the built cave read back from the world: every target reachable on foot, no drops of two or more, no deep water,
//     lava or spikes, light 9 or more from the server's own light engine on every reachable spot, clear zones round
//     the gate and labels, the gate's two ends identical block for block, and no living creatures,
//   - the hidden passage: a player without access is shown fallen rock and can't get past it, by walking or by teleport;
//     one found on the hidden side anyway is moved back to the start; a player with access is hidden from a player
//     without it only after turning out of sight, and seen again on the way back,
//   - a player who leaves while hidden comes back at the start and is seen again,
//   - labels: the welcome sign, the gate's world name in the cave and "Into the Waycave" in the world,
//   - /summon in the preview worlds makes nothing,
//   - no damage reaches a player in the preview worlds (void puts them back at the start; /kill still works), and a
//     rebuild is refused while anyone is inside,
//   - a rebuild with another seed and palette passes the same checks.
//
// Usage: node test/preview.mjs <26.1.2|26.2|26.3>
// Needs: ./gradlew shadowJar, WAYCAVE_TEST_JARS (paper-<version>.jar, plugins/ViaVersion*.jar and ViaBackwards*.jar),
// WAYCAVE_TEST_JAVA (Java 25), WAYCAVE_TEST_EULA=accept (accepts the Minecraft EULA for this throwaway server) and
// WAYCAVE_TEST_PORT (a free port, from testport.py). Optional: WAYCAVE_TEST_LOOKS, WAYCAVE_TEST_LOOK_SEEDS and
// WAYCAVE_TEST_PLUGIN_JAR (see below).
// What bots can't do here: on 26.2 and 26.3 a 26.1 bot that moves is disconnected, so there bots stand still and are
// moved by console teleports, and walking into the gate is only checked on 26.1.2. Bots can't judge looks.
import { spawn, execSync } from 'node:child_process'
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync, symlinkSync } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import mineflayer from 'mineflayer'

const V = process.argv[2]
if (!['26.1.2', '26.2', '26.3'].includes(V)) throw new Error('Usage: node test/preview.mjs <26.1.2|26.2|26.3>')
const JARS = process.env.WAYCAVE_TEST_JARS, JAVA = process.env.WAYCAVE_TEST_JAVA ?? 'java', PORT = Number(process.env.WAYCAVE_TEST_PORT)
if (!JARS || !PORT) throw new Error('Set WAYCAVE_TEST_JARS and WAYCAVE_TEST_PORT')
if (process.env.WAYCAVE_TEST_EULA !== 'accept') throw new Error('Set WAYCAVE_TEST_EULA=accept to accept the Minecraft EULA for this throwaway server')
const NOWALK = V !== '26.1.2'
const ROOT = new URL('../', import.meta.url).pathname
// WAYCAVE_TEST_PLUGIN_JAR runs the suite against another build, for example an older commit, to show a check can fail.
const libs = path.join(ROOT, 'build/libs'), built = process.env.WAYCAVE_TEST_PLUGIN_JAR ? [] : readdirSync(libs).filter(f => /^Waycave-.*\.jar$/.test(f))
if (!process.env.WAYCAVE_TEST_PLUGIN_JAR && built.length !== 1) throw new Error('Run ./gradlew clean shadowJar first')
const PLUGIN_JAR = process.env.WAYCAVE_TEST_PLUGIN_JAR ?? path.join(libs, built[0])
// WAYCAVE_TEST_LOOKS: a palettes.yml to install, such as src/test/resources/palettes-v8-plugin.yml. Each palette in it
// that the shipped file lacks is then built at WAYCAVE_TEST_LOOK_SEEDS (default 20261129,20348238) and read back.
const LOOKS = process.env.WAYCAVE_TEST_LOOKS ? path.resolve(process.env.WAYCAVE_TEST_LOOKS) : null
const LOOK_SEEDS = (process.env.WAYCAVE_TEST_LOOK_SEEDS ?? '20261129,20348238').split(',').map(s => s.trim()).filter(Boolean)
const sleep = ms => new Promise(r => setTimeout(r, ms))

// Everything this test makes lives under one temp folder it records, and is removed at the end, pass or fail.
const TMP = mkdtempSync(path.join(os.tmpdir(), 'waycave-preview-test-'))
const DIR = path.join(TMP, 'server')
let proc = null
function cleanUp() {
  if (proc && proc.exitCode === null) proc.kill('SIGKILL')
  if (TMP.includes('waycave-preview-test-')) rmSync(TMP, { recursive: true, force: true, maxRetries: 5, retryDelay: 500 })
}
process.on('exit', cleanUp)
process.on('SIGINT', () => process.exit(130))

mkdirSync(path.join(DIR, 'plugins'), { recursive: true })
execSync(`cp -c "${path.join(JARS, `paper-${V}.jar`)}" "${path.join(DIR, 'paper.jar')}" 2>/dev/null || cp "${path.join(JARS, `paper-${V}.jar`)}" "${path.join(DIR, 'paper.jar')}"`)
copyFileSync(PLUGIN_JAR, path.join(DIR, 'plugins/Waycave.jar'))
if (LOOKS) { mkdirSync(path.join(DIR, 'plugins/Waycave'), { recursive: true }); copyFileSync(LOOKS, path.join(DIR, 'plugins/Waycave/palettes.yml')) }
if (NOWALK) for (const f of readdirSync(path.join(JARS, 'plugins')).filter(f => /^Via(Version|Backwards)-.*\.jar$/.test(f))) copyFileSync(path.join(JARS, 'plugins', f), path.join(DIR, 'plugins', f))
writeFileSync(path.join(DIR, 'eula.txt'), 'eula=true\n')
// The preview's test flags count only where this marker is (and the server listens on 127.0.0.1 only).
writeFileSync(path.join(DIR, 'waycave-throwaway-server'), 'A throwaway test server: the cave preview test flags may run here.\n')
writeFileSync(path.join(DIR, 'server.properties'), ['server-ip=127.0.0.1', `server-port=${PORT}`, 'online-mode=false', 'level-type=minecraft\\:flat',
  'spawn-protection=0', 'allow-flight=true', 'enable-query=false', 'enable-rcon=false', 'view-distance=8', 'simulation-distance=6', 'difficulty=peaceful', 'white-list=false', 'enforce-whitelist=false'].join('\n') + '\n')

const log = []
function start(seedPalette) {
  proc = spawn(JAVA, ['-Xms2G', '-Xmx2G', '-Dterminal.jline=false', '-Dterminal.ansi=false', `-Dwaycave.preview.autostart=${seedPalette}`, '-jar', 'paper.jar', 'nogui'], { cwd: DIR, stdio: ['pipe', 'pipe', 'pipe'] })
  const add = d => { for (const l of d.toString().split('\n')) if (l.trim()) log.push(l) }
  proc.stdout.on('data', add); proc.stderr.on('data', add)
}
async function waitFor(re, ms, from = 0) {
  const end = Date.now() + ms
  while (Date.now() < end) { const hit = log.slice(from).find(l => re.test(l)); if (hit) return hit; await sleep(200) }
  throw new Error('Timed out waiting for ' + re)
}
const send = c => proc.stdin.write(c + '\n')
async function ask(cmd, re, ms = 30000) { const from = log.length; send(cmd); return waitFor(re, ms, from) }
const json = line => JSON.parse(line.slice(line.indexOf('{')))

const results = []
function check(name, ok, detail = '') { results.push({ name, ok }); console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  (' + detail + ')' : ''}`); return ok }

async function bot(username) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username, version: '26.1', auth: 'offline', physicsEnabled: !NOWALK })
  // A bot that doesn't walk still answers each teleport the way a real client does: the confirmation, then one
  // position. Via needs that position to finish the confirmation on 26.3; without it the server keeps treating the
  // player as mid-teleport, which nothing can hurt.
  if (NOWALK) {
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
  }
  b.titles = []
  b._client.on('set_title_text', d => b.titles.push(JSON.stringify(d)))
  b.on('kicked', r => console.log(`  [${username}] kicked: ${JSON.stringify(r)}`))
  await new Promise((res, rej) => { b.once('spawn', res); b.once('end', () => rej(new Error(username + ' left before spawning'))); setTimeout(() => rej(new Error('spawn timeout')), 60000) })
  await sleep(1500)
  return b
}
const sees = (b, name) => Object.values(b.entities).some(e => e.type === 'player' && e.username === name)
const texts = b => JSON.stringify(Object.values(b.entities).filter(e => /text_display/.test(e.name ?? '')).map(e => e.metadata))
const kinds = b => [...new Set(Object.values(b.entities).map(e => e.name))].join(',')
const at = (w, x, y, z) => `${w.origin[0] + x + 0.5} ${w.origin[1] + y} ${w.origin[2] + z + 0.5}`
const tp = (who, w, x, y, z, yaw = 0) => send(`execute in waycave_preview run tp ${who} ${at(w, x, y, z)} ${yaw} 0`)
async function near(who, w, x, y, z, r = 3) {
  const line = await ask(`execute in waycave_preview if entity @a[name=${who},x=${w.origin[0] + x + 0.5},y=${w.origin[1] + y},z=${w.origin[2] + z + 0.5},distance=..${r}]`, /Test (passed|failed)/, 5000)
  return /passed/.test(line)
}

function checksPass(c, label) {
  check(`${label}: every target can be walked to`, c.unreached.length === 0, c.unreached.join(', '))
  check(`${label}: no drop of two or more beside anywhere reachable`, c.drops === 0, c.examples.join('; '))
  check(`${label}: no deep water, lava, spikes or other traps`, c.hazards === 0)
  check(`${label}: light 9 or more on every reachable spot (server's light engine)`, c.dark === 0, `${c.dark} dark of ${c.reached}`)
  check(`${label}: nothing hangs in the gate's or labels' clear zones`, c.zoneProblems === 0)
  check(`${label}: without access, nothing past the rockfall can be reached`, c.noAccessLeaks === 0)
  check(`${label}: both gate ends hold identical blocks`, c.gateDiff === 0 && c.gateCells > 50, `${c.gateDiff} of ${c.gateCells} differ`)
  check(`${label}: no living creatures in the preview worlds`, c.living === 0)
  check(`${label}: the cavern is tall`, c.peak >= 44 && c.peak <= 62, `peak ${c.peak}`)
}

try {
  start('20261129:waywillow')
  await waitFor(/Done \(\d/, 240000)
  await waitFor(/Cave preview built in/, 300000)
  console.log('  ' + log.find(l => /Cave preview built in/.test(l)).replace(/.*Cave preview/, 'Cave preview').slice(0, 160))
  checksPass(json(await ask('cavepreview check', /PREVIEW-CHECK/, 120000)), 'waywillow 20261129')
  const w = json(await ask('cavepreview where', /PREVIEW-WHERE/))
  const [nx, nz] = w.niche, f = w.mouth[1], bx = w.protectedFromX - 4

  let path1 = await bot('Pathfinder')
  const watcher = await bot('Watcher'), visitor = await bot('Visitor')
  send('cavepreview access Pathfinder on')
  for (const b of ['Pathfinder', 'Watcher', 'Visitor']) send(`gamemode creative ${b}`)
  await sleep(1000)
  // Labels.
  tp('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2], -90); await sleep(3000)
  check('the welcome sign reads "Welcome to Waycave, traveler!"', texts(visitor).includes('Welcome to Waycave, traveler!'), `entities: ${kinds(visitor)}; ${texts(visitor).slice(0, 300)}`)
  tp('Visitor', w, w.gate[0], w.gate[1], w.gate[2] + 6); await sleep(3000)
  check('the cave gate is labelled with its world name', texts(visitor).includes('Meadow'))
  send(`execute in waycave_preview_meadow run tp Visitor 0.5 ${w.meadowGate[1]} 6.5 180 0`); await sleep(3000)
  check('the world end is labelled "Into the Waycave"', texts(visitor).includes('Into the Waycave'))

  // The dead end without access, the open way with it.
  tp('Watcher', w, bx, f, nz + 4, 180); tp('Pathfinder', w, bx, f, nz + 5, 180); await sleep(3500)
  const rx = w.rockfall[0], rz = w.rockfall[1], ry = w.origin[1] + f + 2
  const blockAt = (b) => b.blockAt(new (b.entity.position.constructor)(w.origin[0] + rx, ry, w.origin[2] + rz))?.name
  check('a player without access is shown fallen rock in the crevice', !['air', 'cave_air', undefined].includes(blockAt(watcher)), `sees ${blockAt(watcher)}`)
  check('a player with access sees the crevice open', ['air', 'cave_air'].includes(blockAt(path1)), `sees ${blockAt(path1)}`)

  // Hiding: the watcher stands in the shared bend, looking at the crevice; the visitor stands in the cavern.
  tp('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2], -90)
  tp('Pathfinder', w, bx, f, nz + 3); await sleep(2500)
  check('in the shared bend, the player with access is seen', sees(watcher, 'Pathfinder'))
  tp('Pathfinder', w, nx, f, nz); await sleep(1500)
  check('just inside the crevice, still in the watcher\'s sight, still seen', sees(watcher, 'Pathfinder'))
  check('...but already hidden from the visitor in the cavern, who has no line of sight', !sees(visitor, 'Pathfinder'))
  tp('Pathfinder', w, w.protectedFromX + 3, f, nz); await sleep(1500)
  check('past the rockfall, hidden from the watcher', !sees(watcher, 'Pathfinder'))
  tp('Pathfinder', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2]); await sleep(1500)
  check('in the hidden chamber, hidden from both', !sees(watcher, 'Pathfinder') && !sees(visitor, 'Pathfinder'))
  check('the player with access can stand in the hidden chamber', await near('Pathfinder', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2]))
  tp('Pathfinder', w, bx, f, nz + 3); await sleep(2000)
  check('back in the shared bend, seen again', sees(watcher, 'Pathfinder'))

  // Someone hidden when they leave must not stay hidden after they come back. Paper itself forgets a hide when the
  // hidden player leaves, so this guards the outcome; it can't tell the plugin's own undo apart from Paper's.
  tp('Pathfinder', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2]); await sleep(1500)
  const hiddenAtQuit = !sees(watcher, 'Pathfinder')
  path1.quit(); await sleep(2000)
  path1 = await bot('Pathfinder'); await sleep(2000)
  send('gamemode creative Pathfinder')
  tp('Watcher', w, w.spawn[0], w.spawn[1], w.spawn[2], -90); await sleep(3500)
  check('a player who left while hidden is seen again after rejoining', hiddenAtQuit && sees(watcher, 'Pathfinder'), `hidden at quit: ${hiddenAtQuit}`)

  // Rejoining inside the preview starts at the start. The player leaves from an open spot in the cavern, away from the
  // start and short of the hidden side: leaving from the hidden side would prove nothing, because a player who comes
  // back there without access (access lasts one visit) is moved to the start by the passage guard anyway.
  const away = [w.gate[0], w.gate[1], w.gate[2] + 6]
  tp('Pathfinder', w, ...away); await sleep(2000)
  const leftAway = await near('Pathfinder', w, ...away, 2)
  path1.quit(); await sleep(2000)
  path1 = await bot('Pathfinder'); await sleep(2000)
  send('gamemode creative Pathfinder')
  check('rejoining inside the preview starts at the start, away from where they left',
    leftAway && await near('Pathfinder', w, w.spawn[0], w.spawn[1], w.spawn[2]) && !(await near('Pathfinder', w, ...away, 2)), `left from the open cavern: ${leftAway}`)

  // Without access: refused by teleport, and moved back when found on the hidden side some other way.
  tp('Visitor', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2]); await sleep(1500)
  check('a teleport onto the hidden side without access is refused', !(await near('Visitor', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2], 6)))
  send('cavepreview access Visitor on'); await sleep(300)
  tp('Visitor', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2]); await sleep(1500)
  const inside = await near('Visitor', w, w.chamberTwo[0], w.chamberTwo[1], w.chamberTwo[2])
  send('cavepreview access Visitor off'); await sleep(1500)
  check('found on the hidden side after losing access, moved back to the start', inside && await near('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2]), `was inside: ${inside}`)

  // Walking into the gate, where bots can walk.
  if (!NOWALK) {
    tp('Visitor', w, w.gate[0], w.gate[1], w.gate[2] + 3, 180); await sleep(3500)
    visitor.titles.length = 0
    visitor.setControlState('forward', true); await sleep(2500); visitor.setControlState('forward', false); await sleep(1500)
    check('walking into the cave gate arrives in the world with its name as a title', visitor.titles.some(t => t.includes('Meadow')), visitor.titles.join(' '))
  } else console.log('SKIP  walking into the gate (bots can\'t move on ' + V + ')')

  // Creatures: none, even when summoned.
  const sp = at(w, w.spawn[0] + 3, w.spawn[1], w.spawn[2])
  send(`execute in waycave_preview run summon zombie ${sp}`); send(`execute in waycave_preview run summon pig ${sp}`)
  send(`execute in waycave_preview_meadow run summon cow 0.5 ${w.meadowGate[1]} 8.5`)
  await sleep(1500)
  const living = await ask('execute in waycave_preview if entity @e[type=!player,type=!text_display,type=!block_display]', /Test (passed|failed)/, 5000)
  check('/summon makes no creature in the cave', /failed/.test(living), living.replace(/.*: /, ''))
  const livingM = await ask('execute in waycave_preview_meadow if entity @e[type=!player,type=!text_display,type=!block_display]', /Test (passed|failed)/, 5000)
  check('/summon makes no creature in the made-up world', /failed/.test(livingM))

  // Nothing hurts a player here. The control outside the preview shows the same command does hurt.
  const health = async (who) => Number((await ask(`data get entity ${who} Health`, /has the following entity data: /, 5000)).match(/data: ([\d.]+)f/)[1])
  const hurt = async (type) => { send(`damage Visitor 4 minecraft:${type}`); await sleep(800); return health('Visitor') }
  send('gamemode survival Visitor')
  tp('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2]); await sleep(3500)
  const full = await health('Visitor')
  for (const type of ['generic', 'fall', 'lava', 'drown']) { const left = await hurt(type); check(`no ${type} damage in the cave preview`, left === full, `${left} of ${full}`) }
  send(`execute in waycave_preview_meadow run tp Visitor 0.5 ${w.meadowGate[1]} 6.5 180 0`); await sleep(3500)
  const inMeadow = await hurt('generic')
  check('no damage at the made-up world end', inMeadow === full, `${inMeadow} of ${full}`)
  tp('Visitor', w, w.gate[0], w.gate[1], w.gate[2] + 6); await sleep(3500)
  const afterVoid = await hurt('out_of_world'); await sleep(1500)
  check('void damage does nothing and puts the player back at the start', afterVoid === full && await near('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2]), `${afterVoid} of ${full}`)
  send('execute in minecraft:overworld run tp Visitor 0.5 -60 0.5'); await sleep(3500)
  const outside = await hurt('generic')
  check('control: the same damage does hurt outside the preview', outside < full, `${outside} of ${full}`)

  // A rebuild waits until the preview is empty.
  const refused = await ask('cavepreview build 7 waymaple', /Nothing was built|Cave preview built in|already being built/, 60000)
  check('a rebuild is refused while players are inside', /Nothing was built/.test(refused), refused.replace(/.*: /, ''))
  checksPass(json(await ask('cavepreview check', /PREVIEW-CHECK/, 120000)), 'after the refused rebuild')

  // /kill is left alone.
  tp('Visitor', w, w.spawn[0], w.spawn[1], w.spawn[2]); await sleep(3500)
  const beforeKill = log.length
  send('kill Visitor'); await sleep(1500)
  check('/kill still works in the preview', log.slice(beforeKill).some(l => /Visitor was killed|Killed Visitor/.test(l)))

  for (const b of [path1, watcher, visitor]) b.quit()
  await sleep(1000)
  // A rebuild in another palette and seed.
  const from = log.length
  send('cavepreview build 7 waymaple')
  await waitFor(/Cave preview built in/, 300000, from)
  checksPass(json(await ask('cavepreview check', /PREVIEW-CHECK/, 120000)), 'waymaple 7')

  // The looks from WAYCAVE_TEST_LOOKS, each built on this server and read back with the same checks. The numbers are
  // the server's own: light from its light engine (hidden light included), and the plan's signature angle.
  if (LOOKS) {
    const at0 = log.length
    send('cavepreview palettes'); await sleep(2000)
    const listed = log.slice(at0).join(' ')
    const extra = ['warpglow', 'palebloom', 'warpglow-full', 'palebloom-full'].filter(id => new RegExp(`\\b${id}: `).test(listed))
    check('the looks file loads all four round 8 looks, none refused', extra.length === 4 && !/Palette refused/.test(listed), extra.join(', '))
    for (const look of extra) for (const seed of LOOK_SEEDS) {
      const start = log.length
      send(`cavepreview build ${seed} ${look}`)
      const done = await waitFor(/Cave preview built in|Nothing was built|Not a seed or palette|No usable palette/, 300000, start)
      if (!check(`${look} ${seed}: builds on the server`, /Cave preview built in/.test(done), done.replace(/.*\]: /, '').slice(0, 200))) continue
      const c = json(await ask('cavepreview check', /PREVIEW-CHECK/, 120000))
      checksPass(c, `${look} ${seed}`)
      console.log(`  MEASURE ${look} ${seed}: light min ${c.lightMin}, mean ${c.lightMean} on ${c.reached} spots; signature ${c.signatureOffAxis} deg off the arrival axis; peak ${c.peak}`)
    }
  }
  const errors = log.filter(l => /Waycave|preview/i.test(l) && /(ERROR|Exception|SEVERE)/.test(l))
  check('no errors from Waycave in the log', errors.length === 0, errors.slice(0, 2).join(' | '))
} catch (e) {
  check('suite ran to the end', false, e.message)
  for (const l of log.filter(l => /Waycave|preview|WARN|ERROR/i.test(l)).slice(-12)) console.log('  log: ' + l.slice(0, 300))
} finally {
  if (proc && proc.exitCode === null) {
    send('stop')
    await Promise.race([new Promise(r => proc.on('exit', r)), sleep(60000)])
  }
  cleanUp()
  check('the test server and its folder are gone', !existsSync(TMP))
  const failed = results.filter(r => !r.ok)
  console.log(`\n${results.length - failed.length}/${results.length} passed on ${V}`)
  for (const f of failed) console.log('  FAILED: ' + f.name)
  process.exitCode = failed.length ? 1 : 0
}
