# Cave rebuild: design and build list

Written 2026-12-02 for K986 (D358). Waycave 0.10.0 makes the cave harm-free and keeps its 31 gates, and changes no
block of the live cave. This note covers swapping the live cave for a seeded one, which is its own later stop
(owner, 2026-12-02: "Later stop, after rehearsal (Recommended)"). Nothing here is live, and nothing is installed.

## What the swap needs that 0.10.0 doesn't have

- **Gate places in the new cave.** The old cave has one chamber per world group with sockets in its walls. The seeded
  cavern has one designed gate arch. Every group's gates need places in it.
- **A backup of the cave before anything changes,** that can be shown to be whole before the first block moves.
- **An undo** that puts the old cave, `gates.yml` and `cave.yml` back exactly, and proves it.
- **The rest of the plugin knowing the cave was rebuilt.** Today `Cave` rebuilds the old plan whenever its marker
  differs, `Station` lays gates on the old sockets every 30 seconds, trails follow the old tunnels, `/gate clearview`
  works on the old shape, and the monument, Trails board and wall map stand at fixed spots round the old start chamber.
  Left alone, any of these would undo or break a swap within a minute.

## Rules every step follows

- **Dry run first.** `/gate rebuild dry <seed> <look>` lays the cave out, places every gate on the plan and reports, and
  changes nothing. `apply` refuses unless a dry run with the same seed and look passed since the server started and
  nothing it read has changed.
- **Fail closed.** A check that can't decide is a no. Every refusal changes nothing and says why.
- **Nobody inside.** Apply and undo refuse while anyone is in the cave world; teleports in are refused while blocks
  move, and anyone who logs in there during it starts in the main world.
- **Backup before change, check after change.** If the check after a swap fails, the backup goes back by itself.

## What is built on branch `waycave-rebuild`

Plain Java with no server calls, in `com.extantape.waycave.rebuild`:

- `GateSites`: finds a place for every gate in a seeded plan. A place is flat full-block floor with the gate's trigger
  (the biggest look in use, plus one block over it) open, a front row a player reaches from the spawn by the no-jump walk
  `Checks.gentle` uses, at least 6 blocks from the spawn, clear of the hidden passage and the designed arch, and 2 open
  blocks from any other gate. Places with a wall right behind come first, as in the old cave. A group's gates go near
  its first gate, the first group nearest the arch. Gates go in one at a time: a place is only taken if, with it and
  every gate already placed treated as walls, every target and every gate front can still be walked to; otherwise the
  next best place is tried. All of them are walked once more together at the end. If any gate has no place, the
  answer is a refusal and no gate gets a place. With 31 gates in eight made-up groups, all 12 seed and look pairs tried
  (six looks, seeds 20261129 and 20348238) place every gate.
- `LivePlan`: seals the hidden passage (the rockfall fills its tunnel), and refuses if it could still be walked into.
- `BoxCheck`: the box a rebuild clears is the old cave's bounds and the new cave's together. Outside the old cave's
  own bounds every block must be air, so a build or ground nobody meant to lose stops the rebuild, named.
- `Snapshot`: every block in a box, written as one gzip file, flushed to disk, read back and compared block for block
  before it counts, with its SHA-256 recorded. Loading refuses a file whose checksum differs, a cut-short file, a
  block index it doesn't list, a box over 40 million blocks, and trailing data.
- `Preflight`: every refusal for a rebuild and for an undo, from gathered facts. A fact left unknown is a refusal.
  A look must be named and must load: a shipped look or a server's own from the `palettes` folder that passed the
  safe-block checks (K975; before that, only the six shipped looks). Disk must hold twice the backup plus 512 MB.
- `SwapCheck`: after a swap, compares the box block for block with the plan and walks the real blocks again with
  every gate as a wall.
- `Seeded`: what `cave.yml` records, read strictly. Any part missing or of the wrong kind makes `cave.yml` unreadable,
  and an unreadable `cave.yml` changes nothing.

In the plugin:

- `/gate rebuild [status|dry [seed] [look]|apply|undo|switch <look>]`, node `waycave.admin.rebuild`. `waycave.admin` doesn't cover
  it: the node has to be given on its own. The console can always run it.
  - **switch** `<look>` changes the look of a rebuilt cave: undo, a dry run of the same seed in the new look, then apply.
    A refusal at any step stops it and names the step. Between the undo and the apply the old cave stands.
- `/gate look [list|reload|<look>]` (K975), node `waycave.admin.look`, also not covered by `waycave.admin`. `<look>` is
  the same chain as `switch`. `list` and `reload` read `palettes.yml` and every `.yml` in the `palettes` folder (class
  `Looks`) and say what was refused.
  - **dry** lays the cave out with the preview's own generator, seals the passage, finds every gate a place, stands
    the new cave so its spawn is where the old spawn is, checks the box, reads it and works out the backup's size. It
    changes no block and no file. Any block in the box holding contents (a chest, a sign, a barrel) stops it, named
    with its place, since the backup can't keep contents. So does any entity the backup would lose: a pet, a leashed
    or named mob, a mob that never despawns, an item frame, a painting, an armor stand, a boat or a minecart. Players,
    Waycave's own labels and mobs that despawn by themselves don't count. It may load chunks the world hadn't made yet, which makes
    them as empty void.
  - **apply** needs a dry run from the last 15 minutes. It refuses if `gates.yml`, `cave.yml` or any block in the box
    changed since. It writes `rebuild-backups/<date-time>/` (the block snapshot and copies of both files), reads it back
    and checks it (the two copied files are read back from disk and the folder is flushed), records it in `cave.yml` as
    a journal, and only then places blocks with physics off, up to 40,000 a tick and never more than 25 ms of a tick, so
    the other worlds keep their tick rate. It refuses if the cave's world isn't the one the dry run read.
    Then it checks every block against the plan and walks the real blocks with every gate as a wall, records the seeded
    cave, places the gates and checks each stands at its checked place. Only then does the journal leave `cave.yml`, so
    a stop or failure at any point before that leaves the cave closed with its backup on record. If any check fails, the
    backup goes back by itself. A dry run is used once. A tick that throws while placing stops the placing there, once,
    and counts as a failed check.
  - **undo** checks each backup file against the checksum in `cave.yml` and the box it covers. Before its first block it
    writes the journal back into `cave.yml` and keeps today's `gates.yml` and `cave.yml` as `gates.yml.pre-undo` and
    `cave.yml.pre-undo` in the backup folder, read back and checked; if either step fails, no block moves. It says how
    many of today's gates aren't in the backup's `gates.yml` and will go. Then it places the blocks back, compares every
    block, and only then writes `gates.yml` and then `cave.yml` back and reads them again. The old `cave.yml`, written
    last, is what clears the journal, so a stop at any point, even between the two files, leaves the cave closed and a
    second undo finishes the job. `gates.yml` goes back as it was just before the rebuild, so a gate moved by hand
    since is moved back too. A `.pre-undo` copy kept by an earlier, cut-short undo is never overwritten.
  - **status** says which cave stands and whether a dry run is ready.
- While apply or undo runs, while a rebuild or undo was cut short (the journal is still in `cave.yml`), after a put-back
  or undo stopped partway, or while `cave.yml` can't be read: teleports into the cave are refused, anyone who logs in or
  respawns there starts at their own respawn point (bed or anchor) if it's outside the cave, else at the main world's
  spawn, and the gates aren't touched and no gate is placed. With neither, they're kicked with a message saying why,
  so nobody is left inside, and the log counts kicks without naming anyone. Only an undo that passes clears it. An
  undo that stops before moving a block leaves the cave as it was. A step that throws where no code expected it still
  answers the command, and if blocks had started to move the cave stays closed for undo.
- A seeded cave: never rebuilt from the old plan and never grown; the spawn, the gates (exactly on their places, with
  no level shift), the Wayport gate and the border come from `cave.yml`. Trails are off and `/gate clearview` refuses
  (both read the old shape). A world with no place is left out and reported, for an admin to place with `/gate move`.
  Anyone who logs in, arrives from another world or steps back out of a fargate onto a spot in the cave that isn't safe
  to stand on now (inside rock, over a drop) is moved to the cave spawn. Spectators are left where they are.

**Not built:** stone arches round the cave's gates, trails on the seeded cave, a place made automatically for a world
added after the swap, and any automatic deletion of old backups.

## Test faults

`test/rebuild-fail.mjs` makes steps fail on purpose. A step fails only when the JVM property
`waycave.test.rebuild-fault` names it and the test-only plugin `DenyHook` (built from `test/hook`, never shipped) is
enabled; the property alone does nothing, no config key or permission reaches it, and `rebuild.mjs` runs with the
property set to prove that. The bot sets it at run time with the hook's console command `hookfault`. The steps are
`verify` (the block check after a swap fails), `place` and `restore-place` (placing throws partway, in apply or in a
put-back or undo), `putback` (the put-back's block compare fails) and `slow` (2,000 blocks a tick, so a server can be
stopped partway). Each fires once, except `slow`, and logs a warning saying it was made on purpose.

## Build list, in order

1. Done: `GateSites`, `Snapshot`, `Preflight`, `SwapCheck`, `LivePlan`, `BoxCheck`, `Seeded`, with unit tests.
2. Done: `Cave` and `Station` follow the seeded cave, trails and clearview are off in it.
3. Done: `CaveRebuild` and `/gate rebuild`.
4. Done: bot tests `test/rebuild.mjs` and `test/rebuild-fail.mjs` on a throwaway small server (see the CHANGELOG
   for versions and results).
5. Next: a dry run on a copy of the live server's backup with its real group sizes (counts only, no names), a full
   rehearsal there, then the owner's go for the stop.

## Decisions the owner needs to make

Each has a default from this note and, where it can, a setting under `rebuild:` in `config.yml`, so the owner's answer
is a config change. The defaults are only defaults until the owner answers.

1. **Which seed and which look** the live cave gets. Default: seed 20261129 in Waywillow. Setting: `rebuild.seed`
   and `rebuild.look` (a dry run can also name its own).
2. **How gates are arranged.** Default: each group's gates near its first gate, the first group nearest the designed
   arch. Another arrangement, such as each group in its own corner as the old chambers were, needs code.
3. **What the designed gate arch is for.** Default: it stays as built, with no gate in it. Setting: `rebuild.arch-gate`
   (`none` or `wayport`). One world's gate in it would need code.
4. **Stone arches round the cave's gates.** Default: none; the gates stay pictures with no blocks, as today. Arches need
   code, and matching arches at the other end would change blocks in players' worlds and touch claims.
5. **Where the Trails board, monument and wall map go.** Default: the board stands in front of the new spawn, since it's
   how players buy gates (D284); the monument and the wall map are left out. Settings: `rebuild.board` (`spawn` or
   `off`), `rebuild.monument`, `rebuild.wall-map`.
6. **Trails** follow the old tunnels. Default: off in a seeded cave. Trails on the seeded cave's walk need code.
7. **A world added after the swap.** Default: it gets no gate in the cave and the console says so; an admin places it
   with `/gate move`. Planning a place by itself needs code.
8. **How long the backup is kept, and how long undo stays possible.** Default: the backup is kept until an admin
   deletes it, and undo is always possible. Setting: `rebuild.undo-days` (0 means always). Backups are never deleted
   by the plugin.
9. **The hidden passage** (new in this pass). Default: sealed by its rockfall, as the preview shows it. Setting:
   `rebuild.passage` (`sealed` or `open`).

## Limits known now

- The block backup covers the cave's box and the two files. The kit's full server backup before the stop still runs.
- Display entities (gates, labels, board) aren't in the block backup; the plugin draws them again from the files.
- No entity is backed up: mobs, pets, item frames, armor stands, boats, minecarts and dropped items in the box are lost
  on apply and again on undo. The dry run refuses on the ones that matter (see dry above). Mobs that despawn by
  themselves and dropped items don't stop it.
- The snapshot keeps block states only, not block entity contents (chest items, sign text, banner patterns). The cave
  has none the plugin builds, so a dry run refuses if any block in the box holds contents, naming the first 8 and
  counting the rest. Move or break them first. There's no setting to skip this. The owner confirmed on 2026-12-02
  that nothing was built by hand in the old cave: the refusal stays so a surprise still stops the rebuild, and the
  snapshot doesn't need to keep contents. The same isn't checked before an undo:
  anything built in the seeded cave goes with it, blocks and contents alike.
- YAML reads a bare `off` as false, so `rebuild.board` takes `off` and `false` alike.
- Bots can't judge looks, and on 26.2 and 26.3 they can't walk.
- `DenyHook` builds to `build/test-hook/DenyHook.jar`. The release workflow attaches only `build/libs/*.jar`, the
  Waycave jar has no hook classes in it, so no release carries the hook.
