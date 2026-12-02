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

## What is built on branch `waycave-rebuild` (first pass)

Plain Java with no server calls, in `com.extantape.waycave.rebuild`:

- `GateSites`: finds a place for every gate in a seeded plan. A place is flat full-block floor with the gate's trigger
  (the biggest look in use, plus one block over it) open, a front row a player reaches from the spawn by the no-jump walk
  `Checks.gentle` uses, at least 6 blocks from the spawn, clear of the hidden passage and the designed arch, and 2 open
  blocks from any other gate. Places with a wall right behind come first, as in the old cave. A group's gates go side by
  side, the first group nearest the arch. Then every trigger is treated as a wall and the walk is done again: every
  target and every gate front must still be reachable. A gate that cuts a walk off is set aside and the rest placed
  again, up to 8 times. If any gate has no place, the answer is a refusal and no gate gets a place.
- `Snapshot`: every block in a box, written as one gzip file, flushed to disk, read back and compared block for block
  before it counts, with its SHA-256 recorded. Loading refuses a file whose checksum differs, a cut-short file, a
  block index it doesn't list, a box over 40 million blocks, and trailing data.
- `Preflight`: every refusal for a rebuild and for an undo, from gathered facts. A fact left unknown is a refusal.
  The look must be one of the six shipped looks (waywillow, waymaple, warpglow, palebloom, warpglow-full,
  palebloom-full). Disk must hold twice the backup plus 512 MB.
- `SwapCheck`: after a swap, compares the box block for block with the plan and walks the real blocks again with
  every gate as a wall.

**Tested:** 23 unit tests in `src/test/java/com/extantape/waycave/rebuild`. **Not tested:** no server has run any of
it, and nothing calls it yet.

With 31 gates in eight made-up groups, 8 of the 12 seed and look pairs tried (six looks, seeds 20261129 and 20348238)
place every gate. The other 4 refuse, because two gates side by side close off each other's fronts and the retry only
sets aside a gate that cuts a walk off on its own. That refusal is the safe answer, but a seed the owner likes could hit
it, so the next pass should retry pairs too, or space gates of one group further apart.

## Build list, in order

1. Unit tests for `GateSites`, `Snapshot`, `Preflight` and `SwapCheck` (done in this pass), then: retry gates that
   cut a walk off in pairs, and sweep with the live server's real group sizes (counts only, no names).
2. `Cave` gains a `seeded:` section in `cave.yml` (seed, look, where the box stands, spawn, each gate's place, the
   backup's checksums). While it's there: no rebuild of the old plan, no growth, spawn from the section.
   An unreadable section makes the whole file unreadable, as today.
3. `Station` lays gates on the seeded places exactly (no `nearLevel` shift), the Wayport gate on its own place or
   hidden, and the border round the new box. A world with no place gets none and is reported, like today's overflow.
4. Trails off and `/gate clearview` refused in a seeded cave (both read the old shape), until the decisions below.
5. `CaveRebuild` and `/gate rebuild dry|apply|undo|status` (node `waycave.admin.rebuild`): chunk snapshots taken on
   the main thread and read off it; backup of the box covering both caves, plus copies of `gates.yml` and `cave.yml`;
   blocks placed in batches per tick without physics; `SwapCheck`; then gates moved and both files saved, or the
   backup put back. Undo checks the backup's checksum, places it back, compares every block, restores both files and
   reloads them.
6. A box check: any block in the box that isn't the old cave's own (builds, ground) refuses the swap.
7. Bot test (`test/rebuild.mjs`) on a throwaway 26.3 small server: dry run changes nothing (box hash before and after);
   apply refused with a bot inside, without a dry run, and with a bad look; apply builds and every gate's front is
   reachable; a bot walks through one gate on 26.1.2 only (bots can't move on 26.2 and 26.3); undo puts every block
   back (hash equal to before) and the old gates back; a hand-damaged backup makes undo refuse and change nothing.
8. Copy rehearsal on a clone of the live server's backup, then the owner's go for the stop.

## Decisions the owner needs to make

These aren't settled by the plan or the looks, so nothing above guesses them.

1. **Which seed and which look** the live cave gets. The six looks are all shipped; the owner picks after walking them.
2. **How gates are arranged.** The first pass puts each group's gates side by side, the first group nearest the
   designed arch. Is that right, or should each group have its own corner of the cavern, as the old chambers did?
3. **What the designed gate arch is for.** It stays as built, with no gate in it. It could hold the Wayport gate, or one
   world's gate.
4. **Stone arches round the cave's gates.** The live gates are pictures with no blocks. Should each cave gate get a
   block arch from `GateDesign`, as the preview has? The other end of each gate is in a survival world, so matching
   arches there would change blocks in players' worlds and touch claims.
5. **Where the Trails board, monument and wall map go.** Today they stand round the old start chamber. The board is how
   players buy gates (D284), so it can't simply be left off.
6. **Trails** follow the old tunnels. Rebuild trails on the seeded cave's walk, or leave them off?
7. **A world added after the swap.** Plan a new place by running a dry run again (which moves no existing gate), or have
   an admin place it by hand?
8. **How long the backup is kept,** and whether undo stays possible after players have used the new cave for a while
   (an undo puts back the old blocks, but nothing players can change lives in the cave, since it's protected).

## Limits known now

- The block backup covers the cave's box and the two files. The kit's full server backup before the stop still runs.
- Display entities (gates, labels, board) aren't in the block backup; the plugin draws them again from the files.
- Bots can't judge looks, and on 26.2 and 26.3 they can't walk.

## No bot run yet

On 2026-12-02 the Mac had about 31 GB free, at the floor the live stop needs, so the coordinator held this pass to unit
tests and design: no test server and no bot run.
