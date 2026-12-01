# Seeded cave layout: plan and risks

Written 2026-11-30 for the install window on the night of 2026-12-01.

## What changes

- **The seeded generator** (`preview/CaveGen`) lays out one cavern from a seed and a look. Every cave gets the same features: spawn, gate, passage, welcome sign, chamber two, the Lookout, the Map Room, a pool and the look's signature tree. The seed decides where they go and how the rock, lips and plants fall.
- **Two looks**, Waywillow and Waymaple, live in `palettes.yml` as plain data. Code reads them and never hard-codes a block. Each world's gate gets its own signature from the seed, so each world group's corner of the cavern looks a little different.
- **Checks that refuse a bad layout.** `Checks.certify` walks the finished blocks. Every target has to be reachable from the spawn in half-block steps up and one-block steps down, with no jumps. It also refuses drops, hazards (lava, magma, deep water, floor spikes, big dripleaf and the like), any walkable spot under light 9, an average visible walkway light under 6, and less than six open blocks over the walkway. Generation tries up to 12 seeds derived from the one given, and if none passes it throws and nothing is built.
- **The Waywillow jumps are fixed.** Chamber two and the Lookout were a jump away on some seeds. They're now a gentle walk on every seed tested, and `CertifyTest` pins it.
- **Waymaple paving** is smooth sandstone with some packed mud, so its colors land where the look intends. The lawn stays soil, because plants need soil to stay put.
- **`/cavepreview build`** lays out the cave off the main thread and only then places blocks, in batches per tick, into the throwaway preview worlds. If layout fails, the admin is told why and the preview stays as it was.
- **Nothing hurts in the preview.** Players take no damage in the preview worlds apart from `/kill`, the void puts them back at that world's start, and a rebuild is refused while anyone is inside. While blocks are being placed, teleports in are refused. Anyone who logged out inside comes back at the start.
- **Both ends of a gate match.** When a seed needed a second try, the cave end of the gate used to be dealt from the try's seed and the meadow end from the seed asked for, so the two looked different. Both now come from the seed asked for, and a test pins it.
- **Kept apart from Multiverse (2026-12-01).** The preview worlds aren't Multiverse worlds. With Multiverse-Inventories, each preview world keeps its own inventory, ender chest, experience and effects, so nothing crosses between world groups through it (tested with two made-up groups, and after a restart). Anyone without the preview permission is in adventure mode there and gets their own mode back on leaving; preview admins keep theirs. If Multiverse (after an `mv import`) or another plugin loads a preview world itself, the preview stays closed and the log says to run `mv remove` on both preview worlds and restart.
- **Test flags only on a throwaway server (2026-12-01).** `-Dwaycave.preview.autostart` and `-Dwaycave.preview.admins` count only when `server-ip` is a loopback address and the server folder holds a `waycave-throwaway-server` file. A live server never has that file, so a flag copied onto its start line is ignored, and the log says why. Loopback alone isn't enough: a server behind a tunnel listens on 127.0.0.1 too.
- **Mob guard:** a named hostile mob from an egg or a spawner is now stopped too. Other plugins' creatures, pets and named passive mobs are still let in.

## What doesn't change

- The live cave. `Cave.BUILD_VERSION` is untouched, so upgrading the jar rebuilds nothing. The new generator only builds through `/cavepreview`, which is an explicit admin command and writes to its own preview worlds, never the live world, `cave.yml` or `gates.yml`.
- Gates, spawn points, signs, residents, the arrival menu and `/cave` all run on the existing code. Of 172 unit tests, two art tests for Waywillow and Waymaple fail since the round 8 looks came in (2026-12-01); the rest pass.

## Not in this iteration

- Swapping the live cave for a seeded one. The live cave has a chamber per world group with gate sockets and tunnels. The seeded cavern has one gate area. Moving to it needs a new way of placing every group's gates, a backup of the live world before the swap, and an undo. None of that is built, so it doesn't ship Tuesday.
- Condos, player-owned interiors and a refresh command.

## Risks for Tuesday night

- **A seed could still be refused.** In a sweep of 84 seed and look pairs on 2026-11-30, every one passed, in 2.6 tries on average and 10 at most. A seed that fails all 12 is refused cleanly: nothing is built, and the admin is told to pick another seed.
- **Ledges can be low.** The six-block headroom rule covers the gentle walkway. A ledge a player can only jump onto may have a lower ceiling, which is harmless but may feel cramped.
- **A retry changes the shape.** The same seed gives the same shape in both looks only when both passed on the same try.
- **Layout takes time.** One to twelve tries, each a second or so, on a worker thread. The server keeps ticking, but `/cavepreview build` can take a while to answer.
- **Plant support isn't checked.** Plants stand on soil by design, but no check proves every flower has something under it.
- **Tested in a game client?** Not yet. The checks walk the planned blocks, not a live world.
