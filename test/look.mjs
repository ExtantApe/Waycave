// /gate look (K975), on a throwaway server on 127.0.0.1 with made-up worlds:
//   - waycave.admin alone can't run it, nor can waycave.admin.rebuild; waycave.admin.look can, and /waycave is the same command,
//   - list shows the shipped looks and a server's own look from the palettes folder, with the file each came from,
//   - a look naming a block that isn't on the safe list is refused with its file and the block, and can't be used,
//   - a new file is picked up by reload with no restart and no new jar,
//   - before the cave's first rebuild, changing the look is refused and nothing changes,
//   - an unknown look and a refused look are refused,
//   - after a rebuild, the look changes to the server's own look, and status says so.
// Needs WAYCAVE_TEST_BASE (made by test/prepare-small.mjs) and ./gradlew clean shadowJar.
// Bots don't walk here and never use a block. Every rebuild step runs from the console.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { Server, freshCopy, installJar, sleep, bot as joinBot, check, summary, DIR } from './harness.mjs'

const s = new Server()
const data = f => path.join(DIR, 'plugins/Waycave', f)
const read = f => readFileSync(data(f), 'utf8')
const built = (from = 0) => s.waitFor(/The cave is built|failed its walk-through|plan has a flaw/, 240000, from)
const clean = l => l.replace(/^\[[\d:]+ \w+\]:? */, '')

/** The shipped waywillow look under another id and label: a server's own look that is known to lay out. */
function ownLook(id, label, swap = t => t) {
  const shipped = readFileSync(new URL((path.basename(path.dirname(new URL(import.meta.url).pathname)) === '.run' ? '../../' : '../') + 'src/main/resources/palettes.yml', import.meta.url), 'utf8').split('\n')
  const at = shipped.indexOf('  waywillow:')
  let end = at + 1
  while (end < shipped.length && !/^ {0,2}\S/.test(shipped[end])) end++
  const body = shipped.slice(at + 1, end).join('\n').replace(/^ {4}label: .*$/m, `    label: ${label}`)
  return swap(`palettes:\n  ${id}:\n${body}\n`)
}

/** Runs a console command and returns what it said until a line matches done. */
async function say(cmd, done, ms = 30000) {
  const from = s.log.length
  s.send(cmd)
  await s.waitFor(done, ms, from)
  await sleep(1500)
  return s.log.slice(from).map(clean).join('\n')
}
const LISTED = /Add your own looks/
const REBUILT = /Nothing changed\.|The cave is rebuilt|Switched from|stopped|can't be used|hasn't been rebuilt|Name a look|Use \/gate look/

// ---------- a server with its own looks ----------
console.log('\n# A server with two looks of its own, one of them unsafe')
freshCopy()
installJar()
mkdirSync(data('palettes'), { recursive: true })
writeFileSync(data('palettes/moss.yml'), ownLook('testmoss', 'Test moss'))
writeFileSync(data('palettes/boom.yml'), ownLook('testboom', 'Test boom', t => t.replace(/^( {4}floor:).*$/m, '$1 {tnt: 1}')))
writeFileSync(data('palettes/notes.txt'), 'not a look')
await s.start(); await built()
await sleep(5000)

// ---------- who may ----------
console.log('\n# Who may change the look')
const admin = await joinBot('lookadmin', { physics: false })
const tryAs = async cmd => { admin.chat_log.length = 0; admin.chat(cmd); await sleep(2500); return admin.chat_log.join(' | ') }
await s.ask('lp user lookadmin permission set waycave.admin true', 600)
let saw = await tryAs('/gate look')
check('waycave.admin alone can\'t run /gate look', !/to choose from/.test(saw), saw)
await s.ask('lp user lookadmin permission set waycave.admin.rebuild true', 600)
saw = await tryAs('/gate look')
check('waycave.admin.rebuild doesn\'t cover it either', !/to choose from/.test(saw), saw)
await s.ask('lp user lookadmin permission set waycave.admin.look true', 600)
saw = await tryAs('/gate look')
check('waycave.admin.look lets them list the looks', /to choose from/.test(saw) && /testmoss/.test(saw), saw)
saw = await tryAs('/waycave look list')
check('/waycave look is the same command', /to choose from/.test(saw), saw)
await s.ask('lp user lookadmin permission unset waycave.admin.look', 600)
saw = await tryAs('/waycave look testmoss')
check('without the look node, /waycave look can\'t change anything either', !/Switching from|hasn't been rebuilt|to choose from/.test(saw), saw)
admin.end(); await sleep(1500)

// ---------- list ----------
console.log('\n# The list')
let said = await say('gate look list', LISTED)
check('the cave has no look before its first rebuild, and says how to give it one', /hasn't been rebuilt from a seed yet/.test(said) && /\/gate rebuild dry/.test(said), said)
check('the six shipped looks are listed from palettes.yml', ['waywillow', 'waymaple', 'warpglow', 'palebloom', 'warpglow-full', 'palebloom-full'].every(id => new RegExp(`${id}: .*\\(palettes\\.yml\\)`).test(said)), said)
check('the server\'s own look is listed with its label and file', /testmoss: Test moss \(palettes\/moss\.yml\)/.test(said), said)
check('the unsafe look is refused with its file and the block', /palettes\/boom\.yml: testboom: tnt isn't on the safe block list/.test(said) && !/testboom: Test boom/.test(said), said)
check('a file that isn\'t .yml is left alone', !/notes\.txt/.test(said), said)
check('the list says where to add looks', /plugins\/Waycave\/palettes\//.test(said), said)
said = await say('gate look list --json k975', /ea-result k975/)
const json = JSON.parse(said.match(/ea-result k975 (\{.*\})/)?.[1] ?? '{}')
check('--json gives the looks, their files and the refusals', json.ok === true && json.looks?.some(l => l.id === 'testmoss' && l.source === 'palettes/moss.yml') && json.problems?.some(p => /tnt/.test(p)) && json.current == null, said.slice(0, 400))

// ---------- reload ----------
console.log('\n# A new file, no restart')
writeFileSync(data('palettes/fern.yml'), ownLook('testfern', 'Test fern'))
said = await say('gate look reload', LISTED)
check('reload picks up a new file and counts what it read', /testfern: Test fern \(palettes\/fern\.yml\)/.test(said) && /8 usable, 1 refused/.test(said), said)
check('reload writes each refusal to the console log', s.log.some(l => /Look refused: palettes\/boom\.yml/.test(l)))

// ---------- before a rebuild ----------
console.log('\n# Before the first rebuild')
const caveBefore = read('cave.yml'), gatesBefore = read('gates.yml')
said = await say('gate look testmoss', REBUILT)
check('changing the look before the first rebuild is refused', /Nothing changed\./.test(said) && /hasn't been rebuilt from a seed yet/.test(said), said)
check('and nothing changed', read('cave.yml') === caveBefore && read('gates.yml') === gatesBefore)
said = await say('gate rebuild dry 20261129 testboom', REBUILT)
check('a rebuild in the unsafe look is refused, naming the block', /Nothing changed\./.test(said) && /tnt isn't on the safe block list/.test(said) && !/dry run passed/.test(said), said)

// ---------- after a rebuild ----------
console.log('\n# After a rebuild')
said = await say('gate rebuild dry 20261129 waywillow', /Rebuild dry run passed|Nothing changed\./, 240000)
check('control: the dry run passes', /Rebuild dry run passed/.test(said), said)
said = await say('gate rebuild apply', /The cave is rebuilt|Nothing changed\.|failed its checks/, 420000)
check('control: the cave is rebuilt in waywillow', /The cave is rebuilt: seed 20261129 in waywillow/.test(said), said)
const caveRebuilt = read('cave.yml')
said = await say('gate look nosuchlook', REBUILT)
check('an unknown look is refused and the looks are listed', /Nothing changed\./.test(said) && /no look by that name/.test(said) && /testmoss/.test(said), said)
said = await say('gate look testboom', REBUILT)
check('the unsafe look is refused with why', /Nothing changed\./.test(said) && /tnt isn't on the safe block list/.test(said), said)
said = await say('gate look waywillow', REBUILT)
check('the look it already has is refused', /Nothing changed\./.test(said), said)
check('and none of those changed anything', read('cave.yml') === caveRebuilt)
said = await say('gate look testmoss', /Switched from|stopped|Nothing changed\./, 900000)
check('the look changes to the server\'s own look, and every block and gate checks out', /Switched from waywillow to testmoss/.test(said) && /The cave is rebuilt: seed 20261129 in testmoss\. Every block and every gate checks out/.test(said), said)
said = await say('gate look', LISTED)
check('the list says the cave is in the new look', /The cave is in testmoss\./.test(said), said)
said = await say('gate rebuild status', /rebuilt from seed|The cave is the original/)
check('status agrees', /rebuilt from seed 20261129 in testmoss/.test(said), said)
said = await say('gate rebuild undo', /are back as they were|Nothing changed\.|didn't finish/, 420000)
check('control: undo puts the original cave back', /are back as they were before the rebuild/.test(said), said)

check('no Waycave errors in the log', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
await s.stop()
summary()
