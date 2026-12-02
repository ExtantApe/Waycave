// The Waycave's quick fixes, on a throwaway server on 127.0.0.1 with made-up worlds:
//   - upgrading from 0.9.1 rewrites old default wording once, with backups, and leaves custom labels and the built cave be,
//   - stepping out of a gate shows a title and one chat line,
//   - /gate clearview: a dry run changes nothing, applying clears every gate's zone and keeps the server's own light at 9
//     or more, undo puts every block back; and a cave built new needs no clearing,
//   - the mob guard stops hostile and unowned spawns and arrivals, hostile mobs from commands and other plugins
//     included, and never removes or blocks pets, named animals, other plugins' animals, MobSquad critters, NPCs,
//     armor stands or displays. Each rule has the same thing done outside the cave as its control.
// Needs WAYCAVE_TEST_BASE (made by test/prepare-small.mjs with a Vault jar), ./gradlew clean shadowJar hookJar, and
// WAYCAVE_TEST_OLD_JAR (the Waycave 0.9.1 jar) with WAYCAVE_TEST_OLD_CONFIG (its config.yml).
// Spawns come from the test hook, which asks the server to spawn with a given reason; one real spawner block is used too.
// Portals aren't covered here. Bots don't walk: the test hook reports the step into a gate.
import { copyFileSync, existsSync, readFileSync, rmSync, writeFileSync, mkdirSync } from 'node:fs'
import path from 'node:path'
import { Vec3 } from 'vec3'
import { Server, freshCopy, installJar, sleep, bot as joinBot, check, summary, DIR, RUN, HOOK_JAR, PLUGIN_JAR, TEST_SETTINGS } from './harness.mjs'

const OLD_JAR = process.env.WAYCAVE_TEST_OLD_JAR, OLD_CONFIG = process.env.WAYCAVE_TEST_OLD_CONFIG
if (!OLD_JAR || !existsSync(OLD_JAR) || !OLD_CONFIG || !existsSync(OLD_CONFIG)) throw new Error('Set WAYCAVE_TEST_OLD_JAR and WAYCAVE_TEST_OLD_CONFIG')

const s = new Server()
const dir = { north: [0, -1], south: [0, 1], east: [1, 0], west: [-1, 0] }
const data = f => path.join(DIR, 'plugins/Waycave', f)
const read = f => readFileSync(data(f), 'utf8')
async function bot(name) {
  const b = await joinBot(name, { physics: false })
  b.titles = []
  b._client.on('set_title_text', d => b.titles.push(JSON.stringify(d)))
  return b
}
async function gates() {
  const out = await s.ask('gate list', 1200), map = {}
  for (const l of out) {
    const m = l.match(/(\S+): (\S+) (-?\d+) (-?\d+) (-?\d+) (\w+) -> (\S+)(.*)/)
    if (m) map[m[1]] = { id: m[1], world: m[2], x: +m[3], y: +m[4], z: +m[5], facing: m[6], dest: m[7] }
  }
  return map
}
const labelOf = (yml, id) => yml.match(new RegExp(`^  ${id}:\\n(?:    .*\\n)*?    label: (.*)$`, 'm'))?.[1]
const setLabel = (yml, id, label) => yml.replace(new RegExp(`(^  ${id}:\\n(?:    .*\\n)*?    label: ).*$`, 'm'), `$1'${label}'`)
const tp = (who, world, x, y, z) => s.ask(`execute in ${world} run tp ${who} ${x} ${y} ${z}`, 700)
const isIn = async (who, world, ms = 9000) => {
  const end = Date.now() + ms
  while (Date.now() < end) {
    if ((await s.ask(`execute in ${world} if entity @a[name=${who},distance=0..]`, 300)).some(l => /Test passed/.test(l))) return true
    await sleep(300)
  }
  return false
}
const frontOf = (g, d = 2) => [g.x + 0.5 + dir[g.facing][0] * d, g.y, g.z + 0.5 + dir[g.facing][1] * d]
/** Stands the player in front of a gate and reports the step into it. */
async function step(b, g) {
  const from = frontOf(g), to = [g.x + 0.5, g.y, g.z + 0.5]
  await tp(b.username, g.world, ...from); await sleep(3500) // past the cooldown from arriving
  b.titles.length = 0; b.chat_log.length = 0
  s.send(`hookstep ${b.username} ${from.join(' ')} ${to.join(' ')}`)
  await sleep(4500)
}
const textSeen = b => JSON.stringify(Object.values(b.entities).filter(e => e.name === 'text_display').map(e => e.metadata))

/** Vine blocks the player's game holds in the zones in front of every cave gate: five to each side, six forward. */
async function vinesInZones(b, cave) {
  let found = 0, looked = 0
  for (const g of cave) {
    await tp(b.username, 'waycave', ...frontOf(g, 3)); await sleep(1800)
    const [fx, fz] = dir[g.facing]
    for (let d = 0; d <= 6; d++) for (let a = -5; a <= 5; a++) for (let y = g.y; y <= g.y + 14; y++) {
      const block = b.blockAt(new Vec3(g.x + fx * d + fz * a, y, g.z + fz * d + fx * a))
      if (block) looked++
      if (block && /cave_vines|hanging_roots|pointed_dripstone/.test(block.name)) found++
    }
  }
  return { found, looked }
}
const clearview = async action => {
  const from = s.log.length
  s.send(`gate clearview ${action}`)
  return (await s.waitFor(/Dry run|Took \d+|Put back|Nothing to change|Nothing changed|nothing to undo|failed/i, 90000, from)).replace(/^\[[^\]]*\]:? */, '')
}
/** The block's chunk is loaded first: a test on an unloaded block fails whatever is there. */
const blockTest = async (at, what) => {
  // A forceload only asks for the chunk, which loads a little later. Asked before then, the answer is "not loaded".
  for (let i = 0; i < 20; i++) {
    const said = (await s.ask(`execute in waycave if block ${at} ${what}`, 400)).join(' ')
    if (/Test passed/.test(said)) return 'passed'
    if (/Test failed/.test(said)) return 'failed'
    if (!/not loaded/i.test(said)) return 'no answer: ' + said.slice(0, 120)
    await sleep(250)
  }
  return 'still not loaded'
}
const misses = []
const isBlock = async (at, what) => {
  const [x, , z] = at.split(' ')
  await s.ask(`execute in waycave run forceload add ${x} ${z}`, 500)
  const answer = await blockTest(at, what)
  if (answer !== 'passed') {
    // Say what is there instead, so a miss shows its cause.
    let there = '?'
    for (const guess of ['air', 'cave_air', 'light', 'cave_vines', 'cave_vines_plant', 'hanging_roots', 'pointed_dripstone', 'water', 'glow_lichen']) {
      if (await blockTest(at, guess) === 'passed') { there = guess; break }
    }
    misses.push(`${at} wanted ${what}: ${answer}, found ${there}`)
  }
  await s.ask(`execute in waycave run forceload remove ${x} ${z}`, 150)
  return answer === 'passed'
}
const record = () => read('clearview-undo.yml').split('\n').filter(l => /^- /.test(l)).map(l => {
  const [at, before, after] = l.slice(2).replace(/^['"]|['"]$/g, '').split('|'); return { at, before, after }
})
const sample = (list, n) => list.filter((_, i) => i % Math.max(1, Math.floor(list.length / n)) === 0)
const built = (from = 0) => s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000, from)
const allowFlight = () => writeFileSync(path.join(DIR, 'server.properties'), readFileSync(path.join(DIR, 'server.properties'), 'utf8') + 'allow-flight=true\n')

// ---------- 0.9.1 builds a cave ----------
console.log('\n# 0.9.1 builds a cave on a small made-up server')
freshCopy()
allowFlight()
let oldConfig = readFileSync(OLD_CONFIG, 'utf8')
for (const [from, to] of TEST_SETTINGS) oldConfig = oldConfig.replace(from, to)
mkdirSync(path.join(DIR, 'plugins/Waycave'), { recursive: true })
writeFileSync(data('config.yml'), oldConfig)
copyFileSync(OLD_JAR, path.join(DIR, 'plugins', PLUGIN_JAR))
await s.start(); await built()
// Return gates are placed after the cave stands, one world at a time, so wait until the ones edited below are saved.
const WANTED = ['return-meadow', 'return-survival', 'return-creative']
for (const end = Date.now() + 180000; Date.now() < end; await sleep(2000)) {
  if (existsSync(data('gates.yml')) && WANTED.every(id => labelOf(read('gates.yml'), id))) break
}
await sleep(3000)
await s.stop()
const oldCave = read('cave.yml')
const saved = read('gates.yml')
check('control: 0.9.1 saved its own old default on its return gates', /Waycave/.test(labelOf(saved, 'return-creative') ?? ''), labelOf(saved, 'return-creative'))
const yml = setLabel(setLabel(saved, 'return-meadow', '<gold>Central Station'), 'return-survival', '<gold>Our Own Door')
writeFileSync(data('gates.yml'), yml)
check('control: the old and the custom label are in place before upgrading', labelOf(yml, 'return-meadow')?.includes('Central Station') && labelOf(yml, 'return-survival')?.includes('Our Own Door'))
const bmDir = path.join(DIR, 'plugins/BlueMap/maps'); mkdirSync(bmDir, { recursive: true })
const bmConf = path.join(bmDir, 'waycave.conf')
writeFileSync(bmConf, readFileSync(bmConf, 'utf8').replace(/^name: .*/m, 'name: "Central Station"'))

// ---------- Upgrade ----------
console.log('\n# Upgrading: the wording is rewritten once, and the built cave is left alone')
installJar()
copyFileSync(HOOK_JAR, path.join(DIR, 'plugins', 'DenyHook.jar'))
const mark = s.log.length
await s.start(); await sleep(15000)
const startLog = s.log.slice(mark)
const now = read('gates.yml')
check('the old "Central Station" label now reads Into the Waycave', labelOf(now, 'return-meadow')?.includes('<gold>Into the Waycave'), labelOf(now, 'return-meadow'))
check('so does the other old default 0.9.1 saved', labelOf(now, 'return-creative')?.includes('<gold>Into the Waycave'), labelOf(now, 'return-creative'))
check('a custom label is left as it was', labelOf(now, 'return-survival')?.includes('Our Own Door'), labelOf(now, 'return-survival'))
check('gates.yml was backed up as it was', existsSync(data('gates.yml.before-wording')) && read('gates.yml.before-wording') === yml)
check('config.yml is updated, with the old one backed up', read('config.yml').includes('Into the Waycave') && read('config.yml.before-wording') === oldConfig && !/This line has closed/.test(read('config.yml')))
check('a custom chamber label in config.yml is left as it was', read('config.yml').includes('Survival Trail'))
check('the BlueMap map is renamed, with its backup kept out of the maps folder', /^name: "Waycave"$/m.test(readFileSync(bmConf, 'utf8')) && existsSync(data('waycave.conf.before-wording')))
check('the console says what was rewritten', startLog.some(l => /Updated old default wording in config\.yml/.test(l)) && startLog.some(l => /Updated the old default label on \d+ return gates/.test(l)))
check('upgrading doesn\'t rebuild the cave or change its plan', !startLog.some(l => /Building the cave/.test(l)) && read('cave.yml') === oldCave)

// ---------- Players, signs and arrival ----------
console.log('\n# Gate names and arrival')
const alice = await bot('alice'), kid = await bot('bob')
await s.ask('lp user alice parent add family', 400)
await s.ask('lp user bob parent add kids', 400)
await s.ask('mvtp alice w:waycave', 2500); await s.ask('mvtp bob w:waycave', 2500)
await sleep(4000)
let G = await gates()
await tp('alice', 'waycave', 0.5, 65, -8.5); await sleep(3000)
check('the cave greets: the sign over the start chamber reads Welcome to Waycave, traveler', /Welcome to Waycave,.{0,20}traveler!/.test(textSeen(alice)))
await tp('alice', 'meadow', ...frontOf(G['return-meadow'], 4)); await sleep(4000)
check('the return gate out in a world reads Into the Waycave', /Into the Waycave/.test(textSeen(alice)) && !/Central Station/.test(textSeen(alice)))

await step(alice, G['return-meadow'])
check('stepping into the return gate takes her to the cave', await isIn('alice', 'waycave'))
await sleep(1500)
check('stepping out into the cave shows the Waycave title', alice.titles.some(t => /Waycave/.test(t)), alice.titles.join(' ').slice(0, 200))
check('and greets her in exactly one chat line', alice.chat_log.filter(m => /Welcome to Waycave, traveler!/.test(m)).length === 1, alice.chat_log.join(' | '))
await step(alice, G['station-meadow'])
check('stepping into the Meadow waygate takes her there', await isIn('alice', 'meadow'))
await sleep(1500)
check('stepping out shows the world\'s friendly name as a title', alice.titles.some(t => /Meadow/.test(t)), alice.titles.join(' ').slice(0, 200))
check('and says it in exactly one chat line', alice.chat_log.filter(m => /You're now in Meadow\./.test(m)).length === 1, alice.chat_log.join(' | '))
alice.titles.length = 0; alice.chat_log.length = 0
await s.ask('mvtp alice w:survival', 4000)
check('control: arriving some other way says nothing', alice.titles.length === 0 && !alice.chat_log.some(m => /You're now in/.test(m)), alice.chat_log.join(' | '))
await step(kid, G['station-meadow'])
check('a player without access steps there and goes nowhere, with no title', (await isIn('bob', 'waycave', 3000)) && kid.titles.length === 0 && !kid.chat_log.some(m => /You're now in/.test(m)))
kid.end()

// ---------- clearview on the cave 0.9.1 built ----------
console.log('\n# /gate clearview on the cave 0.9.1 built')
await s.ask('mvtp alice w:waycave', 2500)
await s.ask('gamemode spectator alice', 300)
G = await gates()
const caveGates = Object.values(G).filter(g => g.world === 'waycave')
const before = await vinesInZones(alice, caveGates)
check('control: the old cave has vines in front of its gates', before.found > 0 && before.looked > 1000, JSON.stringify(before))
const dry = await clearview('preview')
const [, dryRemove, dryLights] = dry.match(/(\d+) hanging blocks would come out.* and (\d+) invisible lights/) ?? []
check('the dry run says what it would do', +dryRemove > 0 && +dryLights > 0 && !/would still be below/.test(dry), dry)
const dryAgain = await vinesInZones(alice, caveGates)
check('and changes nothing: the vines are all still there, and there\'s no record', dryAgain.found === before.found && !existsSync(data('clearview-undo.yml')), `${dryAgain.found} of ${before.found}`)
const did = await clearview('apply')
check('applying does what the dry run said', did.includes(`Took ${dryRemove} hanging blocks`) && did.includes(`added ${dryLights} invisible lights`), did)
check('the server\'s own light is 9 or more on every walkable block', /light is 9 or more on every walkable block/.test(did), did)
const after = await vinesInZones(alice, caveGates)
check('no vine is left in front of any gate, as the player\'s game sees it', after.found === 0 && after.looked > 1000, JSON.stringify(after))
const changes = record()
check('what changed is recorded for undo', changes.length > 0 && changes.every(c => /air|light/.test(c.after)), `${changes.length} blocks`)
check('only hanging blocks and air were changed', changes.every(c => /cave_vines|hanging_roots|pointed_dripstone|minecraft:(cave_)?air/.test(c.before)))
const picked = sample(changes, 30)
let ok = 0
for (const c of picked) if (await isBlock(c.at, c.after)) ok++
check('control: sampled blocks now hold what the record says', ok === picked.length, `${ok}/${picked.length}; ${misses.splice(0).join('; ')}`)
const second = await clearview('apply')
check('a second apply finds nothing to change', /Nothing to change/.test(second), second)
alice.end()
await s.stop()
const m2 = s.log.length
await s.start(); await sleep(15000)
check('after a restart the cave still isn\'t rebuilt and the wording isn\'t rewritten again', !s.log.slice(m2).some(l => /Building the cave|Updated (the )?old default/.test(l)))
const undone = await clearview('undo')
check('undo says it put every block back', undone.includes(`Put back ${changes.length} blocks.`) && !/Left \d/.test(undone), undone)
ok = 0
for (const c of picked) if (await isBlock(c.at, c.before)) ok++
check('sampled blocks are what they were before', ok === picked.length, `${ok}/${picked.length}; ${misses.splice(0).join('; ')}`)
const dryBack = await clearview('preview')
check('and a dry run finds exactly what it found the first time', dryBack.includes(`${dryRemove} hanging blocks`) && dryBack.includes(`${dryLights} invisible lights`), dryBack)
check('there is nothing left to undo', /nothing to undo/i.test(await clearview('undo')))

// ---------- Mob guard ----------
console.log('\n# The mob guard')
const watcher = await bot('alice')
await s.ask('mvtp alice w:waycave', 2500); await s.ask('gamemode spectator alice', 300)
const hook = async cmd => (await s.ask(cmd, 600)).join('\n')
const find = async id => (await hook(`hookfind ${id}`)).match(/HOOK find \S+ (\S+)/)?.[1]
const CAVE = 'waycave 0.5 66 -6.5'
async function spawn(where, type, reason, flag) {
  const out = await hook(`hookspawn ${where} ${type} ${reason} ${flag}`)
  const id = out.match(/HOOK spawned ([0-9a-f-]{36})/)?.[1]
  if (!id) return { id: null, where: 'error ' + out }
  await sleep(300)
  return { id, where: await find(id) }
}
await s.ask('mvtp alice w:meadow', 3000); await sleep(2000)
const meadowAt = (await s.ask('data get entity alice Pos', 600)).join(' ').match(/\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]/)
const MEADOW = `meadow ${meadowAt[1]} ${meadowAt[2]} ${meadowAt[3]}`
const outside = []
for (const [type, reason] of [['ZOMBIE', 'SPAWNER_EGG'], ['SHEEP', 'BREEDING'], ['CREEPER', 'NATURAL']]) outside.push((await spawn(MEADOW, type, reason, 'plain')).where)
check('control: outside the cave the same spawns work', outside.every(w => w === 'meadow'), outside.join(' '))
await s.ask('mvtp alice w:waycave', 3000)
for (const [type, reason] of [['ZOMBIE', 'NATURAL'], ['ZOMBIE', 'SPAWNER_EGG'], ['SKELETON', 'DISPENSE_EGG'], ['SPIDER', 'SPAWNER'],
  ['SHEEP', 'SPAWNER_EGG'], ['SHEEP', 'BREEDING'], ['CHICKEN', 'EGG'], ['BAT', 'NATURAL'], ['SLIME', 'SLIME_SPLIT']]) {
  const m = await spawn(CAVE, type, reason, 'plain')
  check(`in the cave a ${reason} ${type.toLowerCase()} never appears`, m.where === 'gone', m.where)
}
// The cave is harm-free (D371): a hostile mob never appears, however it is made, unless a plugin chosen in
// cave.hostile-mobs-from made it.
for (const [what, type, reason, flag] of [
  ['a named zombie from an egg', 'ZOMBIE', 'SPAWNER_EGG', 'named'], ['another plugin\'s zombie', 'ZOMBIE', 'CUSTOM', 'plugin'],
  ['a zombie from a command', 'ZOMBIE', 'COMMAND', 'plain'], ['a creeper another plugin spawns', 'CREEPER', 'CUSTOM', 'plain']]) {
  const m = await spawn(CAVE, type, reason, flag)
  check(`in the cave ${what} never appears`, m.where === 'gone', m.where)
}
const kept = []
for (const [what, type, reason, flag] of [
  ['a tamed wolf bred', 'WOLF', 'BREEDING', 'tame'], ['a named mob from an egg', 'PIG', 'SPAWNER_EGG', 'named'],
  ['another plugin\'s companion', 'FOX', 'CUSTOM', 'plugin'], ['another plugin\'s marked mob by egg', 'PIG', 'SPAWNER_EGG', 'plugin'],
  ['a MobSquad critter (a chosen plugin)', 'ZOMBIE', 'CUSTOM', 'critter'],
  ['an NPC', 'VILLAGER', 'SPAWNER_EGG', 'npc'], ['a mob another plugin spawns', 'ALLAY', 'CUSTOM', 'plain'],
  ['a mob spawned a way Waycave doesn\'t know', 'COW', 'DEFAULT', 'plain'], ['an armor stand', 'ARMOR_STAND', 'DEFAULT', 'plain'],
  ['an armor stand placed with an egg', 'ARMOR_STAND', 'SPAWNER_EGG', 'plain'], ['a text display', 'TEXT_DISPLAY', 'CUSTOM', 'plain'],
  ['an interaction', 'INTERACTION', 'CUSTOM', 'plain']]) {
  const m = await spawn(CAVE, type, reason, flag)
  check(`in the cave ${what} is left alone`, m.where === 'waycave', m.where)
  kept.push([what, m.id])
}
const summoned = (await s.ask('execute in waycave run summon minecraft:cat 0.5 66 -6.5', 800)).join(' ')
check('an admin\'s /summon still works (not one of the blocked ways)', /Summoned/.test(summoned), summoned)

// A real spawner block, with the player beside it, where the cave's rules have to hold with nothing faked.
const SPAWNER = 'minecraft:spawner{SpawnData:{entity:{id:"minecraft:rabbit"},custom_spawn_rules:{block_light_limit:[0,15],sky_light_limit:[0,15]}},MinSpawnDelay:20,MaxSpawnDelay:30,Delay:20,RequiredPlayerRange:16,SpawnRange:2,MaxNearbyEntities:20}'
await tp('alice', 'waycave', 3.5, 66, -6.5); await s.ask('gamemode creative alice', 400)
const logAt = s.log.length
await s.ask(`execute in waycave run setblock 0 70 -6 ${SPAWNER}`, 600)
await sleep(15000)
check('a real spawner in the cave makes nothing', (await s.count('@e[type=rabbit]', 'waycave')) === 0)
check('and the guard says it stopped it', s.log.slice(logAt).some(l => /Mob guard stopped a rabbit spawn \(SPAWNER\)/.test(l)))
await s.ask('execute in waycave run setblock 0 70 -6 minecraft:air', 400)

console.log('\n# Arrivals from another world')
await s.ask('mvtp alice w:meadow', 3000); await sleep(1500)
await s.ask(`execute in meadow run forceload add ${Math.floor(+meadowAt[1])} ${Math.floor(+meadowAt[3])}`, 800)
await s.ask('execute in waycave run forceload add 0 -6', 800)
for (const [what, type, flag, comes] of [
  ['a hostile mob', 'ZOMBIE', 'plain', false], ['a stray animal', 'SHEEP', 'plain', false],
  ['someone\'s tamed wolf (turned back)', 'WOLF', 'tame', false], ['a named animal (turned back)', 'COW', 'named', false],
  ['another plugin\'s animal', 'FOX', 'plugin', true], ['another plugin\'s zombie', 'ZOMBIE', 'plugin', false],
  ['an armor stand', 'ARMOR_STAND', 'plain', true],
  ['a text display', 'TEXT_DISPLAY', 'plain', true]]) {
  const m = await spawn(MEADOW, type, 'CUSTOM', flag)
  await s.ask(`execute in waycave run tp ${m.id} 0.5 66 -6.5`, 900)
  const where = await find(m.id)
  if (comes) check(`${what} sent into the cave is left alone, and arrives`, where === 'waycave', where)
  else check(`${what} sent into the cave stays where it was, alive`, where === 'meadow', where)
}
await s.ask('mvtp alice w:waycave', 3000); await sleep(65000)
const still = []
for (const [what, id] of kept) {
  const where = await find(id)
  if (where !== 'waycave') still.push(`${what}: ${where}`)
}
check('over a minute later, everything left alone is still there: nothing sweeps the cave', still.length === 0, still.join('; '))
check('no errors from Waycave in the log', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
watcher.end()
await s.stop()

// ---------- A cave built new ----------
console.log('\n# A cave built new by this version')
freshCopy()
allowFlight()
installJar()
const m3 = s.log.length
await s.start(); await built(m3); await sleep(10000)
check('the new cave builds and passes the walk over its real blocks', s.log.slice(m3).some(l => /The cave is built and every chamber and gate can be walked to/.test(l)))
const b3 = await bot('alice')
await s.ask('lp user alice parent add family', 400)
await s.ask('mvtp alice w:waycave', 3000); await s.ask('gamemode spectator alice', 300)
const fresh = await clearview('preview')
check('it needs no clearing and no extra light', /nothing to change/i.test(fresh), fresh)
check('and the server\'s own light is 9 or more on every walkable block', /below 9 on 0 walkable spots/.test(fresh), fresh)
const newGates = Object.values(await gates()).filter(g => g.world === 'waycave')
const clean = await vinesInZones(b3, newGates)
check('no vine hangs in front of any gate, as the player\'s game sees it', newGates.length > 0 && clean.found === 0 && clean.looked > 1000, JSON.stringify(clean))
check('no errors from Waycave in the log (new cave)', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
b3.end()
await s.stop()
rmSync(RUN, { recursive: true, force: true })
check('clean-up: the run folder this test made is gone', !existsSync(RUN))
summary()
process.exit()
