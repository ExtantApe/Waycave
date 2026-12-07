// The cave is a harm-free travel realm (D371, D381). Bots on the prepared copy, with the test hook:
//   - a cave world left in survival with hunger and PvP on is set to adventure, hunger off and PvP off at start-up,
//     once, and the console says so,
//   - a player in the cave takes no damage of any kind, even when an admin puts them back in survival, apart from
//     /kill; the void puts them back at the cave's spawn; their hunger doesn't drop,
//   - Multiverse and Waycave keep them in adventure in the cave and in survival out in a survival world, a player who
//     joins inside in survival is switched,
//   - K1031: everyone in the cave plays in adventure with full food, and /gamemode can't change that unless they have
//     waycave.admin.keepmode; on the way out they get back their own game mode (or Multiverse's for that world), food,
//     saturation and health, after a quit and rejoin, a stop and a crash too; an unreadable cave-stays.yml gives back
//     survival, full food and full health,
//   - no hostile mob gets in, from a command or another plugin included, apart from a Mobbit or an NPC,
//   - cave.harm-free: false leaves damage to the world's own rules.
// Each rule has the same thing done outside the cave as its control.
//
// WAYCAVE_TEST_BASE=<base> node test/run.mjs harmfree
// Bots stand still (physics off) on every version, and answer teleports the way a real client does, so damage counts.
// Not covered by bots: real falls, lava and drowning by moving into them (the same damage types are applied with
// /damage), and a real player hitting another (applied as player_attack by that player).
import { copyFileSync, existsSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { Server, freshCopy, installJar, sleep, bot, check, summary, DIR, RUN, HOOK_JAR } from './harness.mjs'

const s = new Server()
const cfg = path.join(DIR, 'plugins/Waycave/config.yml')
const built = (from = 0) => s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000, from)
const HAVEN = /harm-free travel realm \(cave\.harm-free\), so its world is now set to (.*)\./
const join = name => bot(name, { physics: false, answerTeleports: true })
const value = async (cmd, re) => {
  for (let i = 0; i < 3; i++) {
    const m = (await s.ask(cmd, 700)).join('\n').match(re)
    if (m) return m[1]
  }
  return null
}
const health = async who => Number(await value(`data get entity ${who} Health`, /entity data: ([\d.]+)f/))
const food = async who => Number(await value(`data get entity ${who} foodLevel`, /entity data: (\d+)/))
const pos = async who => (await value(`data get entity ${who} Pos`, /entity data: \[(.*)\]/))?.split(', ').map(n => Number.parseFloat(n))
const mode = async (who, m) => (await s.ask(`execute if entity @a[name=${who},gamemode=${m}]`, 400)).some(l => /Test passed/.test(l))
const heal = async who => { await s.ask(`effect clear ${who}`, 200); await s.ask(`effect give ${who} minecraft:instant_health 1 5`, 300); await s.ask(`effect give ${who} minecraft:saturation 1 20`, 600) }
const hurt = async (who, type, by = '') => { await s.ask(`damage ${who} 4 minecraft:${type}${by ? ' by ' + by : ''}`, 900); return health(who) }
const to = async (who, world) => { await s.ask(`mvtp ${who} w:${world}`, 2500); await sleep(1500) }
/** The world a player is in, read from the server: lobby is the main world, so its dimension is the overworld. */
const where = async who => {
  const d = await value(`data get entity ${who} Dimension`, /entity data: "minecraft:([\w-]+)"/)
  return d === 'overworld' ? 'lobby' : d
}
/** Like to, but tries again until the server has the player in that world, for the K1031 checks that count on it. */
const toSure = async (who, world) => {
  for (let i = 0; i < 4; i++) {
    await to(who, world)
    if ((await where(who)) === world) return true
  }
  console.log(`  ${who} didn't reach ${world}: still in ${await where(who)}`)
  return false
}
const saturation = async who => Number(await value(`data get entity ${who} foodSaturationLevel`, /entity data: ([\d.]+)f/))
const keepMode = async (who, on) => s.ask(`lp user ${who} permission ${on ? 'set' : 'unset'} waycave.admin.keepmode${on ? ' true' : ''}`, 1200)
const STAYS = path.join(DIR, 'plugins/Waycave/cave-stays.yml')
/** The UUID an offline-mode server gives a name, as cave-stays.yml lists players by it. */
const offlineUuid = name => {
  const h = createHash('md5').update(`OfflinePlayer:${name}`).digest()
  h[6] = h[6] & 0x0f | 0x30; h[8] = h[8] & 0x3f | 0x80
  const x = h.toString('hex')
  return `${x.slice(0, 8)}-${x.slice(8, 12)}-${x.slice(12, 16)}-${x.slice(16, 20)}-${x.slice(20)}`
}
/** Errors Waycave is meant to log: the unreadable cave-stays.yml checked below. */
const unexpectedErrors = () => s.errors().filter(l => !/cave-stays/.test(l))

console.log('\n# Start-up: a cave world left in survival is made harm-free')
freshCopy()
writeFileSync(path.join(DIR, 'server.properties'), readFileSync(path.join(DIR, 'server.properties'), 'utf8') + 'allow-flight=true\n')
installJar()
copyFileSync(HOOK_JAR, path.join(DIR, 'plugins', 'DenyHook.jar'))
await s.start(); await built()
for (const [key, v] of [['gamemode', 'survival'], ['hunger', 'true'], ['pvp', 'true']]) await s.ask(`mv modify waycave set ${key} ${v}`, 800)
const before = (await s.ask('mv info waycave', 1200)).join(' ')
check('control: the cave world is now survival with hunger and PvP on', /survival/i.test(before), before.slice(0, 200))
await s.stop(); await sleep(1500)
let mark = s.log.length
await s.start(); await sleep(8000)
const said = s.log.slice(mark).map(l => l.match(HAVEN)?.[1]).find(Boolean)
check('at start-up the cave world is set to adventure, hunger off and PvP off, and the console says so',
  said === 'adventure mode, hunger off, PvP off', said ?? 'no line')
await s.stop(); await sleep(1500)
mark = s.log.length
await s.start(); await sleep(8000)
check('after a restart there is nothing left to change, so nothing is said', !s.log.slice(mark).some(l => HAVEN.test(l)))

console.log('\n# Game modes on the way in and out')
const v = await join('Visitor'); let o = await join('Other')
await s.ask('hookforcerespawn on', 300)
await to('Visitor', 'meadow')
check('control: in a survival world the player is in survival', await mode('Visitor', 'survival'))
await to('Visitor', 'waycave'); await to('Other', 'waycave')
check('in the cave the player is in adventure', await mode('Visitor', 'adventure'))
const spawn = await pos('Visitor')
await to('Visitor', 'meadow')
check('back out in a survival world the player is in survival again', await mode('Visitor', 'survival'))
await to('Visitor', 'waycave')
await keepMode('Visitor', true); await s.ask('gamemode survival Visitor', 400); await keepMode('Visitor', false)
check('control: the player is in survival in the cave before they quit', await mode('Visitor', 'survival'))
v.end(); await sleep(2500)
let v2 = await join('Visitor'); await sleep(2000)
check('a player who joins inside the cave in survival is switched to adventure', await mode('Visitor', 'adventure'))

console.log('\n# Adventure in the cave, and everything given back on the way out (K1031)')
await s.ask('gamemode creative Visitor', 600)
check('/gamemode can\'t take a player out of adventure in the cave', await mode('Visitor', 'adventure'))
await toSure('Visitor', 'lobby')
await s.ask('gamemode creative Visitor', 600)
check('control: outside the cave /gamemode works', await mode('Visitor', 'creative'))
await toSure('Visitor', 'waycave')
check('a player who comes in creative plays in adventure in the cave', await mode('Visitor', 'adventure'))
await toSure('Visitor', 'meadow')
check('on the way out Multiverse\'s mode for a world it enforces wins: survival in meadow', await mode('Visitor', 'survival'))
await s.ask('lp user Visitor permission set mv.bypass.gamemode.meadow true', 1200)
await s.ask('gamemode creative Visitor', 600)
check('control: with Multiverse\'s bypass the player is in creative in meadow', await mode('Visitor', 'creative'))
await toSure('Visitor', 'waycave')
check('they still play in adventure in the cave', await mode('Visitor', 'adventure'))
await toSure('Visitor', 'meadow')
check('where Multiverse leaves them alone they get their own creative back', await mode('Visitor', 'creative'))
await s.ask('lp user Visitor permission unset mv.bypass.gamemode.meadow', 1200)
await s.ask('gamemode survival Visitor', 400)

await keepMode('Visitor', true)
await s.ask('gamemode creative Visitor', 600)
await toSure('Visitor', 'waycave')
check('with waycave.admin.keepmode a creative player stays in creative in the cave', await mode('Visitor', 'creative'))
await s.ask('gamemode spectator Visitor', 600)
check('and can change mode there', await mode('Visitor', 'spectator'))
await toSure('Visitor', 'lobby'); await keepMode('Visitor', false); await s.ask('gamemode survival Visitor', 400)

/** Leaves the player hungry and hurt outside the cave, and returns what they have. */
// Food is taken to 16 or less: at 18 and over a player heals by themselves, which would change health and saturation
// between the snapshot and the check. Heal's saturation boost has to be used up first, which takes a few seconds.
// A death resets food and health, so the snapshot would say nothing: the set-up fails as its own check if the player
// dies, if a hostile mob is near them, or if their food won't come down (K1031: a slime in the lobby once did all three).
const HOSTILE = /^(slime|magma_cube|zombie|zombie_villager|husk|drowned|skeleton|stray|bogged|parched|wither_skeleton|creeper|spider|cave_spider|witch|enderman|endermite|silverfish|phantom|pillager|vindicator|evoker|illusioner|ravager|vex|blaze|ghast|guardian|elder_guardian|hoglin|zoglin|piglin_brute|breeze|creaking|warden|wither|ender_dragon|zombie_horse|camel_husk)$/
// Entity data has no id, so each entity is known by the name the server gives it: a mob without a custom name, as a
// natural spawn is, goes by its type's name ("Magma Cube" is magma_cube).
const nearby = async who => (await s.ask(`execute at ${who} as @e[type=!minecraft:player,distance=..32] run data get entity @s UUID`, 700))
  .map(l => l.replace(/^System chat: /, '').match(/^(.+?) has the following entity data/)?.[1]?.toLowerCase().replaceAll(' ', '_')).filter(Boolean)
const deaths = async who => {
  await s.ask('scoreboard objectives add k1031_deaths deathCount', 200)
  return Number((await s.ask(`scoreboard players get ${who} k1031_deaths`, 400)).join(' ').match(/has (\d+) \[/)?.[1] ?? 0)
}
let wornDowns = 0
async function wornDown(who, damage = 5) {
  const n = ++wornDowns, world = await where(who), died = await deaths(who)
  const hostile = (await nearby(who)).filter(t => HOSTILE.test(t))
  await heal(who); await sleep(800)
  for (let i = 0; i < 20 && (await food(who)) > 16; i++) { await s.ask(`effect give ${who} minecraft:hunger 2 255`, 1300) }
  await s.ask(`effect clear ${who}`, 300)
  const fedTo = await food(who)
  await s.ask(`damage ${who} ${damage} minecraft:generic`, 900)
  const got = { food: await food(who), saturation: await saturation(who), health: await health(who) }
  const diedNow = (await deaths(who)) - died
  const problems = [hostile.length && `hostile mobs within 32 blocks: ${hostile.join(', ')}`, diedNow && `${who} died ${diedNow} time(s)`,
    fedTo > 16 && `food stayed at ${fedTo}`].filter(Boolean)
  check(`set-up ${n}: ${who} is worn down in ${world} with no hostile mob near, no death and food 16 or less, so the checks after it count`,
    problems.length === 0, problems.join('; '))
  return got
}
const same = (a, b) => a && b && a.food === b.food && Math.abs(a.saturation - b.saturation) < 0.01 && Math.abs(a.health - b.health) < 0.01
const stats = async who => ({ food: await food(who), saturation: await saturation(who), health: await health(who) })
const show = x => x ? `food ${x.food}, saturation ${x.saturation}, health ${x.health}` : 'none'

let had = await wornDown('Visitor')
check('control: the player is hungry and hurt outside the cave', had.food < 20 && had.health < 20, show(had))
await toSure('Visitor', 'waycave')
let inside = await stats('Visitor')
check('in the cave their food is full', inside.food === 20, show(inside))
await hurt('Visitor', 'generic')
await toSure('Visitor', 'lobby')
let got = await stats('Visitor')
check('back out they get their own food, saturation and health, in the same inventory group', same(got, had), `${show(got)}, had ${show(had)}`)
check('and their own survival', await mode('Visitor', 'survival'))
// Into a world in another Multiverse-Inventories group, whose own profile has what they had when they last left it.
await toSure('Visitor', 'meadow')
had = await wornDown('Visitor')
await toSure('Visitor', 'lobby')
const lobbyHad = await wornDown('Visitor', 8)
check('control: the lobby group has different stats from the meadow group', !same(lobbyHad, had), `${show(lobbyHad)} vs ${show(had)}`)
await toSure('Visitor', 'waycave'); await toSure('Visitor', 'meadow')
got = await stats('Visitor')
check('into another inventory group they have what they had there, not the lobby group\'s', same(got, had), `${show(got)}, had ${show(had)} in meadow`)
await toSure('Visitor', 'lobby')

console.log('\n# A quit, a stop and a crash in the cave (K1031)')
had = await wornDown('Visitor')
await toSure('Visitor', 'waycave')
v2.end(); await sleep(2500)
v2 = await join('Visitor'); await sleep(2000)
check('control: after a quit and rejoin they are back in the cave in adventure', await mode('Visitor', 'adventure'))
await toSure('Visitor', 'lobby')
got = await stats('Visitor')
check('after a quit and rejoin in the cave, leaving gives back what they had', same(got, had) && await mode('Visitor', 'survival'), `${show(got)}, had ${show(had)}`)
// Other is still in the cave, so only Visitor's entry should be gone.
check('and their entry is removed from cave-stays.yml', !readFileSync(STAYS, 'utf8').includes(offlineUuid('Visitor')), readFileSync(STAYS, 'utf8').slice(-200))
check('control: a player still in the cave keeps theirs', readFileSync(STAYS, 'utf8').includes(offlineUuid('Other')))

had = await wornDown('Visitor')
await toSure('Visitor', 'waycave')
const saved = readFileSync(STAYS, 'utf8')
check('cave-stays.yml has what they had, written as they came in', new RegExp(`food: ${had.food}\\b`).test(saved) && /mode: SURVIVAL/.test(saved), saved.slice(-240))
v2.end(); await sleep(1500)
await s.stop(); await sleep(1500)
await s.start(); await sleep(5000)
v2 = await join('Visitor'); await sleep(2000)
await toSure('Visitor', 'lobby')
got = await stats('Visitor')
check('after a server stop, leaving the cave gives back what they had', same(got, had) && await mode('Visitor', 'survival'), `${show(got)}, had ${show(had)}`)

had = await wornDown('Visitor')
await toSure('Visitor', 'waycave'); await sleep(500)
const beforeCrash = readFileSync(STAYS, 'utf8')
check('control: cave-stays.yml has their entry before the crash', beforeCrash.includes(`${offlineUuid('Visitor')}:\n    mode: SURVIVAL\n    food: ${had.food}\n`), beforeCrash.slice(-240))
await s.kill9(); v2.end(); await sleep(2500)
await s.start(); await sleep(5000)
v2 = await join('Visitor'); await sleep(2500)
// A crash can lose where the player was, so they may come back outside; either way they get what they had.
const backInside = (await where('Visitor')) === 'waycave'
console.log(`  after the crash Visitor came back ${backInside ? 'in the cave' : 'outside'}, food ${await food('Visitor')}`)
if (backInside) await toSure('Visitor', 'lobby')
got = await stats('Visitor')
check('after a crash, they get back what they had', same(got, had) && await mode('Visitor', 'survival'), `${show(got)}, had ${show(had)}, came back ${backInside ? 'in the cave' : 'outside'}`)

had = await wornDown('Visitor')
await toSure('Visitor', 'waycave')
v2.end(); await sleep(1500)
await s.stop(); await sleep(1500)
writeFileSync(STAYS, 'players: [this is : not yaml\n  {')
mark = s.log.length
await s.start(); await sleep(5000)
check('an unreadable cave-stays.yml is reported', s.log.slice(mark).some(l => /cave-stays\.yml can't be read, so it was moved to cave-stays\.broken-/.test(l)))
check('and kept for an admin', readdirSync(path.dirname(STAYS)).some(f => /^cave-stays\.broken-.*\.yml$/.test(f)))
v2 = await join('Visitor'); await sleep(2000)
await toSure('Visitor', 'lobby')
got = await stats('Visitor')
check('control: what they had was less than full', had.food < 20 && had.health < 20, show(had))
check('with what they had lost, they get survival, full food and full health', got.food === 20 && got.health === 20 && await mode('Visitor', 'survival'), show(got))
await toSure('Visitor', 'waycave')
// The restarts above disconnected Other and reset the hook, so both come back for the sections below.
o.end(); o = await join('Other'); await s.ask('hookforcerespawn on', 300); await to('Other', 'waycave')

console.log('\n# No harm in the cave')
// These checks need survival and spectator in the cave, which only waycave.admin.keepmode allows now (K1031).
await keepMode('Visitor', true)
await s.ask('gamemode survival Visitor', 400); await heal('Visitor')
check('control: the player is in survival for these checks, so the game mode alone protects nothing', await mode('Visitor', 'survival'))
const full = await health('Visitor')
for (const type of ['generic', 'fall', 'lava', 'in_fire', 'drown', 'magic', 'mob_attack', 'explosion']) {
  const left = await hurt('Visitor', type)
  check(`no ${type} damage in the cave`, left === full, `${left} of ${full}`)
}
const hit = await hurt('Visitor', 'player_attack', 'Other')
check('no damage from another player in the cave', hit === full, `${hit} of ${full}`)
await s.ask(`effect give Visitor minecraft:hunger 4 255`, 200); await sleep(4500)
const fed = await food('Visitor')
check('hunger doesn\'t drop in the cave, even with the hunger effect', fed === 20, `food ${fed}`)
await s.ask(`execute in waycave run tp Visitor ${spawn[0] + 20} ${spawn[1] + 30} ${spawn[2]}`, 1500)
const afterVoid = await hurt('Visitor', 'out_of_world'); await sleep(1500)
const back = await pos('Visitor')
const dist = back ? Math.hypot(back[0] - spawn[0], back[1] - spawn[1], back[2] - spawn[2]) : 999
check('void damage does nothing and puts the player back at the cave\'s spawn', afterVoid === full && dist < 3, `${afterVoid} of ${full}, ${dist.toFixed(1)} from spawn`)

console.log('\n# Controls outside the cave')
await to('Visitor', 'meadow'); await to('Other', 'meadow'); await heal('Visitor')
const outFull = await health('Visitor')
const outside = await hurt('Visitor', 'generic')
check('control: the same damage does hurt outside the cave', outside < outFull, `${outside} of ${outFull}`)
// heal() leaves the bot well fed, so it heals a point every half second: read health just before and just after the hit.
await sleep(1000) // past the half second after a hit in which a smaller hit does nothing
const beforeHit = await health('Visitor')
await s.ask('damage Visitor 4 minecraft:player_attack by Other', 100)
const outHit = await health('Visitor')
check('control: another player\'s hit does hurt outside the cave', outHit < beforeHit, `${outHit} after ${beforeHit}`)
await heal('Visitor'); await s.ask(`effect give Visitor minecraft:hunger 4 255`, 200); await sleep(4500)
const hungry = await food('Visitor')
check('control: hunger drops outside the cave', hungry < 20, `food ${hungry}`)
await heal('Visitor')

console.log('\n# Hostile mobs')
await to('Visitor', 'waycave'); await s.ask('gamemode spectator Visitor', 300)
// Waits for the hook's own answer, up to 5 seconds: on a slow tick a fixed wait read an earlier command's line and
// left this answer for the next call, which then judged the wrong mob (seen once on 26.3).
const hook = async cmd => {
  const from = s.log.length
  s.send(cmd)
  await s.waitFor(/HOOK (spawned|refused|find) /, 5000, from).catch(() => {})
  return s.log.slice(from).join('\n')
}
const find = async id => (await hook(`hookfind ${id}`)).match(/HOOK find \S+ (\S+)/)?.[1]
const CAVE = `waycave ${spawn[0]} ${spawn[1]} ${spawn[2] - 4}`
async function spawnMob(where, type, reason, flag) {
  const said = await hook(`hookspawn ${where} ${type} ${reason} ${flag}`)
  const got = said.match(/HOOK spawned ([0-9a-f-]{36}) valid (true|false)/)
  // The server refused the spawn outright: nothing appeared. The reason is kept in the detail.
  const refused = said.match(/HOOK refused (.*)/)?.[1]
  if (refused) return { id: null, valid: false, where: 'gone', refused }
  if (!got) return { id: null, valid: null, where: `error: ${said.replace(/\s+/g, ' ').slice(-300)}` }
  await sleep(300)
  return { id: got[1], valid: got[2] === 'true', where: await find(got[1]) }
}
await to('Other', 'meadow')
const m = await pos('Other')
const MEADOW = `meadow ${m[0]} ${m[1]} ${m[2]}`
await s.ask(`execute in meadow run forceload add ${Math.floor(m[0])} ${Math.floor(m[2])}`, 600)
await s.ask(`execute in waycave run forceload add ${Math.floor(spawn[0])} ${Math.floor(spawn[2])}`, 600)
const control = await spawnMob(MEADOW, 'ZOMBIE', 'COMMAND', 'plain')
check('control: outside the cave a zombie from a command appears', control.where === 'meadow', control.where)
for (const [what, type, reason, flag] of [
  ['a zombie from a command', 'ZOMBIE', 'COMMAND', 'plain'], ['a skeleton another plugin spawns', 'SKELETON', 'CUSTOM', 'plain'],
  ['another plugin\'s marked zombie', 'ZOMBIE', 'CUSTOM', 'plugin'], ['a named creeper', 'CREEPER', 'SPAWNER_EGG', 'named'],
  ['a zombie spawned a way Waycave doesn\'t know', 'ZOMBIE', 'DEFAULT', 'plain']]) {
  const mob = await spawnMob(CAVE, type, reason, flag)
  check(`in the cave ${what} never appears`, mob.valid === false && mob.where === 'gone', `valid at spawn ${mob.valid}, ${mob.where}${mob.refused ? ', refused: ' + mob.refused : ''}`)
}
// The cave's world is peaceful, and peaceful removes a zombie a tick after it appears, whoever let it in. So the blocked
// spawns above are judged by whether the server spawned them at all, and the hostile mobs that should get in are
// shulkers, which are hostile but stay in a peaceful world.
for (const [what, type, reason, flag] of [
  ['a Mobbit', 'SHULKER', 'CUSTOM', 'mobbit'], ['an NPC (Citizens)', 'SHULKER', 'CUSTOM', 'npc'],
  ['a peaceful mob another plugin spawns', 'FOX', 'CUSTOM', 'plugin']]) {
  const mob = await spawnMob(CAVE, type, reason, flag)
  check(`in the cave ${what} is let in`, mob.valid === true && mob.where === 'waycave', `valid at spawn ${mob.valid}, ${mob.where}${mob.refused ? ', refused: ' + mob.refused : ''}`)
}
const summoned = (await s.ask(`execute in waycave run summon minecraft:zombie ${CAVE.split(' ').slice(1).join(' ')}`, 800)).join(' ')
check('an admin\'s /summon of a zombie in the cave is stopped too', !/Summoned new/.test(summoned), summoned.slice(0, 160))
for (const [what, type, flag, comes] of [
  ['another plugin\'s zombie', 'ZOMBIE', 'plugin', false], ['a plain zombie', 'ZOMBIE', 'plain', false],
  ['a Mobbit', 'SHULKER', 'mobbit', true], ['an NPC (Citizens)', 'SHULKER', 'npc', true]]) {
  const mob = await spawnMob(MEADOW, type, 'CUSTOM', flag)
  await s.ask(`execute in waycave run tp ${mob.id} ${CAVE.split(' ').slice(1).join(' ')}`, 900)
  const where = await find(mob.id)
  if (comes) check(`${what} sent into the cave arrives`, where === 'waycave', where)
  else check(`${what} sent into the cave stays where it was, alive`, where === 'meadow', where)
}

console.log('\n# /kill still works')
await s.ask('gamemode adventure Visitor', 300)
mark = s.log.length
await s.ask('kill Visitor', 1500)
check('/kill still works in the cave', s.log.slice(mark).some(l => /Visitor was killed|Killed Visitor|Visitor died/.test(l)))
await sleep(2000)
check('no errors from Waycave in the log', unexpectedErrors().length === 0, unexpectedErrors().slice(0, 3).join(' | '))
v2.end(); o.end(); await sleep(1000)
await s.stop(); await sleep(1500)

console.log('\n# cave.harm-free: false')
writeFileSync(cfg, readFileSync(cfg, 'utf8').replace(/^  harm-free: true/m, '  harm-free: false'))
check('control: the config now says harm-free: false', /^  harm-free: false/m.test(readFileSync(cfg, 'utf8')))
await s.start(); await sleep(8000)
const off = await join('Visitor'); await sleep(1500)
await to('Visitor', 'waycave'); await s.ask('gamemode survival Visitor', 400); await heal('Visitor')
const offFull = await health('Visitor')
const offHurt = await hurt('Visitor', 'generic')
check('with harm-free off, damage in the cave follows the world\'s own rules', offHurt < offFull, `${offHurt} of ${offFull}`)
check('no errors from Waycave in the log (off)', unexpectedErrors().length === 0, unexpectedErrors().slice(0, 3).join(' | '))
off.end(); await sleep(1000)
await s.stop(); await sleep(1500)

// A config.yml that can't be used keeps Waycave off, but the cave's world stays set up as a harm-free realm, so the
// cave's guards must stay on and fail closed: no harm and no hostile mobs at all, Mobbits' included. The file still
// says harm-free: false from the section above, so passing here also shows a broken file can't turn the guards off.
console.log('\n# A broken config.yml keeps the cave safe')
writeFileSync(cfg, readFileSync(cfg, 'utf8').replace(/^  gentle-hearts: \d+/m, '  gentle-hearts: 0'))
check('control: the config now has a value Waycave refuses', /^  gentle-hearts: 0/m.test(readFileSync(cfg, 'utf8')))
mark = s.log.length
await s.start(); await sleep(8000)
check('the log says Waycave is off but still keeping the cave safe',
  s.log.slice(mark).some(l => /config\.yml has a problem, so Waycave is staying off\. The cave \(world "waycave"\) is still kept safe/.test(l)))
const bv = await join('Visitor'); await sleep(1500)
await to('Visitor', 'meadow'); await s.ask('gamemode survival Visitor', 400); await heal('Visitor')
const bOutFull = await health('Visitor')
const bOutside = await hurt('Visitor', 'generic')
check('control (broken config): damage does hurt outside the cave', bOutside < bOutFull, `${bOutside} of ${bOutFull}`)
await to('Visitor', 'waycave'); await s.ask('gamemode survival Visitor', 400); await heal('Visitor')
const bFull = await health('Visitor')
for (const type of ['generic', 'fall', 'lava']) {
  const left = await hurt('Visitor', type)
  check(`broken config: no ${type} damage in the cave`, left === bFull, `${left} of ${bFull}`)
}
await s.ask(`effect give Visitor minecraft:hunger 4 255`, 200); await sleep(4500)
const bFed = await food('Visitor')
check('broken config: hunger doesn\'t drop in the cave', bFed === 20, `food ${bFed}`)
await s.ask('gamemode spectator Visitor', 300)
const bControl = await spawnMob(MEADOW, 'ZOMBIE', 'COMMAND', 'plain')
check('control (broken config): outside the cave a zombie from a command appears', bControl.where === 'meadow', bControl.where)
const bZombie = await spawnMob(CAVE, 'ZOMBIE', 'COMMAND', 'plain')
check('broken config: a zombie from a command never appears in the cave', bZombie.valid === false && bZombie.where === 'gone', `valid at spawn ${bZombie.valid}, ${bZombie.where}${bZombie.refused ? ', refused: ' + bZombie.refused : ''}`)
const bMobbit = await spawnMob(CAVE, 'SHULKER', 'CUSTOM', 'mobbit')
check('broken config: even a Mobbit is kept out, since whose mobs are chosen can\'t be read', bMobbit.valid === false && bMobbit.where === 'gone', `valid at spawn ${bMobbit.valid}, ${bMobbit.where}${bMobbit.refused ? ', refused: ' + bMobbit.refused : ''}`)
const bSent = await spawnMob(MEADOW, 'ZOMBIE', 'CUSTOM', 'plain')
await s.ask(`execute in waycave run tp ${bSent.id} ${CAVE.split(' ').slice(1).join(' ')}`, 900)
const bSentWhere = await find(bSent.id)
check('broken config: a zombie sent into the cave stays where it was', bSentWhere === 'meadow', bSentWhere)
const unexpected = s.log.slice(mark).filter(l => /Waycave/.test(l) && /(ERROR|Exception|SEVERE)/.test(l) && !/config\.yml has a problem|gentle-hearts|IllegalArgumentException/.test(l))
check('no other errors from Waycave in the log (broken config)', unexpected.length === 0, unexpected.slice(0, 3).join(' | '))
bv.end(); await sleep(1000)
await s.stop()
rmSync(RUN, { recursive: true, force: true })
check('clean-up: the run folder this test made is gone', !existsSync(RUN))
summary()
process.exit()
