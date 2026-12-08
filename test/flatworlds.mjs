// Flat worlds are for building (owner, 2026-12-07: "in all flatlands, there should be zero mobs and nothing other than
// the Waygate (no Mobbits allowed, either to come out or follow in)"). On a throwaway server on 127.0.0.1 with made-up
// worlds, with Mobbits installed:
//   - no mob spawns in a flat world, whatever made it (the world, a spawner, an egg, breeding, a command, another plugin,
//     a Mobbit), and none arrives from another world; the same spawns and arrivals work in a world that isn't flat,
//   - wild mobs already in a world that becomes flat are cleared, at once in loaded chunks and as other chunks load;
//     pets, named mobs and other plugins' mobs are left and logged,
//   - a sidekick Mobbit never follows a player into a flat world, by a Waygate or a plain teleport, the player is told
//     kindly, and the sidekick is back when they leave,
//   - the ground is breakable and buildable, except round the Waygate, and a spawn egg is refused with a word,
//   - Waycave's generator makes bedrock, dirt and grass and nothing else, and new ground gets no structures.
// Needs WAYCAVE_TEST_BASE (made by test/prepare-small.mjs), ./gradlew build hookJar, and WAYCAVE_TEST_MOBBITS_JAR (a
// Mobbits 0.14.0 or later jar). Spawns come from the test hook, which asks the server to spawn with a given reason; one
// real spawner block is used too. Bots don't walk: the test hook reports the step into a gate.
// On 26.3 bots can't use blocks: set WAYCAVE_TEST_NOBLOCKS=1 there and the break, place and egg checks are skipped
// (the server-side spawn guard still covers eggs). On 26.2 and 26.3 set WAYCAVE_TEST_NOWALK=1 too.
import { copyFileSync, existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { Vec3 } from 'vec3'
import { Server, freshCopy, installJar, sleep, bot as joinBot, check, summary, DIR, RUN, HOOK_JAR } from './harness.mjs'

const MOBBITS = process.env.WAYCAVE_TEST_MOBBITS_JAR
if (!MOBBITS || !existsSync(MOBBITS)) throw new Error('Set WAYCAVE_TEST_MOBBITS_JAR to a Mobbits jar')
const NOBLOCKS = process.env.WAYCAVE_TEST_NOBLOCKS === '1'
const s = new Server()
const dir = { north: [0, -1], south: [0, 1], east: [1, 0], west: [-1, 0] }
const cfg = path.join(DIR, 'plugins/Waycave/config.yml')
const hook = async cmd => (await s.ask(cmd, 600)).join('\n')
const find = async id => (await hook(`hookfind ${id}`)).match(/HOOK find \S+ (\S+)/)?.[1]
async function spawn(where, type, reason, flag) {
  const out = await hook(`hookspawn ${where} ${type} ${reason} ${flag}`)
  const id = out.match(/HOOK spawned ([0-9a-f-]{36})/)?.[1]
  if (!id) return { id: null, where: /HOOK refused/.test(out) ? 'gone' : 'error ' + out.slice(0, 160) }
  await sleep(300)
  return { id, where: await find(id) }
}
async function gates() {
  const out = await s.ask('gate list', 1200), map = {}
  for (const l of out) {
    const m = l.match(/(\S+): (\S+) (-?\d+) (-?\d+) (-?\d+) (\w+) -> (\S+)(.*)/)
    if (m) map[m[1]] = { id: m[1], world: m[2], x: +m[3], y: +m[4], z: +m[5], facing: m[6], dest: m[7] }
  }
  return map
}
const tp = (who, world, x, y, z) => s.ask(`execute in ${world} run tp ${who} ${x} ${y} ${z}`, 700)
const isIn = async (who, world, ms = 9000) => {
  for (const end = Date.now() + ms; Date.now() < end; await sleep(300)) {
    if ((await s.ask(`execute in ${world} if entity @a[name=${who},distance=0..]`, 300)).some(l => /Test passed/.test(l))) return true
  }
  return false
}
const count = (sel, world) => s.count(sel.replace(']', ',distance=0..]'), world)
const until = async (fn, ms = 5000, every = 300) => { for (const end = Date.now() + ms; Date.now() < end; await sleep(every)) if (await fn()) return true; return false }
const frontOf = (g, d = 2) => [g.x + 0.5 + dir[g.facing][0] * d, g.y, g.z + 0.5 + dir[g.facing][1] * d]
async function step(b, g) {
  const from = frontOf(g), to = [g.x + 0.5, g.y, g.z + 0.5]
  await tp(b.username, g.world, ...from); await sleep(3500) // past the cooldown from arriving
  b.chat_log.length = 0
  s.send(`hookstep ${b.username} ${from.join(' ')} ${to.join(' ')}`)
  await sleep(4500)
}
const said = b => b.chat_log.join(' | ')
const isBlock = async (world, x, y, z, what) => (await s.ask(`execute in ${world} if block ${x} ${y} ${z} ${what}`, 400)).some(l => /Test passed/.test(l))
const spotOf = async who => (await s.ask(`data get entity ${who} Pos`, 600)).join(' ').match(/\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]/).slice(1).map(Number)
const setFlat = async list => {
  writeFileSync(cfg, readFileSync(cfg, 'utf8').replace(/^(flat-worlds:\n  worlds: ).*$/m, `$1${JSON.stringify(list)}`))
  return (await s.ask('gate reload', 2500)).join(' ')
}

console.log('\n# Setting up: Waycave, Mobbits and the test hook on a small made-up server')
freshCopy()
writeFileSync(path.join(DIR, 'server.properties'), readFileSync(path.join(DIR, 'server.properties'), 'utf8') + 'allow-flight=true\n')
installJar()
copyFileSync(HOOK_JAR, path.join(DIR, 'plugins/DenyHook.jar'))
copyFileSync(MOBBITS, path.join(DIR, 'plugins/Mobbits.jar'))
check('control: the test config lists *flatlands as flat', /^flat-worlds:\n  worlds: \["\*flatlands"\]$/m.test(readFileSync(cfg, 'utf8')))
await s.start()
await s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000)
for (const end = Date.now() + 180000; Date.now() < end; await sleep(2000)) if ((await gates())['return-flatlands']) break
await sleep(3000)
const G = await gates()
check('Mobbits is running beside Waycave', s.log.some(l => /Enabling Mobbits v/.test(l)))
const listed = s.log.find(l => /Flat worlds, kept for building with no mobs:/.test(l)) ?? ''
check('Waycave names the flat worlds at startup, and only those', ['flatlands', 'kids_flatlands', 'friends_flatlands', 'quiet_flatlands'].every(w => listed.includes(w))
  && !/creative|meadow|survival|waycave/.test(listed.split('mobs:')[1] ?? ''), listed)
// Reads one world's rule and waits for its own answer, since a slow tick can push the reply past ask()'s window.
async function rule(world, name) {
  const from = s.log.length
  await s.ask(`execute in ${world} run gamerule ${name}`, 500)
  for (let i = 0; i < 20 && !s.log.slice(from).some(l => l.includes(`Gamerule ${name} is`)); i++) await sleep(250)
  return s.log.slice(from).find(l => l.includes(`Gamerule ${name} is`)) ?? s.log.slice(from).join(' ')
}
for (const name of ['spawn_mobs', 'spawn_monsters', 'spawner_blocks_work', 'spawn_patrols', 'spawn_phantoms', 'spawn_wandering_traders', 'spawn_wardens']) {
  const out = await rule('kids_flatlands', name)
  check(`kids_flatlands has ${name} off`, new RegExp(`${name} is currently set to:? false`).test(out), out.slice(-120))
}
const ctl = await rule('survival', 'spawner_blocks_work')
check('control: a world that isn\'t flat keeps its spawners working', /spawner_blocks_work is currently set to:? true/.test(ctl), ctl.slice(-120))

const alice = await joinBot('alice', { physics: false })
await s.ask('lp user alice parent add family', 500)
await s.ask('mvtp alice w:flatlands', 3000); await isIn('alice', 'flatlands'); await sleep(1500)
const [fx, fy, fz] = await spotOf('alice')
const FLAT = `flatlands ${fx + 3} ${fy} ${fz}`
await s.ask('mvtp alice w:survival', 3000); await isIn('alice', 'survival'); await sleep(1500)
const [cx, cy, cz] = await spotOf('alice')
const OUTSIDE = `survival ${cx + 3} ${cy} ${cz}`

// ---------- Spawns ----------
console.log('\n# No mob spawns in a flat world, however it is made')
const WAYS = [['ZOMBIE', 'NATURAL', 'plain', 'a natural zombie'], ['SHEEP', 'SPAWNER_EGG', 'plain', 'a sheep from an egg'],
  ['COW', 'BREEDING', 'plain', 'a bred calf'], ['SPIDER', 'SPAWNER', 'plain', 'a spider from a spawner'],
  ['ZOMBIE', 'COMMAND', 'plain', 'a zombie from a command'], ['PIG', 'CUSTOM', 'plugin', 'another plugin\'s pig'],
  ['WOLF', 'BREEDING', 'tame', 'a tamed wolf bred'], ['PIG', 'SPAWNER_EGG', 'named', 'a named pig from an egg'],
  ['BEE', 'CUSTOM', 'mobbit', 'a Mobbit'], ['VILLAGER', 'SPAWNER_EGG', 'npc', 'an NPC'], ['CHICKEN', 'EGG', 'plain', 'a chick from a thrown egg'],
  ['SLIME', 'SLIME_SPLIT', 'plain', 'a split slime'], ['IRON_GOLEM', 'BUILD_IRONGOLEM', 'plain', 'a built iron golem']]
const outside = []
for (const [type, reason, flag] of WAYS) { const m = await spawn(OUTSIDE, type, reason, flag); outside.push(`${type}/${reason}: ${m.where}`) }
check('control: in a world that isn\'t flat the same spawns all work', outside.every(o => o.endsWith(': survival')), outside.filter(o => !o.endsWith(': survival')).join(' '))
await s.ask(`execute in survival run kill @e[type=!player,distance=0..]`, 600)
for (const [type, reason, flag, what] of WAYS) {
  const m = await spawn(FLAT, type, reason, flag)
  check(`in a flat world ${what} never appears`, m.where === 'gone', m.where)
}
for (const [type, what] of [['ARMOR_STAND', 'an armor stand'], ['TEXT_DISPLAY', 'a text display']]) {
  const m = await spawn(FLAT, type, 'CUSTOM', 'plain')
  check(`in a flat world ${what} (not a mob) can still be placed`, m.where === 'flatlands', m.where)
}
const summon = (await s.ask(`execute in flatlands run summon minecraft:zombie ${fx} ${fy} ${fz}`, 800)).join(' ')
check('an admin\'s /summon of a mob in a flat world makes nothing', await count('@e[type=zombie]', 'flatlands') === 0, summon.slice(-120))
check('and the log says what was stopped', s.log.some(l => /Stopped a zombie spawn \(COMMAND\) in flat world flatlands/.test(l)))

const SPAWNER = 'minecraft:spawner{SpawnData:{entity:{id:"minecraft:rabbit"},custom_spawn_rules:{block_light_limit:[0,15],sky_light_limit:[0,15]}},MinSpawnDelay:20,MaxSpawnDelay:30,Delay:20,RequiredPlayerRange:16,SpawnRange:2,MaxNearbyEntities:20}'
await s.ask(`execute in survival run setblock ${Math.floor(cx) + 4} ${Math.floor(cy) + 2} ${Math.floor(cz)} ${SPAWNER}`, 600)
check('control: a real spawner works in a world that isn\'t flat', await until(async () => await count('@e[type=rabbit]', 'survival') > 0, 20000, 1000))
await s.ask(`execute in survival run setblock ${Math.floor(cx) + 4} ${Math.floor(cy) + 2} ${Math.floor(cz)} air`, 400)
await s.ask(`execute in survival run kill @e[type=rabbit,distance=0..]`, 400)
await s.ask('mvtp alice w:flatlands', 3000); await isIn('alice', 'flatlands'); await sleep(1500)
await s.ask(`execute in flatlands run setblock ${Math.floor(fx) + 4} ${Math.floor(fy) + 2} ${Math.floor(fz)} ${SPAWNER}`, 600)
await sleep(20000)
check('a real spawner in a flat world makes nothing, with the player beside it', await count('@e[type=rabbit]', 'flatlands') === 0)
await s.ask(`execute in flatlands run setblock ${Math.floor(fx) + 4} ${Math.floor(fy) + 2} ${Math.floor(fz)} air`, 400)

console.log('\n# No mob comes in from another world')
await s.ask(`execute in survival run forceload add ${Math.floor(cx)} ${Math.floor(cz)}`, 600)
await s.ask(`execute in flatlands run forceload add ${Math.floor(fx)} ${Math.floor(fz)}`, 600)
for (const [type, flag, what] of [['SHEEP', 'plain', 'a sheep'], ['ZOMBIE', 'plain', 'a zombie'], ['WOLF', 'tame', 'someone\'s tamed wolf'],
  ['BEE', 'mobbit', 'a Mobbit'], ['FOX', 'plugin', 'another plugin\'s fox']]) {
  const m = await spawn(OUTSIDE, type, 'CUSTOM', flag)
  await s.ask(`execute in flatlands run tp ${m.id} ${fx} ${fy} ${fz}`, 900)
  check(`${what} sent into a flat world stays where it was, alive`, (await find(m.id)) === 'survival', await find(m.id))
}
await s.ask('execute in meadow run forceload add 0 0', 600)
const sheep = await spawn(OUTSIDE, 'SHEEP', 'CUSTOM', 'plain')
await s.ask(`execute in meadow run tp ${sheep.id} 0 -60 0`, 900)
check('control: the same sheep sent to a world that isn\'t flat arrives', (await find(sheep.id)) === 'meadow', await find(sheep.id))
await s.ask('execute in meadow run kill @e[type=sheep,distance=0..]', 400)
await s.ask('execute in meadow run forceload remove 0 0', 400)
await s.ask(`execute in survival run kill @e[type=!player,distance=0..]`, 600)

// ---------- Clearing ----------
console.log('\n# Mobs already there when a world becomes flat: cleared, or for a pet, sent to its owner')
const FAR = 400
await setFlat(['flatlands', 'kids_flatlands', 'quiet_flatlands'])
// alice's last place outside the flat worlds: a spot in survival, remembered as she leaves for flatlands
const [lx, lz] = [40, 40]
await s.ask('mvtp alice w:survival', 3000); await isIn('alice', 'survival')
await tp('alice', 'survival', lx + 0.5, -60, lz + 0.5); await sleep(1500)
await s.ask('mvtp alice w:flatlands', 3000); await isIn('alice', 'flatlands'); await sleep(500)
alice.chat_log.length = 0
await s.ask(`execute in friends_flatlands run forceload add 0 0`, 600)
await s.ask(`execute in friends_flatlands run forceload add ${FAR} 0`, 1500)
const here = {}
for (const [k, type, flag] of [['wild', 'COW', 'plain'], ['alicesCat', 'CAT', 'tameby:alice'], ['strayCat', 'CAT', 'tame'], ['named', 'PIG', 'named'],
  ['npc', 'VILLAGER', 'npc'], ['mobbit', 'BEE', 'mobbit'], ['plugin', 'FOX', 'plugin']]) { // animals, since a peaceful world would take a zombie away itself
  here[k] = await spawn(`friends_flatlands ${0.5 + Object.keys(here).length} -60 0.5`, type, 'CUSTOM', flag)
}
const far = {}
for (const [k, type, flag] of [['wild', 'SHEEP', 'plain'], ['wild2', 'PIG', 'plain'], ['pet', 'WOLF', 'tame'], ['named', 'PIG', 'named'], ['plugin', 'FOX', 'plugin']]) {
  far[k] = await spawn(`friends_flatlands ${FAR + 0.5} -60 ${0.5 + Object.keys(far).length}`, type, 'CUSTOM', flag)
}
const wheres = o => Object.fromEntries(Object.entries(o).map(([k, m]) => [k, m.where]))
check('control: while friends_flatlands isn\'t listed, mobs can be put there', [...Object.values(here), ...Object.values(far)].every(m => m.where === 'friends_flatlands'),
  JSON.stringify({ here: wheres(here), far: wheres(far) }))
await s.ask(`execute in friends_flatlands run forceload remove ${FAR} 0`, 600)
await until(async () => (await find(far.wild.id)) === 'gone', 30000, 1000)
check('control: the far chunk has unloaded', (await find(far.wild.id)) === 'gone')
const from = s.log.length
// A pet sent to the lobby's spawn, with nobody near, would sit alive in an unloaded chunk; keep that ground loaded to look.
await s.ask('execute in minecraft:overworld run forceload add -16 -16 16 16', 1500)
await setFlat(['*flatlands'])
await sleep(4000) // pets move a tick later, after their landing chunks load
const logSince = () => s.log.slice(from).filter(l => /Flat world friends_flatlands/.test(l)).join(' / ')
const full = async id => (await hook(`hookfind ${id}`)).match(/HOOK find \S+ (.*)$/m)?.[1] ?? ''
check('listing it again clears a wild mob in a loaded chunk at once', (await find(here.wild.id)) === 'gone', await find(here.wild.id))
check('and another plugin\'s mob that nobody owns', (await find(here.plugin.id)) === 'gone', await find(here.plugin.id))
const cat = await full(here.alicesCat.id), [, cx2, , cz2] = (cat.match(/^survival at (-?\d+) (-?\d+) (-?\d+)/) ?? []).map(Number)
check('alice\'s cat is sent to where she last stood outside the flat worlds', /^survival at/.test(cat) && Math.abs(cx2 - lx) <= 1 && Math.abs(cz2 - lz) <= 1, cat)
check('and she\'s told, in chat, where it went', /Your cat can't stay in .+ so it's waiting where you last were in /i.test(said(alice)), said(alice))
await sleep(1000)
const stray = await find(here.strayCat.id)
check('a pet whose owner was never seen here goes to the main world\'s spawn, alive', !!stray && stray !== 'gone' && !/flatlands/.test(stray), stray)
check('and the log says where, naming no player and no place', /sent a tamed cat to the spawn of lobby; its owner will be told when they next join\./.test(logSince())
  && !/00000000-0000-0000-0000-000000000001|alice|Biscuit| at -?\d+ -?\d+ -?\d+/.test(logSince()), logSince())
check('a named mob with no owner to find stays where it is, safe', (await find(here.named.id)) === 'friends_flatlands', await find(here.named.id))
check('and the log asks an admin to move it', /has a pig that may be someone's, but Waycave can't send it anywhere, so it was left where it is/.test(logSince()), logSince())
check('another plugin\'s NPC stays where it is', (await find(here.npc.id)) === 'friends_flatlands', await find(here.npc.id))
check('and is logged as an NPC, not a mob', /has another plugin's NPC \(villager\)/.test(logSince()), logSince())
check('a Mobbit\'s body goes, back to the Wayhaven', (await find(here.mobbit.id)) === 'gone' && /sent a Mobbit \(bee\) back to its owner's Wayhaven/.test(logSince()), logSince())
check('and the log counts what was cleared', /Flat world friends_flatlands: cleared 2 mobs nobody owns\./.test(logSince()), logSince())
await s.ask(`execute in friends_flatlands run forceload add ${FAR} 0`, 600)
await until(async () => (await find(far.named.id)) === 'friends_flatlands', 20000, 500)
await sleep(3000)
check('as the far chunk loads, its wild mobs are cleared', (await find(far.wild.id)) === 'gone' && (await find(far.wild2.id)) === 'gone')
check('and another plugin\'s mob nobody owns', (await find(far.plugin.id)) === 'gone', await find(far.plugin.id))
const wolf = await find(far.pet.id)
check('and the tamed wolf there is sent out, alive', !!wolf && wolf !== 'gone' && !/flatlands/.test(wolf), wolf)
check('and the named mob stays where it is', (await find(far.named.id)) === 'friends_flatlands', await find(far.named.id))
const someones = [here.alicesCat, here.strayCat, here.named, here.npc, far.pet, far.named]
const lost = []
for (const m of someones) if ((await find(m.id)) === 'gone') lost.push(m.id)
check('nothing that might be someone\'s was deleted', lost.length === 0, lost.join(' '))
for (const m of [here.alicesCat, here.strayCat, far.pet]) await s.ask(`kill ${m.id}`, 200) // tidy, so later counts start clean
await s.ask(`execute in friends_flatlands run forceload remove all`, 400)
await s.ask(`execute in minecraft:overworld run forceload remove all`, 400)

// ---------- Mobbits ----------
console.log('\n# Mobbits never follow anyone into a flat world')
await s.ask('mobbits xp alice 40000', 400)
await s.ask('mobbits give alice bee', 400)
await s.ask('mobbits sidekick alice bee', 600)
await s.ask('mvtp alice w:waycave', 3000); await isIn('alice', 'waycave')
check('control: the sidekick comes out in the cave', await until(async () => await count('@e[type=bee]', 'waycave') === 1, 12000, 500), `${await count('@e[type=bee]', 'waycave')}; ` + s.log.slice(-40).filter(l => /Mobbit|bee|Bee|Waycave|alice/.test(l)).join(' / ').slice(-1500))
const caveGate = Object.values(G).find(g => g.world === 'waycave' && g.dest === 'flatlands')
check('control: the cave has a gate to flatlands', !!caveGate, Object.keys(G).join(' '))
await step(alice, caveGate)
check('the gate takes her to flatlands', await isIn('alice', 'flatlands'))
await sleep(1500)
check('her sidekick is in neither world', await count('@e[type=bee]', 'flatlands') === 0 && await count('@e[type=bee]', 'waycave') === 0,
  `flatlands ${await count('@e[type=bee]', 'flatlands')}, cave ${await count('@e[type=bee]', 'waycave')}`)
check('and she\'s told, kindly, where it is', /Your Mobbits are waiting at home/.test(said(alice)), said(alice))
check('with one message, not two', (said(alice).match(/Mobbits/g) ?? []).length === 1, said(alice))
await sleep(10000)
check('ten seconds later it still hasn\'t come out', await count('@e[type=bee]', 'flatlands') === 0)
const back = (await s.ask('mobbits sidekick alice bee', 3000)).join(' ')
check('making it her sidekick again there doesn\'t bring it out', await count('@e[type=bee]', 'flatlands') === 0, back.slice(-100))
const returnGate = G['return-flatlands']
await step(alice, returnGate)
check('leaving by the Waygate, she\'s back in the cave', await isIn('alice', 'waycave'))
check('and her sidekick is back beside her', await until(async () => await count('@e[type=bee]', 'waycave') === 1, 12000, 500))
alice.chat_log.length = 0
await tp('alice', 'flatlands', fx, fy, fz); await isIn('alice', 'flatlands'); await sleep(2000)
check('a plain teleport into a flat world leaves the sidekick home too', await count('@e[type=bee]', 'flatlands') === 0 && await count('@e[type=bee]', 'waycave') === 0)
check('with the same kind word', /Your Mobbits are waiting at home/.test(said(alice)), said(alice))
await s.ask('mvtp alice w:survival', 3000); await isIn('alice', 'survival')
check('control: in a world that isn\'t flat the sidekick comes out', await until(async () => await count('@e[type=bee]', 'survival') === 1, 12000, 500))
await s.ask('mobbits sidekick alice none', 400)

// ---------- Building ----------
console.log('\n# The ground is the players\' to build on, apart from round the Waygate')
if (NOBLOCKS) console.log('  skipped on this version: bots can\'t break, place or use items on blocks')
else {
  await s.ask('mvtp alice w:flatlands', 3000); await isIn('alice', 'flatlands')
  await s.ask('gamemode creative alice', 300)
  const g = returnGate, [gx, , gz] = frontOf(g, 2).map(Math.floor), gy = g.y - 1
  const [ox, oz] = [g.x + 20, g.z + 20]
  const tryDig = async (x, y, z) => {
    await tp('alice', 'flatlands', x + 0.5, y + 1, z + 0.5); await sleep(2500)
    const block = alice.blockAt(new Vec3(x, y, z))
    try { await Promise.race([alice.dig(block, true), sleep(5000)]) } catch { /* refused */ }
    await sleep(800)
  }
  await tryDig(gx, gy, gz)
  check('the ground right in front of the Waygate can\'t be broken', !(await isBlock('flatlands', gx, gy, gz, 'air')))
  await tryDig(ox, gy, oz)
  check('ground away from the Waygate can be broken', await isBlock('flatlands', ox, gy, oz, 'air'))
  await s.ask('give alice dirt 8', 400); await sleep(500)
  const tryPlace = async (x, y, z) => {
    const [dx, dz] = dir[g.facing]
    await tp('alice', 'flatlands', x + 0.5 + dx * 2, y + 1, z + 0.5 + dz * 2); await sleep(2500)
    const dirt = alice.inventory.items().find(i => i.name === 'dirt')
    if (dirt) await alice.equip(dirt, 'hand')
    try { await Promise.race([alice.placeBlock(alice.blockAt(new Vec3(x, y, z)), new Vec3(0, 1, 0)), sleep(5000)]) } catch { /* refused */ }
    await sleep(800)
  }
  await tryPlace(gx, gy, gz)
  check('nothing can be built right in front of the Waygate', await isBlock('flatlands', gx, gy + 1, gz, 'air'))
  await tryPlace(ox + 3, gy, oz)
  check('away from the Waygate, a block can be placed', await isBlock('flatlands', ox + 3, gy + 1, oz, 'dirt'))
  await s.ask('give alice pig_spawn_egg 2', 400); await sleep(500)
  const useEgg = async (world, x, y, z) => {
    await tp('alice', world, x + 0.5, y + 1, z + 2.5); await sleep(2500)
    alice.chat_log.length = 0
    const egg = alice.inventory.items().find(i => i.name === 'pig_spawn_egg')
    if (egg) await alice.equip(egg, 'hand')
    const block = alice.blockAt(new Vec3(x, y, z))
    let err = ''
    try { await Promise.race([alice.activateBlock(block, new Vec3(0, 1, 0)), sleep(3000)]) } catch (e) { err = e.message /* refused */ }
    await sleep(1500)
    return `egg ${egg ? egg.count : 'none'}, held ${alice.heldItem?.name}, block ${block?.name} at ${x} ${y} ${z}, mode ${alice.game?.gameMode}${err ? ', ' + err : ''}`
  }
  await useEgg('flatlands', ox + 6, gy, oz)
  check('a spawn egg in a flat world makes nothing', await count('@e[type=pig]', 'flatlands') === 0)
  check('and she\'s told why', /Mobs can't come to flat worlds/.test(said(alice)), said(alice))
  await s.ask('mvtp alice w:survival', 3000); await isIn('alice', 'survival'); await s.ask('gamemode creative alice', 300) // GriefPrevention keeps its own spawn rules in creative worlds, so the controls use survival
  await s.ask('give alice pig_spawn_egg 1', 400); await sleep(500) // survival keeps its own inventory
  const how = await useEgg('survival', Math.floor(cx) + 20, Math.floor(cy) - 1, Math.floor(cz) + 20) // away from that world's Waygate, which is protected
  check('control: the same egg works in a world that isn\'t flat', await count('@e[type=pig]', 'survival') === 1, how + '; ' + s.log.slice(-6).join(' / '))
  await s.ask(`execute in survival run kill @e[type=pig,distance=0..]`, 400)
}

// ---------- Ground and structures ----------
console.log('\n# Waycave\'s ground, and no structures in new ground')
const made = (await s.ask('mv create ground_flatlands normal --generator Waycave', 12000)).join(' ')
check('a world can be made with Waycave\'s generator', await until(async () => (await s.ask('mv list', 400)).join(' ').includes('ground_flatlands'), 30000, 1500), made.slice(-200))
await s.ask('execute in ground_flatlands run forceload add 0 0 40 40', 3000)
const layers = []
for (const [x, z] of [[0, 0], [37, 21]]) for (const [y, what] of [[-64, 'bedrock'], [-63, 'dirt'], [-62, 'dirt'], [-61, 'grass_block'], [-60, 'air'], [-50, 'air']]) {
  if (!(await isBlock('ground_flatlands', x, y, z, what))) layers.push(`${x} ${y} ${z} isn't ${what}`)
}
check('its ground is bedrock, two dirt and grass on top, and air above', layers.length === 0, layers.join('; '))
const gr = await rule('ground_flatlands', 'spawn_mobs')
check('a flat world made while the server runs is set up at once', /spawn_mobs is currently set to:? false/.test(gr), gr.slice(-100))
await s.ask('execute in ground_flatlands run forceload remove all', 400)

for (const w of ['villagetown', 'village_flatlands']) await s.ask(`mv create ${w} normal --world-type flat --seed 26`, 12000)
await until(async () => { const l = (await s.ask('mv list', 400)).join(' '); return l.includes('villagetown') && l.includes('village_flatlands') }, 40000, 1500)
const loc = (await s.ask('execute in villagetown run locate structure #minecraft:village', 15000)).join(' ').match(/at \[(-?\d+), [~\d-]+, (-?\d+)\]/)
if (!loc) console.log('  skipped: no village found in the made-up control world, so the structure check has nothing to compare')
else {
  const [vx, vz] = [+loc[1], +loc[2]]
  const built = async world => {
    await s.ask(`gamemode spectator alice`, 300)
    await tp('alice', world, vx, -40, vz); await sleep(9000)
    let n = 0
    for (let x = vx - 40; x <= vx + 40; x += 2) for (let z = vz - 40; z <= vz + 40; z += 2) for (let y = -60; y <= -50; y++) {
      const b = alice.blockAt(new Vec3(x, y, z))
      if (b && !/^(air|cave_air|void_air|grass_block|dirt|bedrock)$/.test(b.name)) n++
    }
    return n
  }
  const town = await built('villagetown')
  check('control: the world that isn\'t flat has a village there', town > 20, `${town} village blocks`)
  const flat = await built('village_flatlands')
  check('the flat world made from the same seed has no village', flat === 0, `${flat} village blocks`)
  check('and the log says structures were kept out', s.log.some(l => /Kept structures out of new ground in flat world village_flatlands/.test(l)))
}

check('no errors from Waycave in the log', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
check('no errors from Mobbits in the log', !s.log.some(l => /Mobbits/.test(l) && /(ERROR|Exception|SEVERE)/.test(l)), s.log.filter(l => /Mobbits/.test(l) && /(ERROR|Exception|SEVERE)/.test(l)).slice(0, 2).join(' | '))
if (process.env.WAYCAVE_TEST_LOG) writeFileSync(process.env.WAYCAVE_TEST_LOG, s.log.join('\n')) // a copy of the server log, for a failed run
alice.end()
await s.stop()

// ---------- A corrupt config.yml ----------
console.log('\n# A config.yml Waycave can\'t use still keeps flat worlds mob-free')
writeFileSync(cfg, readFileSync(cfg, 'utf8').replace(/^(  dead-frame: ).*$/m, '$1not_a_block'))
const bootAt = s.log.length
await s.start(); await sleep(8000)
const boot = s.log.slice(bootAt)
check('Waycave says it is staying off, and that flat worlds still get no mobs', boot.some(l => /config\.yml has a problem, so Waycave is staying off/.test(l) && /Flat worlds still get no mobs at all/.test(l)),
  boot.filter(l => /Waycave/.test(l)).slice(0, 3).join(' | '))
await s.ask('execute in flatlands run forceload add 0 0', 600)
await s.ask('execute in survival run forceload add 0 0', 600)
const broken = await spawn('flatlands 0.5 -60 0.5', 'COW', 'CUSTOM', 'plain')
check('a mob still can\'t be put in a flat world', broken.where === 'gone', broken.where)
const brokenControl = await spawn('survival 0.5 -60 0.5', 'COW', 'CUSTOM', 'plain')
check('control: the same mob can be put in a world that isn\'t flat', brokenControl.where === 'survival', brokenControl.where)
await s.stop()
rmSync(RUN, { recursive: true, force: true })
check('clean-up: the run folder this test made is gone', !existsSync(RUN))
summary()
process.exit()
