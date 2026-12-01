// The cave preview next to Multiverse-Core and Multiverse-Inventories set up the way a live server is: made-up worlds
// in two inventory groups, every share on, Multiverse importing other plugins' worlds and enforcing gamemodes. Checks
// that nothing a player carries (inventory, ender chest, experience, effects) crosses between groups by way of the
// preview worlds, what gamemode a visitor gets there, what Multiverse does with the preview worlds after a restart, and
// that the test flags count only on a server marked as throwaway. One small made-up server on 127.0.0.1.
//
// WAYCAVE_MV_VERSION is 26.1.2 (default), 26.2 or 26.3. WAYCAVE_TEST_PORT picks the port (default 25652).
// ./gradlew shadowJar, then:
// WAYCAVE_TEST_JARS=<folder> WAYCAVE_TEST_EULA=accept WAYCAVE_TEST_JAVA=<java 25> node test/preview-multiverse.mjs
import { JAR, freshServer, pluginJar, Server, bot, sleep, check, summary, BASE } from './return-harness.mjs'
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import path from 'node:path'

const V = process.env.WAYCAVE_MV_VERSION ?? '26.1.2'
if (!['26.1.2', '26.2', '26.3'].includes(V)) throw new Error('WAYCAVE_MV_VERSION must be 26.1.2, 26.2 or 26.3')
const PORT = Number(process.env.WAYCAVE_TEST_PORT ?? 25652), PHYS = V !== '26.3'
const SHARES = ['inventory', 'armor', 'off_hand', 'ender_chest', 'hunger', 'exp', 'health', 'potions']
const group = (name, worlds) => `  ${name}:\n    worlds:\n${worlds.map(w => `    - ${w}\n`).join('')}    shares:\n${SHARES.map(s => `    - ${s}\n`).join('')}`
const CAVE = 'waycave_preview', MEADOW = 'waycave_preview_meadow', MEADOW_Y = 65

console.log(`Cave preview with Multiverse on Paper ${V}, port ${PORT}; server in ${BASE}`)
const folder = freshServer('preview-mv', { version: V, port: PORT, plugins: [JAR, pluginJar('multiverse-core'), pluginJar('multiverse-inventories')] })
mkdirSync(path.join(folder, 'plugins/Multiverse-Inventories'), { recursive: true })
writeFileSync(path.join(folder, 'plugins/Multiverse-Inventories/groups.yml'), 'groups:\n' + group('groupa', ['world', 'worlda']) + group('groupb', ['worldb']))
const MARKER = path.join(folder, 'waycave-throwaway-server')
writeFileSync(MARKER, 'A throwaway test server: the cave preview test flags may run here.\n')
// Visitor is a preview admin, through the test flag. Guest is an ordinary player.
const FLAGS = ['-Dwaycave.preview.autostart=true', '-Dwaycave.preview.admins=Visitor']
const worldsYml = path.join(folder, 'plugins/Multiverse-Core/worlds.yml')
const mvKnows = () => { const t = existsSync(worldsYml) ? readFileSync(worldsYml, 'utf8') : ''; return [CAVE, MEADOW].filter(w => t.includes(w + ':')) }

let s = new Server(folder, V, PORT, FLAGS)
await s.start()
for (const w of ['worlda', 'worldb']) console.log('  mv create: ' + (await s.ask(`mv create ${w} normal --world-type flat`, 12000)).join(' ').slice(0, 80))
await s.ask('lp group default permission set multiverse.access.* true', 400)
await s.waitFor(/Cave preview built/, 300000)

const yes = async cmd => /Test passed/.test((await s.ask(cmd, 500)).join(' '))
const has = (who, id) => yes(`execute if entity @a[name=${who},nbt={Inventory:[{id:"minecraft:${id}"}]}]`)
const ender = (who, id) => yes(`execute if entity @a[name=${who},nbt={EnderItems:[{id:"minecraft:${id}"}]}]`)
const levels = async who => Number(((await s.ask(`xp query ${who} levels`, 500)).join(' ').match(/has (\d+) experience levels/) ?? [])[1] ?? -1)
const mode = async who => { for (const m of ['survival', 'creative', 'adventure', 'spectator']) if (await yes(`execute if entity @a[name=${who},gamemode=${m}]`)) return m; return '?' }
// The server's first world reads as overworld.
const where = async who => ((await s.ask(`data get entity ${who} Dimension`, 500)).join(' ').match(/"minecraft:([a-z0-9_]+)"/) ?? [])[1]
const go = async (w, who = 'Guest') => { s.send(`mvtp ${who} ${w}`); await sleep(2500); return where(who) }
// An ordinary player can only be put in the preview by something else, such as another plugin's teleport.
const toMeadow = async (who = 'Guest') => { s.send(`execute in ${MEADOW} run tp ${who} 0.5 ${MEADOW_Y} 5.5`); await sleep(2500); return where(who) }
const carry = async who => ({ diamond: await has(who, 'diamond'), gold: await has(who, 'gold_ingot'), emerald: await ender(who, 'emerald'),
  goldBlock: await ender(who, 'gold_block'), levels: await levels(who), speed: await yes(`execute if entity @a[name=${who},nbt={active_effects:[{id:"minecraft:speed"}]}]`) })
const restart = async () => {
  await s.stop()
  s = new Server(folder, V, PORT, FLAGS)
  const from = s.log.length
  await s.start()
  await s.waitFor(/Cave preview: (reopened|.*stays closed)/, 120000).catch(() => {})
  await sleep(1500)
  return s.since(from).filter(l => /Cave preview/.test(l)).map(l => l.replace(/^\[[\d:]+ \w+\]: /, ''))
}

console.log('\n# Flags and gamemodes')
let admin = await bot('Visitor', { port: PORT, physics: PHYS })
await sleep(3000)
check('on a throwaway server, autostart takes the preview admin in', (await where('Visitor')) === CAVE)
check('the preview admin keeps their own gamemode in the preview', (await mode('Visitor')) === 'survival')
await go('world', 'Visitor') // leaves outside, so the later rejoin tests where the flags would send them
admin.quit(); await sleep(1000)

let guest = await bot('Guest', { port: PORT, physics: PHYS })
await sleep(3000)
{ const at = await where('Guest'); check('autostart leaves an ordinary player where they joined', at === 'overworld', at) }
await s.ask('mv modify worlda set gamemode creative', 600)
check('mvtp to group A works', (await go('worlda')) === 'worlda')
for (const c of ['give Guest diamond 5', 'item replace entity Guest enderchest.0 with emerald 3', 'xp set Guest 7 levels', 'effect give Guest speed 600']) s.send(c)
await sleep(800)
const kitA = await carry('Guest'), modeA = await mode('Guest')
check('kit given in group A, in creative', kitA.diamond && kitA.emerald && kitA.levels === 7 && kitA.speed && modeA === 'creative', JSON.stringify(kitA) + ' ' + modeA)

console.log('\n# Into the preview from group A, then on to group B')
check('the guest is put in the preview', (await toMeadow()) === MEADOW)
const inPreview = await carry('Guest'), modePreview = await mode('Guest')
check('nothing from group A comes into the preview', !inPreview.diamond && !inPreview.emerald && inPreview.levels !== 7 && !inPreview.speed, JSON.stringify(inPreview))
check('a visitor from a creative group is in adventure mode in the preview', modePreview === 'adventure', modePreview)
for (const c of ['give Guest gold_ingot 2', 'item replace entity Guest enderchest.1 with gold_block 1', 'xp set Guest 30 levels']) s.send(c)
await sleep(800)
check('mvtp from the preview to group B works', (await go('worldb')) === 'worldb')
const inB = await carry('Guest')
check('nothing from group A or the preview reaches group B', !inB.diamond && !inB.gold && !inB.emerald && !inB.goldBlock && inB.levels !== 7 && inB.levels !== 30 && !inB.speed, JSON.stringify(inB))
check('group B gives its own gamemode, survival', (await mode('Guest')) === 'survival')
await go('worlda')
const backA = await carry('Guest')
check('group A has its kit back and nothing from the preview', backA.diamond && backA.emerald && backA.levels === 7 && !backA.gold && !backA.goldBlock, JSON.stringify(backA))
check('group A gives creative back', (await mode('Guest')) === 'creative')

console.log('\n# A restart with the guest inside the preview')
await toMeadow()
guest.quit(); await sleep(1500)
let lines = await restart()
check('Multiverse doesn\'t take the preview worlds into worlds.yml', mvKnows().length === 0, mvKnows().join(', '))
check('after a restart the saved preview reopens', lines.some(l => /reopened the saved build/.test(l)), lines.join(' | ').slice(0, 300))
guest = await bot('Guest', { port: PORT, physics: PHYS })
await sleep(3000)
const after = await carry('Guest')
check('the guest is back at the meadow start, in adventure mode', (await where('Guest')) === MEADOW && (await mode('Guest')) === 'adventure')
check('after a restart nothing from group A is carried in the preview', !after.diamond && !after.emerald && after.levels !== 7, JSON.stringify(after))
check('nothing reaches group B after the restart either', (await go('worldb')) === 'worldb' && !Object.values(await carry('Guest')).some(v => v === true || v === 7 || v === 30))
await toMeadow() // leaves inside the preview again, for the last restart
guest.quit(); await sleep(1000)

console.log('\n# The same flags without the throwaway marker')
rmSync(MARKER)
lines = await restart()
check('without the marker the log says the test flags are ignored', lines.some(l => /ignoring the test flags/.test(l)), lines.join(' | ').slice(0, 300))
admin = await bot('Visitor', { port: PORT, physics: PHYS })
await sleep(3000)
{ const at = await where('Visitor'); check('without the marker autostart moves nobody', at === 'overworld', at) }
admin.chat('/cavepreview tp'); await sleep(2000)
{ const at = await where('Visitor'); check('without the marker the named admin gets no preview permission', at === 'overworld', at) }
admin.quit(); await sleep(1000)

console.log('\n# Multiverse told to load the preview worlds itself')
for (const w of [CAVE, MEADOW]) console.log('  mv import: ' + (await s.ask(`mv import ${w} normal`, 4000)).join(' ').slice(0, 100))
await s.stop()
check('mv import puts the preview worlds in worlds.yml', mvKnows().length === 2, mvKnows().join(', '))
writeFileSync(MARKER, 'A throwaway test server: the cave preview test flags may run here.\n')
lines = await restart()
check('a preview world Multiverse loaded keeps the preview closed, with the fix in the log', lines.some(l => /stays closed/.test(l) && /mv remove/.test(l)), lines.join(' | ').slice(0, 300))
guest = await bot('Guest', { port: PORT, physics: PHYS })
await sleep(3000)
{ const at = await where('Guest'); check('someone who left inside the preview is moved out of the closed one', at === 'overworld', at) }
admin = await bot('Visitor', { port: PORT, physics: PHYS })
await sleep(3000)
{ const at = await where('Visitor'); check('autostart moves nobody into a closed preview', at === 'overworld', at) }
guest.quit(); admin.quit(); await sleep(1000)

const errs = s.errors()
check('no Waycave errors in the log', errs.length === 0, errs.slice(0, 3).join(' | '))
await s.stop()
summary(); process.exit(process.exitCode ?? 0)
