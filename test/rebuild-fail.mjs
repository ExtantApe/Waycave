// /gate rebuild (K986) when a step fails, on a throwaway server on 127.0.0.1 with made-up worlds. Each failure is made
// on purpose through the test-only DenyHook plugin (hookfault), which a shipped server never has:
//   - a failed block check puts the old cave back by itself,
//   - a throw while placing stops the placing once and puts the old cave back,
//   - a put-back that fails partway leaves the cave closed (teleports in refused) and undo then restores it,
//   - an undo that fails partway leaves the cave closed and a second undo restores it,
//   - a server stopped partway through apply comes back closed, and undo restores every block,
//   - a server stopped partway through an undo comes back closed, and a second undo finishes.
// Needs WAYCAVE_TEST_BASE (made by test/prepare-small.mjs) and ./gradlew clean shadowJar hookJar.
// Bots don't walk here and never use a block. Players are put in the cave by command.
import { copyFileSync, existsSync, readFileSync, readdirSync } from 'node:fs'
import { gunzipSync } from 'node:zlib'
import path from 'node:path'
import { Server, freshCopy, installJar, sleep, bot as joinBot, check, summary, DIR, HOOK_JAR } from './harness.mjs'

const s = new Server()
const data = f => path.join(DIR, 'plugins/Waycave', f)
const read = f => readFileSync(data(f), 'utf8')
const built = (from = 0) => s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000, from)
const FINAL = /were put back from the backup and check out|The cave stays closed\. Run|are back as they were before the rebuild|The undo didn't finish|The cave is rebuilt:|Rebuild dry run passed|Nothing changed\.|The cave is the original|The cave was rebuilt|A rebuild was cut short/

/** Runs a /gate rebuild step and returns what it said, up to its final line (or until stop matches). */
async function rebuild(args, ms = 420000, stop = FINAL) {
  const from = s.log.length
  s.send('gate rebuild ' + args)
  await s.waitFor(stop, ms, from)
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
const fault = steps => s.ask('hookfault ' + steps, 600)
// Newer servers print "Count: 1", older ones "count: 1".
const inCave = async name => /Test passed\. count: [1-9]/i.test((await s.ask(`execute in waycave if entity @a[name=${name},distance=0..]`, 600)).join(' '))
const latestBackup = () => {
  const root = data('rebuild-backups')
  const all = existsSync(root) ? readdirSync(root).sort() : []
  return all.length ? path.join(root, all.at(-1)) : null
}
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

// ---------- the old cave ----------
console.log('\n# The old cave is built on a small made-up server, with the test-only plugin')
freshCopy()
installJar()
copyFileSync(HOOK_JAR, DIR + '/plugins/DenyHook.jar')
await s.start(); await built()
for (const end = Date.now() + 180000; Date.now() < end; await sleep(2000)) {
  if (Object.keys(await gates()).filter(id => id.startsWith('station-')).length >= 5) break
}
await sleep(5000)
const oldGates = await gates()
check('control: the old cave has station gates', Object.keys(oldGates).filter(id => id.startsWith('station-')).length >= 5, Object.keys(oldGates).join(' '))
const gatesBefore = read('gates.yml'), caveBefore = read('cave.yml')
const sp = Object.values(oldGates).find(g => g.world === 'waycave')
const marker = [sp.x, sp.y + 2, sp.z]
await forceload(sp.x - 2, sp.z - 2, sp.x + 2, sp.z + 2, true)
await s.ask(`execute in waycave run setblock ${marker.join(' ')} gold_block`, 600)
check('control: the marker block is in the old cave', await blockIs(...marker, 'gold_block'))
const caveMarked = read('cave.yml')

/** The old cave stands exactly as before: marker, both files, open to visitors. */
async function oldCaveBack(label, kid) {
  await forceload(sp.x - 2, sp.z - 2, sp.x + 2, sp.z + 2, true) // a restart or a sample may have unloaded it
  check(`${label}: the marker block is back`, await blockIs(...marker, 'gold_block'))
  check(`${label}: cave.yml and gates.yml are the ones from before`, read('cave.yml') === caveMarked && read('gates.yml') === gatesBefore)
  const said = await rebuild('status')
  check(`${label}: status says the cave is the original`, /The cave is the original/.test(said), said)
  const tp = (await s.ask(`mvtp ${kid} w:waycave`, 3000)).join(' | ')
  check(`${label}: the cave is open again: a player can go in`, await inCave(kid), tp)
  await s.ask(`mvtp ${kid} w:lobby`, 3000)
}
check('control: the test-only plugin is running', s.log.some(l => /Enabling DenyHook/.test(l)))
const kid = await joinBot('failkid', { physics: false })
await sleep(1500)

// ---------- a failed block check ----------
console.log('\n# A failed block check puts the old cave back by itself')
await fault('verify')
let said = await rebuild('dry')
check('control: the dry run passes', /Rebuild dry run passed/.test(said), said)
said = await rebuild('apply')
check('the failed check is reported, and the put-back passes', /Test fault: the block check fails/.test(said) && /were put back from the backup and check out/.test(said), said)
await oldCaveBack('after the automatic put-back', 'failkid')

// ---------- a throw while placing ----------
console.log('\n# A throw while placing stops once and puts the old cave back')
await fault('place')
await rebuild('dry')
const before = s.log.length
said = await rebuild('apply')
check('placing stops with the reason, and the put-back passes', /Placing blocks failed: test fault/.test(said) && /were put back from the backup and check out/.test(said), said)
const throws = s.log.slice(before).filter(l => /IllegalStateException: test fault/.test(l)).length
check('the throw is logged once, not every tick', throws === 1, `${throws} times`)
await oldCaveBack('after the throw', 'failkid')

// ---------- a put-back that fails partway ----------
console.log('\n# A put-back that fails partway leaves the cave closed')
await fault('verify,putback')
await rebuild('dry')
said = await rebuild('apply')
check('the put-back says it didn\'t finish and the cave stays closed', /didn't finish cleanly/.test(said) && /The cave stays closed/.test(said), said)
check('cave.yml still holds the journal', /^rebuilding:/m.test(read('cave.yml')))
await s.ask('mvtp failkid w:waycave', 3000)
check('a teleport into the closed cave is refused', !(await inCave('failkid')))
said = await rebuild('status')
check('status says a rebuild was cut short', /A rebuild was cut short/.test(said), said)
said = await rebuild('undo')
check('undo puts the old cave back', /are back as they were before the rebuild, and every block checks out/.test(said), said)
await oldCaveBack('after undo of a failed put-back', 'failkid')

// ---------- an undo that fails partway ----------
console.log('\n# An undo that fails partway leaves the cave closed')
await rebuild('dry')
said = await rebuild('apply')
check('control: apply builds the seeded cave', /The cave is rebuilt:/.test(said), said)
await fault('restore-place')
said = await rebuild('undo')
check('the undo stops partway and says so', /The undo didn't finish/.test(said) && /Placing blocks failed: test fault/.test(said), said)
await s.ask('mvtp failkid w:waycave', 3000)
check('a teleport into the half-restored cave is refused', !(await inCave('failkid')))
said = await rebuild('undo')
check('a second undo puts the old cave back', /are back as they were before the rebuild, and every block checks out/.test(said), said)
await oldCaveBack('after a second undo', 'failkid')

// ---------- a server stopped partway through apply ----------
console.log('\n# A server stopped partway through apply')
kid.end(); await sleep(1500)
await fault('slow')
said = await rebuild('dry')
check('control: the dry run passes', /Rebuild dry run passed/.test(said), said)
const applyFrom = s.log.length
said = await rebuild('apply', 420000, /Placing blocks now|Nothing changed\./)
check('control: apply starts placing, slowly', /Placing blocks now/.test(said), said)
const backup = latestBackup()
await sleep(4000)
await s.stop()
check('the server stopped before apply finished', !s.log.slice(applyFrom).some(l => /The cave is rebuilt/.test(l)))
check('cave.yml holds the journal after the stop', /^rebuilding:/m.test(read('cave.yml')))
const restart = s.log.length
await s.start()
await sleep(8000)
said = await rebuild('status')
check('after the restart, status says the rebuild was cut short', /A rebuild was cut short/.test(said), said)
check('and the cave wasn\'t built over', !s.log.slice(restart).some(l => /Building the cave:/.test(l)))
const kid2 = await joinBot('failkid', { physics: false })
await sleep(1500)
await s.ask('mvtp failkid w:waycave', 3000)
check('after the restart, a teleport into the cave is refused', !(await inCave('failkid')))
said = await rebuild('undo')
check('undo after the restart puts the old cave back', /are back as they were before the rebuild, and every block checks out/.test(said), said)
const snap = backup && readSnapshot(path.join(backup, 'cave.snapshot'))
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
check('sampled blocks match the backup file after the restart and undo', sampled > 20 && differ.length === 0, `${sampled} sampled; differ: ${differ.slice(0, 5).join('; ')}`)
await oldCaveBack('after the restart and undo', 'failkid')
await sleep(8000)
const back = await gates()
const moved = Object.keys(oldGates).filter(id => id.startsWith('station-')).filter(id => !back[id] || back[id].x !== oldGates[id].x || back[id].y !== oldGates[id].y || back[id].z !== oldGates[id].z)
check('every station gate is back where it was', moved.length === 0, moved.join(' '))
kid2.end(); await sleep(1500)

// ---------- a server stopped partway through an undo ----------
console.log('\n# A server stopped partway through an undo')
await rebuild('dry')
said = await rebuild('apply')
check('control: apply builds the seeded cave', /The cave is rebuilt:/.test(said), said)
const undoBackup = latestBackup()
await fault('slow')
const undoFrom = s.log.length
said = await rebuild('undo', 420000, /Putting the old cave back now|The undo didn't finish|Nothing changed/)
check('control: undo starts putting blocks back, slowly', /Putting the old cave back now/.test(said), said)
check('cave.yml holds the journal once undo moves blocks', /^rebuilding:/m.test(read('cave.yml')))
check('today\'s gates.yml and cave.yml were kept before any block moved',
  ['gates.yml.pre-undo', 'cave.yml.pre-undo'].every(f => undoBackup && existsSync(path.join(undoBackup, f))))
await sleep(4000)
await s.stop()
check('the server stopped before the undo finished', !s.log.slice(undoFrom).some(l => /are back as they were before the rebuild/.test(l)))
const restart2 = s.log.length
await s.start()
await sleep(8000)
said = await rebuild('status')
check('after the restart mid-undo, status says it was cut short', /A rebuild was cut short/.test(said), said)
check('and the cave wasn\'t built over', !s.log.slice(restart2).some(l => /Building the cave:/.test(l)))
const kid3 = await joinBot('failkid', { physics: false })
await sleep(1500)
await s.ask('mvtp failkid w:waycave', 3000)
check('after the restart mid-undo, a teleport into the cave is refused', !(await inCave('failkid')))
said = await rebuild('undo')
check('a second undo after the restart puts the old cave back', /are back as they were before the rebuild, and every block checks out/.test(said), said)
await oldCaveBack('after a restart mid-undo and a second undo', 'failkid')
kid3.end()

const unexpected = s.errors().filter(l => !/test fault|placing blocks failed|failed its checks/i.test(l))
check('no Waycave errors in the log besides the faults made on purpose', unexpected.length === 0, unexpected.slice(0, 3).join(' | '))
await s.stop()
if (!summary()) {
  console.log('\n# Waycave and hook lines from the server log, for the failures above')
  for (const l of s.log.filter(l => /Waycave|HOOK|fault/.test(l)).slice(-150)) console.log('  ' + l)
}
