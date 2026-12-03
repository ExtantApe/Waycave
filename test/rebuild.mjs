// /gate rebuild (K986), on a throwaway server on 127.0.0.1 with made-up worlds:
//   - a dry run changes no block and no file, and refuses a look that doesn't exist and a block that isn't the cave's,
//   - apply refuses without a dry run, and while a player is in the cave,
//   - apply builds the seeded cave and puts every gate at the place the dry run checked,
//   - a backup whose files were changed makes undo refuse, and nothing changes,
//   - undo puts back every block (checked against the backup's own file, and against marker blocks) and the old gates,
//   - waycave.admin alone can't run it,
//   - the test fault property does nothing without the test-only plugin (it's set here for the whole run).
// Needs WAYCAVE_TEST_BASE (made by test/prepare-small.mjs) and ./gradlew clean shadowJar hookJar.
// Bots don't walk here (26.2 and 26.3 can't), and a bot never uses a block. Players are put in the cave by command.
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { gunzipSync } from 'node:zlib'
import path from 'node:path'
import { Server, freshCopy, installJar, sleep, bot as joinBot, check, summary, DIR } from './harness.mjs'

// The fault property alone, without the test-only DenyHook plugin, must do nothing: apply below still has to pass.
const s = new Server({ args: ['-Dwaycave.test.rebuild-fault=verify,place,putback,restore-place,slow'] })
const data = f => path.join(DIR, 'plugins/Waycave', f)
const read = f => readFileSync(data(f), 'utf8')
const built = (from = 0) => s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000, from)

/** Runs a /gate rebuild step from the console and returns every line it said, up to its last. */
async function rebuild(args, ms = 240000) {
  const from = s.log.length
  s.send('gate rebuild ' + args)
  await s.waitFor(/Rebuild dry run passed|Nothing changed\.|The cave is rebuilt|The rebuild failed its checks|are back as they were|The undo didn't finish|The cave is the original|The cave was rebuilt|A rebuild was cut short|Use \/gate rebuild|whole number/, ms, from)
  await sleep(1500)
  return s.log.slice(from).map(l => l.replace(/^\[[\d:]+ \w+\]:? */, '')).join('\n')
}
async function gates() {
  const out = await s.ask('gate list', 1500), map = {}
  for (const l of out) {
    const m = l.match(/(\S+): (\S+) (-?\d+) (-?\d+) (-?\d+) (\w+) -> (\S+)/)
    if (m) map[m[1]] = { world: m[2], x: +m[3], y: +m[4], z: +m[5], facing: m[6] }
  }
  return map
}
const blockIs = async (x, y, z, what) => {
  for (let i = 0; i < 20; i++) {
    const said = (await s.ask(`execute in waycave if block ${x} ${y} ${z} ${what}`, 400)).join(' ')
    if (/Test passed/.test(said)) return true
    if (/Test failed/.test(said)) return false
    await sleep(250)
  }
  return false
}
const forceload = (x0, z0, x1, z1, on) => s.ask(`execute in waycave run forceload ${on ? 'add' : 'remove'} ${x0} ${z0} ${x1} ${z1}`, 1500)

/** Reads the plugin's cave.snapshot: Java DataOutputStream inside gzip. */
function readSnapshot(file) {
  const b = gunzipSync(readFileSync(file))
  let at = 0
  const utf = () => { const n = b.readUInt16BE(at); at += 2; const t = b.subarray(at, at + n).toString('utf8'); at += n; return t }
  const int = () => { const v = b.readInt32BE(at); at += 4; return v }
  const magic = utf(), world = utf(), [x0, y0, z0, w, h, d] = [int(), int(), int(), int(), int(), int()]
  const kinds = Array.from({ length: int() }, utf)
  const cell = i => b.readInt16BE(at + i * 2)
  return { magic, world, x0, y0, z0, w, h, d, get: (x, y, z) => kinds[cell(((y - y0) * d + (z - z0)) * w + (x - x0))] }
}
const latestBackup = () => {
  const root = data('rebuild-backups')
  const all = existsSync(root) ? readdirSync(root).sort() : []
  return all.length ? path.join(root, all.at(-1)) : null
}

// ---------- the old cave ----------
console.log('\n# The old cave is built on a small made-up server')
freshCopy()
installJar()
await s.start(); await built()
for (const end = Date.now() + 180000; Date.now() < end; await sleep(2000)) {
  if (Object.keys(await gates()).filter(id => id.startsWith('station-')).length >= 5) break
}
await sleep(5000)
const oldGates = await gates()
check('control: the old cave has station gates', Object.keys(oldGates).filter(id => id.startsWith('station-')).length >= 5, Object.keys(oldGates).join(' '))

// ---------- who may ----------
console.log('\n# Who may rebuild')
const admin = await joinBot('rebuildadmin', { physics: false })
await s.ask('lp user rebuildadmin permission set waycave.admin true', 600)
admin.chat_log.length = 0
admin.chat('/gate rebuild status'); await sleep(2000)
check('waycave.admin alone can\'t run /gate rebuild', !admin.chat_log.some(m => /The cave is the original/.test(m)), admin.chat_log.join(' | '))
await s.ask('lp user rebuildadmin permission set waycave.admin.rebuild true', 600)
admin.chat_log.length = 0
admin.chat('/gate rebuild status'); await sleep(2000)
check('waycave.admin.rebuild lets them', admin.chat_log.some(m => /The cave is the original/.test(m)), admin.chat_log.join(' | '))
admin.end(); await sleep(1500)

// ---------- refusals before anything moves ----------
console.log('\n# Refusals')
let said = await rebuild('apply')
check('apply without a dry run is refused', /Nothing changed\./.test(said) && /Run \/gate rebuild dry first/.test(said), said)
said = await rebuild('dry 20261129 nosuchlook')
check('a look that doesn\'t exist is refused', /Nothing changed\./.test(said) && !/dry run passed/.test(said), said)
said = await rebuild('dry nonsense')
check('a seed that isn\'t a number is refused', /whole number/.test(said), said)

// A marker block in the old cave's air, above a gate.
const gatesBefore = read('gates.yml'), caveBefore = read('cave.yml')
const sp = Object.values(oldGates).find(g => g.world === 'waycave')
const marker = [sp.x, sp.y + 2, sp.z] // above a gate's feet, inside the old cave's walls
await forceload(sp.x - 2, sp.z - 2, sp.x + 2, sp.z + 2, true)
await s.ask(`execute in waycave run setblock ${marker.join(' ')} gold_block`, 600)
check('control: the marker block is in the old cave', await blockIs(...marker, 'gold_block'))

// A block the cave didn't build, outside the old cave but inside the new one's box, stops the dry run.
said = await rebuild('dry')
const box = said.match(/The box covering both caves is (-?\d+) (-?\d+) (-?\d+) to (-?\d+) (-?\d+) (-?\d+)/)?.slice(1).map(Number)
check('the dry run passes on the cave as it stands', /Rebuild dry run passed, and nothing changed/.test(said) && box, said)
check('it says every gate has a checked place', /Every gate has a checked place: \d+ gates/.test(said), said)
check('a dry run changes no file', read('gates.yml') === gatesBefore && read('cave.yml') === caveBefore && !latestBackup())
check('and no block: the marker is still there', await blockIs(...marker, 'gold_block'))
if (box) {
  const [x0, y0, z0, , y1] = box
  const foreign = [x0, Math.floor((y0 + y1) / 2), z0]
  await forceload(x0, z0, x0, z0, true)
  const wasAir = await blockIs(...foreign, 'air')
  await s.ask(`execute in waycave run setblock ${foreign.join(' ')} oak_planks`, 600)
  said = await rebuild('dry')
  check('a block that isn\'t the cave\'s, in the box, stops the dry run and is named', wasAir && /aren't the cave's/.test(said) && /oak_planks/.test(said), said)
  await s.ask(`execute in waycave run setblock ${foreign.join(' ')} air`, 600)
  check('control: and stays where it was', !(await blockIs(...foreign, 'oak_planks')))
  await forceload(x0, z0, x0, z0, false)
  said = await rebuild('apply')
  check('a refused dry run leaves nothing to apply', /Run \/gate rebuild dry first/.test(said), said)
}

// A chest inside the old cave: the snapshot keeps block states only, so its contents would be lost. A refusal, naming it.
await s.ask(`execute in waycave run setblock ${marker.join(' ')} chest`, 600)
check('control: the chest stands in the old cave', await blockIs(...marker, 'chest'))
said = await rebuild('dry')
check('a chest in the box stops the dry run and is named with its place', /Nothing changed\./.test(said) && /with contents/.test(said) && said.includes(`chest at ${marker.join(' ')}`), said)
await s.ask(`execute in waycave run setblock ${marker.join(' ')} gold_block`, 600)
check('control: the marker is back in the chest\'s place', await blockIs(...marker, 'gold_block'))

// An armor stand in the old cave: the backup keeps blocks only, so it would be lost. A refusal, naming it.
const [mx, my, mz] = marker
await s.ask(`execute in waycave run summon armor_stand ${mx + 0.5} ${my + 1} ${mz + 0.5}`, 600)
said = await rebuild('dry')
check('an armor stand in the box stops the dry run and is named', /Nothing changed\./.test(said) && /entit/.test(said) && said.includes(`armor_stand at ${mx} ${my + 1} ${mz}`), said)
await s.ask('execute in waycave run kill @e[type=armor_stand]', 600)

// ---------- a player in the cave ----------
console.log('\n# Nobody in the cave')
const kid = await joinBot('rebuildkid', { physics: false })
await s.ask('mvtp rebuildkid w:waycave', 3000)
said = await rebuild('dry')
check('the dry run refuses with a player in the cave', /Nothing changed\./.test(said) && /in the cave|player/i.test(said), said)
await s.ask('mvtp rebuildkid w:lobby', 3000)

// ---------- apply ----------
console.log('\n# Apply')
said = await rebuild('dry')
check('dry run passes again once the cave is empty', /Rebuild dry run passed/.test(said), said)
await s.ask('mvtp rebuildkid w:waycave', 3000)
said = await rebuild('apply')
check('apply refuses with a player in the cave, even after a dry run', /Nothing changed\./.test(said) && !latestBackup(), said)
await s.ask('mvtp rebuildkid w:lobby', 3000)
said = await rebuild('dry')
said = await rebuild('apply', 420000)
check('apply builds the seeded cave and every block and gate checks out', /The cave is rebuilt: seed 20261129 in waywillow\. Every block and every gate checks out/.test(said), said)
check('control: the marker block is gone with the old cave', !(await blockIs(...marker, 'gold_block')))
const backup = latestBackup()
check('the backup holds the snapshot and both files', backup && ['cave.snapshot', 'gates.yml', 'cave.yml'].every(f => existsSync(path.join(backup, f))))
check('the backup\'s gates.yml and cave.yml are the files from before', backup && readFileSync(path.join(backup, 'gates.yml'), 'utf8') === gatesBefore && readFileSync(path.join(backup, 'cave.yml'), 'utf8') === caveBefore)
const snap = backup && readSnapshot(path.join(backup, 'cave.snapshot'))
check('the backup snapshot has the marker block in it', snap && snap.magic === 'WAYCAVE-SNAPSHOT-1' && snap.get(...marker) === 'minecraft:gold_block', snap && snap.get(...marker))

const places = {}
for (const l of read('cave.yml').split('\n')) {
  const m = l.match(/^\s+(\S+): '?(-?\d+) (-?\d+) (-?\d+) ([NSEW]) (\S+?)'?$/)
  if (m) places[m[1]] = { x: +m[2], y: +m[3], z: +m[4], facing: m[5] }
}
await sleep(5000)
const newGates = await gates()
const stationPlaces = Object.entries(places).filter(([id]) => id.startsWith('station-'))
const wrong = stationPlaces.filter(([id, p]) => !newGates[id] || newGates[id].x !== p.x || newGates[id].y !== p.y || newGates[id].z !== p.z)
check('every station gate stands at its checked place', stationPlaces.length >= 5 && wrong.length === 0, `${stationPlaces.length} places; wrong: ${JSON.stringify(wrong.slice(0, 3))}`)
check('every station gate has a place', Object.keys(oldGates).filter(id => id.startsWith('station-')).every(id => places[id]), Object.keys(places).join(' '))
said = await rebuild('status')
check('status says the cave was rebuilt from its seed', /rebuilt from seed 20261129 in waywillow/.test(said), said)
said = await rebuild('apply')
check('a dry run is used once: a second apply is refused', /Run \/gate rebuild dry first/.test(said), said)

// Arriving from another world at a spot that's rock now (a stored spot from the old cave, say): sent to the cave spawn.
await s.ask(`execute in waycave run fill ${mx} ${my - 1} ${mz} ${mx} ${my + 1} ${mz} stone`, 600)
await s.ask(`execute in waycave run tp rebuildkid ${mx + 0.5} ${my} ${mz + 0.5}`, 3000)
const stuckInRock = /Test passed\. count: [1-9]/i.test((await s.ask(`execute in waycave if entity @a[name=rebuildkid,x=${mx + 0.5},y=${my},z=${mz + 0.5},distance=..1.5]`, 600)).join(' '))
const inside = /Test passed\. count: [1-9]/i.test((await s.ask('execute in waycave if entity @a[name=rebuildkid,distance=0..]', 600)).join(' '))
check('an arrival at a spot inside rock goes to the cave spawn instead', !stuckInRock && inside)
await s.ask('mvtp rebuildkid w:lobby', 3000)

// ---------- a tampered backup ----------
console.log('\n# A changed backup')
const backupGates = path.join(backup, 'gates.yml'), original = readFileSync(backupGates)
writeFileSync(backupGates, Buffer.concat([original, Buffer.from('# changed\n')]))
const caveRebuilt = read('cave.yml')
said = await rebuild('undo')
check('undo refuses a backup whose gates.yml changed', /Nothing changed|can't be used/.test(said) && /checksum/.test(said), said)
check('and nothing changed: cave.yml still says rebuilt, the marker is still gone', read('cave.yml') === caveRebuilt && !(await blockIs(...marker, 'gold_block')))
writeFileSync(backupGates, original)

// ---------- undo ----------
console.log('\n# Undo')
await s.ask('mvtp rebuildkid w:waycave', 3000)
said = await rebuild('undo')
check('undo refuses with a player in the cave', /Nothing changed\./.test(said), said)
await s.ask('mvtp rebuildkid w:lobby', 3000)
kid.end()
said = await rebuild('undo', 420000)
check('undo puts the old cave back and says every block checks out', /are back as they were before the rebuild, and every block checks out/.test(said), said)
check('the marker block is back', await blockIs(...marker, 'gold_block'))
check('cave.yml is the one from before', read('cave.yml') === caveBefore)
// Sample the backup against the world: every 7th block of a line through the middle of the box, and every gate spot.
let sampled = 0, differ = []
if (snap) {
  const midY = snap.y0 + Math.floor(snap.h / 2), midZ = snap.z0 + Math.floor(snap.d / 2)
  await forceload(snap.x0, midZ, snap.x0 + snap.w - 1, midZ, true)
  for (let x = snap.x0; x < snap.x0 + snap.w; x += 7) for (const y of [midY - 3, midY, midY + 3]) {
    const want = snap.get(x, y, midZ).replace(/^minecraft:/, '')
    sampled++
    if (!(await blockIs(x, y, midZ, want))) differ.push(`${x} ${y} ${midZ} ${want}`)
  }
  await forceload(snap.x0, midZ, snap.x0 + snap.w - 1, midZ, false)
}
check('sampled blocks match the backup file', sampled > 20 && differ.length === 0, `${sampled} sampled; differ: ${differ.slice(0, 5).join('; ')}`)
await sleep(8000)
const back = await gates()
const moved = Object.keys(oldGates).filter(id => id.startsWith('station-')).filter(id => !back[id] || back[id].x !== oldGates[id].x || back[id].y !== oldGates[id].y || back[id].z !== oldGates[id].z)
check('every station gate is back where it was', moved.length === 0, moved.join(' '))
said = await rebuild('status')
check('status says the cave is the original again', /The cave is the original/.test(said), said)
said = await rebuild('undo')
check('a second undo has nothing to undo', /Nothing changed\./.test(said), said)
check('the backup is kept', existsSync(path.join(backup, 'cave.snapshot')))
await forceload(sp.x - 2, sp.z - 2, sp.x + 2, sp.z + 2, false)

check('the fault property did nothing without the test-only plugin', !s.log.some(l => /test fault/i.test(l)))
check('no Waycave errors in the log', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
await s.stop()
summary()
