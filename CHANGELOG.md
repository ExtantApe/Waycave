# Changelog

## Unreleased

- Shorter player messages, most now fit on one chat line. The buy screen's yes square reads "Buy for <cost>", the tribute message is two lines, and the return countdown's cancel lines say "Canceled" in US spelling. Lines that said nothing changed still do. Servers upgrading keep the wording already saved in their `config.yml`; only new installs and keys an admin removes get the new text. The unit build ran once with 1 of 379 tests failing (the pet lines must still name the flat world); that was fixed, but the build wasn't run again because Mac builds are on hold. The bot suites' expected wording was updated but not run, and nothing was seen in a real game client.

## 0.14.0 (2026-12-20)

- **Admins are told when Multiverse changes the worlds (K1179).** When a world comes, goes or moves to another inventory group, the console says which, and so does a chat line to every online admin (`waycave.admin` or `waycave.admin.relayout`). The gates are still laid out by themselves within 30 seconds. The line says to run `/gate relayout` once the Multiverse changes are done, and that nobody has to leave the cave: a layout moves gates and never a player. `/gate relayout` now reads Multiverse-Inventories' groups from disk first, so it no longer works from a list up to 30 seconds old. New message `station-changed`. Tested with a bot run on Paper 26.1.2 (console line, one line per change, `/gate relayout` answering Done). The chat line to a live admin was not tested.

- The MobbitMoshpit arena world (`mobbitmoshpit_arena`) gets no gate, no return gate and no startup warnings, on new and existing installs. List it under `worlds:` to give it one anyway (K1181).

- Cave preview exits respect Multiverse gamemode enforcement and bypass permissions, restore saved creative or spectator as adventure when no mode is enforced, and no longer recheck a tick later (K1175).

- **Cave previews require the throwaway server marker and a loopback address.** This applies to saved previews,
  `/cavepreview` and the test flags. When the guard refuses a saved preview, it leaves the file alone and logs the
  reason once. The direct JUnit run with Java 25 had 362 passes, including all 29 new cases, one skipped, and
  five status ping tests that failed because the sandbox blocked loopback sockets. The sandbox also blocked Gradle
  cache locking. No Minecraft server or bot suite was run.

- **Flat worlds are for building, with no mobs (K1126).** Any world whose name matches `flat-worlds.worlds` (default
  `["*flatlands"]`) gets no mob spawns of any kind, from the world, spawners, eggs, breeding, `/summon` or other
  plugins, and no mob comes in from another world. Its spawning gamerules are turned off. A setting that isn't a list
  of names falls back to the default with one warning; `[]` means none. Mobs already there are dealt with as their
  chunks load, and nothing that might be someone's is deleted: a tamed pet goes to a spot outside the flat worlds that
  is checked as safe at the moment of the move (beside its owner, where they last stood, their respawn point or the
  main world's spawn), and the owner is told once it has arrived; a named mob, hostile or not, one on a lead or
  trusting a player, or a pet with nowhere safe to go stays and is logged; a Mobbit goes back to the Wayhaven; another
  plugin's NPC stays and is logged; anything else is cleared and drops what it held or wore. Logs name no players,
  pet names or places. With Mobbits 0.14.0 or newer, a player's Mobbits stay home when they arrive, by a Waygate or a
  teleport, with one kind line that no other flat-world line can hold back. A new generator (`--generator Waycave`)
  makes bedrock, dirt and a grass top with no structures, and structures are kept out of new chunks in existing flat
  worlds. The ground can be broken anywhere except round the Waygate, and the box round each Waygate is now worked out
  in one place (`Protection.zone`) so K1127's temples can extend it. Tested: unit tests (`./gradlew build`, 320
  passing), covering the fates, the safe-place order, the retry cap, the per-line message throttle and the
  `flat-worlds.worlds` fallback. The `flatworlds` bot suite, with the Waycave jar built from a14c901 (21:31 on
  2026-12-07) and the real `Mobbits-0.14.0.jar` (built 15:55 that day from a3f5f6a's sources), passed 88 of 88 on
  small made-up Paper 26.1.2 and 26.2 servers and 81 of 81 on 26.3, on 2026-12-07. That covers the pet checks after the
  safety and QA reviews, the log naming no player and no place, and the corrupt config.yml case. Bots joined 26.2 and
  26.3 through ViaBackwards and didn't walk; on 26.3 the dig, place and spawn egg checks were skipped, because bots
  can't use blocks there. Not tested: a cleared mob's drops; a failed move and its retries (no test forces a failed
  teleport); an offline owner joining to read the queued line; a respawn point as the landing; a real server copy, a
  real game client, Citizens itself (the hook stands in for an NPC plugin), and worlds converted from an existing save.
- **Flat worlds are always creative, nobody hurts anyone there, and the bedrock floor stays (K1126, owner's
  answers 2026-12-07).** Players arriving or joining in a flat world are put in creative a tick after Multiverse's own
  game mode is applied, and a change out of creative there is refused with a log line. Anyone with
  `waycave.admin.keepmode` keeps their own mode. On leaving, the next world's own mode applies, and the cave no longer
  gives back the creative mode a player brought from a flat world. Damage from one player to another is cancelled in
  flat worlds, whatever Multiverse's PvP setting: blows, arrows, tridents, thrown potions, TNT, being set on fire, and
  harmful effects from splash potions, clouds and tipped arrows. The bottom layer can't be broken by anyone, admins
  included (`/setblock` and `/fill` still work), and explosions, pistons, fire and mobs leave it alone. Tested: unit
  tests (`./gradlew clean build --no-watch-fs`, 327 passing, 1 opt-in probe skipped). Using the jar built at 23:09 on
  2026-12-07 from these sources on 7ae9877, the `flatworlds` bot suite passed 109 of 109 on small made-up Paper 26.1.2
  and 26.2 servers (26.2 without walking). On 26.3 the same suite passed 99 of 100: the one miss is the control that a blow hurts a bot in a world that isn't flat, because on 26.3 (bots through ViaBackwards) the server refuses every damage command on the bot, even out-of-world damage that bypasses invulnerability, and refuses it in a world that isn't flat, where Waycave cancels only blows by an entity and block explosions. So the bot can't be hurt at all on 26.3, the cause is the test bot and not Waycave, and the no-damage checks there prove nothing. Those checks are verified on 26.1.2 and 26.2 only. Not tested: fire or lava placed by a player
  (creative covers it); harmful splash, cloud and arrow effects, and being set on fire by an entity, which bots can't
  trigger (unit tests cover the effect rule); an end crystal (TNT stands in for it); burning and mob changes to the
  floor; the cave's handling of creative from a flat world (Multiverse's enforced mode hides it in the bot setup); a
  real client.
- **Bot harness counts on 26.1.2 (tests only).** `Server.count` read `count: N` case-sensitively, and 26.1.2 answers
  `Count: N`, so it always returned 0 there and a check expecting zero passed without looking. Fixed. `quickfix`'s
  "a real spawner in the cave makes nothing", which relied on it, was rerun on 26.1.2 and passes with the count read
  correctly, along with "the guard says it stopped it". With a 1800 second limit, `quickfix` passed 81 of 81 on a
  small made-up 26.1.2 server on 2026-12-07, with the jar built from a14c901, upgrading from the v0.9.1 release jar.

- **The harmfree bot suite no longer loses its K1031 checks to a slime (tests only).** `test/prepare-small.mjs` turned
  natural mob spawning off with `execute in lobby`, which names no dimension, so the lobby (the overworld) kept spawning
  slimes on its flat ground. On 26.3 one killed the test bot over and over, resetting the food and health the K1031
  checks compare. The stand-in now sets `spawn_mobs false` in `minecraft:overworld` and in each world's lower-case
  dimension, reads every world's rule back and stops if one is still on, and clears loaded mobs before any player
  joins. In `harmfree`, each wear-down of the bot is now its own check, which fails if a hostile mob is within 32
  blocks, the bot dies, or its food won't come down to 16; before, it carried on after a printed warning. The hook's
  mob answers are now awaited, after one 26.3 run read an earlier command's answer on a slow tick and judged the wrong
  zombie. No plugin code changed and no check was removed or loosened. Tested: `harmfree` 89 of 89 three times in a row
  on 26.3, and 89 of 89 on 26.1.2 and on 26.2, on small made-up servers; a throwaway probe showed the new checks see a
  summoned slime and count a death. Not tested: the other bot suites on the new stand-in, and real server copies,
  which this script doesn't make.

- **Adventure in the cave, and everything given back on the way out (K1031, D432).** Everyone in the cave plays in
  adventure with full food and no damage, and `/gamemode` can't take them out of adventure there. On the way out they
  get back their own game mode, food, saturation and health, or Multiverse's mode where it enforces one for that world.
  This is kept per player in `cave-stays.yml`, written as they come in, so it survives a quit, a stop and a crash. An
  unreadable file is moved aside and everyone gets survival, full food and full health. New permission
  `waycave.admin.keepmode` (default off) keeps an admin's own mode. Tested: unit tests (`./gradlew build`) for the mode
  decisions and the file, passing. The `harmfree` bot suite passed 82 of 82 on small made-up servers on 26.1.2, 26.2 and
  26.3 (bots joined 26.2 and 26.3 through ViaBackwards and stood still). After the crash the bot came back inside the
  cave in every passing run, so the case where a crash puts a player back outside wasn't seen passing. Not tested: a
  real client, and a real server copy with players' saved inventories.

- **`/gate look` changes the rebuilt cave's look at any time, and a server can add its own looks (K975).** `/gate look`
  lists the cave's look, every look and the file it came from, and every refused look with why; `/gate look reload`
  reads the files again and logs each refusal; `/gate look <look>` runs the same undo, dry run and apply as
  `/gate rebuild switch`. It needs the new `waycave.admin.look` node, which `waycave.admin` doesn't cover, and the console
  can always run it. `/waycave` is now another name for `/gate`. Server owners add looks as `.yml` files in
  `plugins/Waycave/palettes/`, in the `palettes.yml` format, with no restart or new jar; the rebuild and `/cavepreview`
  both read them. A rebuild may now use any look that loads, where before only the six shipped looks were allowed
  (D358's walk-through still covers those six; a server's own look goes through the same gate-place and block checks).
  Every look is checked more strictly than before: the blocks in `sig:` and `gates:` must now be on the safe lists too,
  and a block state may only set the axis. Tested: 287 unit tests (`./gradlew build`), including `LooksTest` for the
  files and refusals, the new `look` bot suite (28 of 28) and the `rebuild` suite (44 of 44) on throwaway Paper 26.1.2, 26.2 and 26.3. Not tested: with players on, a
  real game client, and how long a switch takes on a full-size cave.

## 0.13.0 (2026-12-04)

- **MobSquad is now Mobbits (D461).** The default `cave.hostile-mobs-from` is `[mobbits, citizens]`, since Mobbits 0.14.0 marks its mobs with the `mobbits` namespace. A server upgrading Mobbits changes `mobsquad` to `mobbits` on that line in `plugins/Waycave/config.yml` at the same stop; until it does, the cave keeps hostile Mobbits (creeper, skeleton, enderman) out, which is the safe way to be wrong. Docs, comments and the test hook's stand-in Mobbit use the new name. Tested: 271 unit tests (`./gradlew build`), and the `harmfree` (54 of 54) and `quickfix` (81 of 81) bot suites on throwaway Paper 26.3, 26.2 and 26.1.2 at 13373bd. The real Mobbits and Citizens plugins weren't on the test server; the test hook's stand-ins carry their marks. Not tested: the other bot suites, since this change doesn't touch what they cover, and anything in a real game client.

## 0.12.0 (2026-12-03)

- **`/gate rebuild switch <look>` changes the look of the rebuilt cave in one command.** It runs the undo, a dry run of
  the same seed in the new look, and the apply, one after the other. Each step is the one `/gate rebuild` runs alone,
  with the same checks and the same backups, and a refusal at any step stops the chain and says which step and what
  stands. After an undo, the old cave from before the first rebuild stands until the new one is built. It refuses when
  no rebuilt cave stands, when a rebuild was cut short, or when the cave is already in that look. Tab completion lists
  the six looks. It needs `waycave.admin.rebuild`, like the rest. Unit tests cover the refusals and the stop messages. On a server copy, switching from warpglow to palebloom took 39 seconds and every block and gate checked out, and the refusals (no rebuilt cave, unknown look, same look) were seen. Not tested: with players on, and in a real client.

## 0.11.0 (2026-12-03)

- **`/gate rebuild` swaps the cave for a seeded one, and back (K986, D358).** `dry` lays the new cave out with the
  preview's generator, finds every gate a checked place, checks the box both caves cover and changes nothing. `apply`
  needs a dry run from the last 15 minutes with nothing changed since, writes a backup of every block in the box plus
  `gates.yml` and `cave.yml`, reads it back and checks it, and only then places blocks. It checks every block and every
  gate's place after, and puts the backup back by itself if anything fails. `undo` checks each backup file's checksum,
  puts every block back, compares them all, then restores both files. `status` says which cave stands. It needs
  `waycave.admin.rebuild`, which `waycave.admin` doesn't cover. Nobody may be in the cave while blocks move: teleports
  in are refused and anyone logging in or respawning there starts in another world, and the same holds while a cut-short
  rebuild waits for undo. In a seeded cave, gates stand exactly on their places, trails are off, `/gate clearview`
  refuses, and the Trails board stands in front of the spawn. A block that isn't the cave's in the box stops the dry run,
  named, and so does any block holding contents (a chest, a sign), since the snapshot keeps block states only. The
  journal in `cave.yml` (written with a flush to disk) stays until every block and gate has passed, so the cave stays
  closed and undoable until then. With no other world to send them to, a player starting in the closed cave is kicked
  with a message. The owner's open choices are `rebuild:` settings in `config.yml` with the design note's defaults (seed
  20261129, Waywillow, no gate in the arch, passage sealed, board at the spawn, no monument or wall map, undo always).
  Gate places now work for all 12 seed and look pairs tried with 31 gates at the largest shipped gate size, 3 by 5, in
  three groupings (eight uneven groups, one group, 31 groups of one): each gate goes in only where it cuts no walk off. Details and the decision list are in `docs/waycave-rebuild.md`. **Tested:** unit tests (`./gradlew build`, counts in the PR) for the preflight refusals, the snapshot, gate places,
  the box check, the settings, the permission, the undo window, the 15-minute dry-run expiry, a changed `gates.yml`
  or `cave.yml`, a changed block in the box, blocks with contents, the journal in `cave.yml` (written before blocks
  move, kept until the gates pass, read back after a restart, refusing a second rebuild and the cave build), and the
  closed-cave rule the join, respawn and teleport guards share. The bot suite `test/rebuild.mjs` runs on a small
  made-up server: dry run changes no block or file, refusals for no dry run, a bad look, a foreign block, a chest in the
  box and a player inside, apply builds and every gate stands at its place, a changed backup makes undo refuse and
  change nothing, undo puts back the marker block, 111 sampled blocks, `cave.yml` and every gate. The bot suite
  `test/rebuild-fail.mjs` makes steps fail on purpose through test faults that only the test-only hook plugin can turn
  on (see the design note): a failed block check puts the old cave back by itself and it opens again, a throw while
  placing stops once and puts it back, a put-back that fails partway and an undo that fails partway both leave the cave
  closed (a teleport in is refused) until an undo passes, and a server stopped partway through apply comes back closed,
  isn't built over, and undo restores it (123 sampled blocks, both files, every gate). `rebuild.mjs` runs with the
  fault property set and no hook plugin, and passes with no fault fired. Both suites pass on 26.1.2, 26.2 and 26.3
  (42/42 and 47/47 on each). The test hook now only soft-depends on Vault, which the small test server doesn't have.
  **Not tested:** the live group sizes in a real game client, a bot walking through a gate in the rebuilt cave (bots
  can't walk on 26.2 and 26.3, and walking isn't part of these suites), the join and respawn guards as wired (the
  teleport guard is bot-tested, the rule all three share is unit-tested), and the kick with no other world.
- **Rebuild: fixes from the safety and QA reviews (K986).** Undo now writes the journal into `cave.yml` before its first
  block and the old `cave.yml`, written last, clears it, so a stop mid-undo, even between the two files, leaves the
  cave closed and a second undo finishes. Before any block moves, undo keeps today's `gates.yml` and `cave.yml` as
  `.pre-undo` copies in the backup folder (read back and checked, never overwritten by a later undo) and says how many
  gates it will drop. Apply reads its copied files back from disk and flushes the backup folder, and refuses if the
  cave's world changed since the dry run. Placing stops for the tick after 25 ms (40,000 blocks stays the cap). A step
  that throws where no code expected it still answers and, if blocks had moved, keeps the cave closed for undo. The
  cave is closed while `cave.yml` can't be read. The dry run refuses on entities the backup would lose (pets, leashed
  or named mobs, mobs that never despawn, item frames, paintings, armor stands, boats, minecarts), named. Anyone who
  logs in, arrives from another world or steps back out of a fargate onto a spot in the cave that isn't safe to stand
  on goes to the cave spawn. The closed cave sends people to their own respawn point or the main world, never some
  other world, and the log counts kicks without naming anyone. The guards run at the highest priority. A failed file
  write removes its own `.tmp`. **Tested:** unit tests for undo's journal across a restart, an unreadable `cave.yml`,
  the entity rule and refusal, the gate drop count, unsafe arrivals and where the closed cave sends people; bot tests
  for an armor stand in the box, a teleport from the lobby into rock in the rebuilt cave, and a server stopped
  mid-undo (comes back closed, teleport refused, `.pre-undo` copies present, a second undo restores it). **Not
  tested:** the 25 ms budget under real load (the rehearsal measures tick times), the fargate return check (needs a
  second server), a step throwing outside the fault points, and the folder flush beyond not throwing.

## 0.10.0 (2026-12-02)

- **Four round 8 looks: Warpglow and Palebloom as picked, and a full-curtain copy of each** (owner, 2026-12-01: "two
  OG and two thickened, jic"; the ones not needed go in a later round). `warpglow-full` ("Warpglow, full curtains") and
  `palebloom-full` ("Palebloom, full curtains") are their originals with `hang-cover` 0.5 instead of 0.18 and 0.14,
  with the same three gates, in `palettes.yml`, `palettes-v8-plugin.yml` and `concepts-v8.yml`; a test holds them to
  that. Palette ids may now join words with a hyphen, but never start with one, so `/cavepreview build` can't mistake an
  id for a negative seed. The curtain test now passes for every look: a look under 0.3 cover needs a strand count
  scaled to its cover (cubic, never under 8) instead of 150, and the unevenness and neighbour checks are unchanged. To
  meet them, a sparse look's strands use a length ramp narrowed in step with its cover, and the short droops under caps
  and crowns run mostly 1 to 3 with an occasional one up to 7 (they were an even 1 to 3 or 1 to 4). Looks at 0.5 cover
  and over, Waywillow and Waymaple included, build block for block as before. `eachPaletteShowsItsColorBalance`, which
  had skipped every look since all four had a `garden:`, checks Waywillow and Waymaple again (both within their aims);
  it still can't check the round 8 looks, because the census files their warped, cherry and new plant blocks as other,
  and it now fails if that ever stops being true. Tested: 178 unit tests, 0 failing, 1 skipped (the same skip as before; it was 175 with 1 failing). Not tested: the bot suite, and how the longer
  droops and thicker curtains look in a game client.
- **Waymaple glows like Waywillow again, and its curtains stay uneven.** Over 16 seeds, round 8 had dropped Waymaple's
  visible glow from about 38 to 31 per thousand (Waywillow stayed at 37). Two causes: round 8 changes which layout
  passes its checks for a seed, and Waymaple's glow leaned on how many mushroom groves a layout fits (9 to 45); and the
  round 8 dome caps hold less visible light than the caps Waymaple was designed with. Waywillow and Waymaple now set
  `mushroom-caps: classic` (the default stays `dome`, so the round 8 looks are unchanged), and Waymaple's cracks are
  wider (`crack-width` 0.08 to 0.14), with the glow cap closing the extra cracks in layouts that already glow enough.
  The curtain test failed on seed 1 because strands under a low ceiling were all cut to the same length; such a strand
  now stops a seeded 0 to 2 blocks short, never longer than before. No test was loosened. Tested: 175 unit tests, all
  passing (174 with two failing before), and a 16-seed check of glow (ratio 0.85 to 1.17, Waymaple 32 to 41) and strand
  variation (0.41 or more). Not tested: the bot suite and anything a player sees in a game client.
  On this branch, with Warpglow and Palebloom: 175 tests, 174 passing. `hangingGrowthFallsInUnevenCurtains` fails for
  both round 8 looks, hidden until now because the loop stopped at Waymaple: they hang 8 to 52 strands on the art
  seeds against the test's floor of 150 (their `hang-cover` is 0.18 and 0.14, against 0.55 and 0.5), and Warpglow's
  seed 42 lengths are too even (sd/mean 0.28 against 0.4). The ragged cut doesn't change either look. Both are
  settled in the entry above.
- **The preview stays apart from a live server's worlds.** Its test flags (`waycave.preview.autostart` and
  `waycave.preview.admins`) now count only when `server-ip` is a loopback address and the server folder holds a
  `waycave-throwaway-server` file, which the test suites write and a live server never has; otherwise both are ignored
  and the log says why. Loopback alone wasn't enough, since a server reached through a tunnel listens on 127.0.0.1
  too. Anyone without the preview permission is put in adventure mode in the preview worlds and gets their own mode
  back on leaving (the worlds aren't Multiverse's, so nothing else sets one, and a visitor from a creative group stayed
  creative). If another plugin, usually Multiverse after an `mv import`, loads a preview world with its own generator,
  the preview stays closed and the log names the fix. A reopened saved build is now logged. New suite
  `test/preview-multiverse.mjs`: Multiverse-Core 5.8.2 and Multiverse-Inventories 5.3.6 with two made-up groups, every
  share on. It found that Multiverse-Inventories already gives each preview world its own inventory, ender chest,
  experience and effects, so nothing crossed between groups, before or after a restart, and that Multiverse doesn't
  import the preview worlds by itself. New unit tests `PreviewFlagsTest` and `PreviewIsolationTest`. The owner's
  preview launcher must write the marker file before this reaches the branch it builds, or its autostart is ignored.
  Tested, after rebasing on main with the flat-worlds work (2026-12-08): unit tests (`./gradlew clean build`, 339
  run, none failing, 1 opt-in probe skipped); `test/preview-multiverse.mjs` 26/26 on small made-up Paper 26.3 and
  26.1.2 servers; `test/preview.mjs` without the looks file 56/56 on 26.3 (walking into the gate skipped, since bots
  can't move there) and 57/57 on 26.1.2. With the marker and loopback check taken out on purpose, 4 of the 7
  `PreviewFlagsTest` tests and the 3 no-marker checks in `test/preview-multiverse.mjs` failed on 26.3, so both catch
  its loss. Not tested: either suite on 26.2; a server-ip that isn't loopback on a server (unit tests only); a
  destination world whose own gamemode is adventure, or one where Multiverse doesn't enforce gamemodes; a real
  game client.
- **Two round 8 looks ship with the preview, Warpglow and Palebloom** (named Wartwood A and Amberhive B while they were concepts; Wartwood B and Amberhive A were dropped on the owner's choice, 2026-12-01) from a `palettes.yml` in the
  plugin's folder, with their `sig:`, `garden:` and `gates:` settings, through the new `PaletteStyle`. The looks are
  in `src/test/resources/palettes-v8-plugin.yml`, which the owner's preview launcher copies in. Their colors and light
  are as designed; the misses their design notes list still stand. The settings are shared while a cave builds, so only
  one build runs at a time. Known: two art tests for the two earlier looks fail (`bothPalettesAreLitAndGlowAlike`,
  Waymaple glow 28 against Waywillow's 38 on seed 42; `hangingGrowthFallsInUnevenCurtains`, sd/mean 0.38 against 0.4
  on seed 1), because round 8's garden and crown changes apply to every garden. Tested: 172 unit tests, 170 passing;
  `test/preview.mjs` 57/57 on 26.1.2 and 56/56 on 26.2 with the round 8 code. The bot suite builds only Waywillow and
  Waymaple, so the four new looks haven't been built on a server by a test. 26.3 wasn't rerun: the run was stopped at
  the Mac's 30 GB free-disk floor.
- **The four round 8 looks build on a server.** Their first server builds found three faults, now fixed:
  `palettes-v8-plugin.yml` carried an old copy of Waywillow and Waymaple without their `garden:`, so no Waywillow
  layout passed its walk checks (a test now holds those two to the shipped `palettes.yml`); a garden trunk named
  `mushroom_stem[axis=y]`, which the game refuses, and the half-started build then left the preview stuck as building
  (trunks now name an axis only where the block has one, and every block is read before anything is placed, so a
  refused block leaves the preview as it was); and the meadow gate ignored a look's own gate, while glow tidying turned
  a few of the cave gate's lights to rock (the meadow uses the look's gate and the cave gate is laid again after the
  dressing; a new test compares both ends for all six looks). `/cavepreview check` now also reports the lowest and mean
  block light on walkable spots, read from the game, and the signature's angle off the arrival axis. Tested: 174 unit
  tests, 172 passing (the two art tests above still fail); `test/preview.mjs` with the looks file 138/138 on 26.1.2,
  where all four looks built and checked on seeds 20261129 and 20348238 with light at least 10 everywhere walkable.
  On 26.3, the owner's preview launcher built all four looks on both seeds through `/cavepreview build`, and
  `/cavepreview check` was clean for each (light at least 10, gate ends identical, no creatures). Not tested by this
  change: the bot suite with the looks file on 26.2 and 26.3, and anything a player sees (bots can't judge looks).
- **The rejoin check can fail now.** `test/preview.mjs` checked that a player who quits inside the preview is seen
  again, which Paper does by itself, so it passed against the old jar too. It now also checks that the player starts
  at the start after quitting away from it; against commit 8db4421 that check fails (56/57) as it should. The suite
  takes `WAYCAVE_TEST_LOOKS` (a `palettes.yml` to install, then builds and checks every look on two seeds) and
  `WAYCAVE_TEST_PLUGIN_JAR`. Note for reviewers: CI's build and leak-check jobs skip draft pull requests, so a green
  draft has run no tests.

- **Hidden players come back.** Anyone hidden by the cave when they or the other player left now shows again. This
  covers the cave's crowd hiding as well as the preview.
- **The preview can't hurt anyone.** Players take no damage in the preview worlds, so a visit can't end in a death or
  lost things. Falling out of a preview world puts you back at that world's start. `/kill` still works. A rebuild is
  refused while anyone is inside. While blocks are being placed, teleports in are refused, and anyone who gets in
  another way is moved to the start when it finishes. A player who logged out inside comes back at the start. Tested: `test/preview.mjs` 57/57 on 26.1.2 and 56/56 on
  26.2, and 54/54 on 26.3 before the round 8 looks, with a check that the same damage does hurt outside the preview.
  The rejoin check also passes on the build before the hidden-player fix, so it doesn't prove that fix. Not tested in a
  real client.
- **New: the cave preview, `/cavepreview`** (admins with `waycave.preview`). A first section of the new cave, built in
  worlds of its own so the real cave is never touched: one tall cavern (peaks of 44 to 60 blocks over its lowest floor),
  a winding passage with a hidden side crevice to a second chamber, and a matched gate pair with a made-up world. Six
  palettes in `palettes.yml`, a walkable palette gallery, and rebuilds in any palette and seed. Ambient drips, motes, slow
  glows and soft sounds near players, with switches. Renders from the plan: `./gradlew previewRenders`. Tested: 13 new
  unit tests over six seeds and every palette (walking, drops, water, light, clear zones, nothing low, the dead end
  without access, seeds differ and rebuild the same, gate ends match), and `test/preview.mjs` 37/37 on 26.1.2, 36/36 on
  26.2 and 26.3 (walking into the gate only on 26.1.2). Not tested: how it looks and feels in a real client, the
  ambient sounds and particles (bots can't hear or see them), how the tab list shows a hidden player, and an access
  check that throws (the code treats it as no; not provoked in a test).

- **The preview's art pass: two palettes, Waywillow and Waymaple.** The six trial palettes are gone (their data is in
  git history). Waywillow is cool and lush: grey rock in flowing layers, moss, silver hanging moss, ferns, azaleas, glow
  lichen along cracks, froglights and sea lanterns set back in hollows, seep pools with sea pickles, small willows and a
  great glowing willow. Waymaple is warm: fine sandstone and terracotta layers with sage and teal lenses, glowing cracks
  in walls and floor, shelf fungi, a forest of glowing mushrooms, fallen leaves and an ember maple whose tiers glow from
  underneath. The two share no block at all. Light sits in the rock or in growth, never as a cube on a wall; hanging
  growth comes in uneven curtains; layers and patches are broad, so the cavern reads calm at a distance; passage walls
  are scalloped and pocketed; the crevice's niche bulges and the rockfall is a heap two or three high against a wall.
  Places nobody can reach are the most overgrown. Gates now differ in crown (arch, peak, lintel) and some carry accent
  bands. Tested: 20 preview unit tests (7 new) over six seeds, including the color balance of what you see against each
  palette's targets, walkway light within one level between the palettes (both evened to 11), visible glow within a
  quarter of each other, light from visible sources at 6 or more on average, lights set in rock, uneven strands, no
  shared blocks, and each signature at a seeded place and size; `test/preview.mjs` on 26.3. Not tested: how either looks
  in a real client (renders only), and 26.1.2 and 26.2 for this pass.

- **Wording.** No "station" or "line" in anything players read. Return gates read **Into the Waycave**, the cave's sign
  reads **Welcome to Waycave, traveler!**, and each waygate keeps its world's name. Old default text still stored in
  `config.yml`, `gates.yml` or the cave's BlueMap file is rewritten once, with a backup and a console line. Custom text
  is never touched.
- **Arrival.** Stepping out of a gate shows the world's name as a title and one chat line (`messages.arrive-*`).
- **Gate names stay clear of vines.** A new build keeps vines out of a zone round every gate place, the start chamber's
  sign and the Trails board. Vines have uneven lengths and bare stretches, and invisible light blocks keep light 9 or
  more. Over 20 made-up caves with 7 groups, vine columns fell by 72% and vine blocks by 86%. The clear zones cover more
  than half of the open cave, which is most of the drop.
- **New: `/gate clearview [preview|apply|undo]`** does the same for a cave already built. An upgrade rebuilds nothing.
- **Mob guard.** Hostile and unowned mobs from nature, eggs, spawners and breeding can't appear in the cave's world, and
  mobs sent in from another world stay where they were. It never removes or kills anything. See the README for what it
  leaves alone.
- **The cave is harm-free (D371, D381).** No damage apart from `/kill`, the void puts players back at the cave's spawn,
  hunger doesn't drop, and the world is set to adventure with hunger and PvP off at start-up (`cave.harm-free`, on by
  default). The mob guard now keeps out hostile mobs from `/summon`, other plugins and name tags too, apart from those
  marked by a plugin in `cave.hostile-mobs-from` (MobSquad and Citizens by default). New `harmfree` bot suite; the
  `quickfix` mob guard checks now expect hostile plugin mobs to be stopped.
- **A broken `config.yml` no longer drops the cave's safety (K945).** Waycave used to switch itself off, guards and all,
  while the world stayed set up as a harm-free realm. Now gates and the rest stay off, but the harm-free guard and the
  mob guard keep running and fail closed: no harm or hunger, and every hostile mob kept out, MobSquad's and NPCs
  included, whatever the file says. Only `cave.world` is still read. A YAML syntax error was already handled
  differently (Waycave runs on its built-in defaults) and is unchanged.
- **Trails board.** It already grouped worlds under chamber headings. The only change: a priced world reads "(for sale)",
  and how to buy is said once at the foot.

Tested on throwaway servers on 127.0.0.1 with made-up worlds, with bots. 140 unit tests pass (`./gradlew build`).

| Suite | 26.1.2 | 26.2 | 26.3 |
| --- | --- | --- | --- |
| `harmfree` (new, K945; 54 checks with the broken-config section) | 54/54 | 54/54 | 54/54 |
| `quickfix` | 81/81 | 81/81 | 81/81 |
| `cave` | 69/69 | 63/63 | 63/63 |
| `buymenu` | 33/33 | 33/33 | 33/33 |

These are the runs with the harm-free change. Before it, `quickfix` passed 75/75 on 26.1.2 and 26.3 and 74/74 on 26.2,
and `cave` 62/63, `buymenu` 33/33 and `arrival` with WelcomeWagon 0.7.0 30/30 on 26.3. The 26.2 and 26.3 runs of this
change were stopped because the Mac's free disk fell to the 30 GB floor. The earlier `quickfix` miss (one of 31 sampled
blocks after `/gate clearview undo`) didn't come back in three runs, and its cause is still unproven. The check now waits
for a forceloaded chunk to load and names what it finds on a miss. On 26.2 Paper refuses hostile spawns in a peaceful
world before Waycave sees them, so there the `harmfree` blocked-spawn checks pass on the world's difficulty; the MobSquad
critter (a shulker) shows the fail-closed guard on 26.2, and 26.1.2 and 26.3 show the rest. The broken-config section
fails 8 checks on the jar built from db7af83 (26.1.2). `cave` on 26.2 and 26.3 runs without walking. The test stand-in turns off GriefPrevention's fresh-spawn PvP shield so
the PvP control can land. A cave world Waycave creates is peaceful, so the game removes hostile zombies and the like
there whatever the guard decides; the `harmfree` checks for mobs let in use shulkers, which stay. Not run on this build:
`acceptance`, `surface`, `return`, `arrival`, `arrival-guard`, `handover`, `economy`, `defaults`, `fargate` and `hop`.
Bots can't use blocks or walk on 26.3, so a test-only hook reports each step into a gate and asks the server for each
kind of spawn. Not tested: portals, real eggs, dispensers or breeding, Citizens or MobSquad themselves, the arrival
title at a hand-over gate, an island post or a return from a fargate. No real client has seen any of it.

## 0.9.1

- **Return gates go on the surface.** The owner: "Should have surface gates built in in the first place". In a world with
  a sky, a gate Waycave places by itself only goes where nothing covers its footprint. A tree that grew doesn't count as
  cover: leaves the game lets decay, and the logs and bee nests among them. Leaves a player placed, logs with no such
  leaves nearby, giant mushrooms and mangrove roots do. With no surface spot there's no gate, and the console gives the
  by-hand command.
- **Never on a claim.** A return gate Waycave places never goes on anyone's GriefPrevention claim. Before, nothing asked.
  If GriefPrevention can't be asked, every spot counts as claimed, and the console says so once a minute at most.
- **Away from builds.** A spot with chests, beds, doors, planks, slabs and the like within 6 blocks is only taken when
  there's no other, and never when the walk started away from spawn.
- **Why one ended up underground.** From a spawn nobody could stand on (powder snow), the walk went straight down
  through solid ground to the first place a person could stand, which was a cave. Nothing checked for sky. Two more
  holes are closed: the walk could pass through a floor into a cave on its way to a neighbor, and the gate could be set
  up to 12 blocks above or below the ground that was walked.
- The walk now starts where a player lands at spawn, and in a world with a sky it doesn't go through doors or fence
  gates. If spawn is buried or under a roof, it starts on the ground within 32 blocks. Only the biggest patch is tried,
  and only if it's most of the surface there and at least 100 columns, so a roof, a pillar top or a ravine floor is never
  used. The roof over spawn is never part of it. Such a gate may have no walking path from spawn itself.
- **The search is bounded.** At most three walks from spawn and three over the ground, each followed by one search of
  the spots within 64 blocks, and a search is skipped when its walk is the same as the last. The no-spot message gives
  how many searches ran and how long they took.
- **A tribute's move follows the same rule.** It could pick a cave under a spot with no room on top. Now it looks for
  open sky, and with none it says there's no safe open ground near the bed and takes nothing.
- Worlds with a ceiling, indoor lobbies, the cave's own gates and gates admins place or move work as before.
- **Upgrading moves nothing.** The console warns once per start about each return gate that has something over it, and
  `/gate test` says the same.
- **New: `/gate resurface return-<world>`** moves a return gate to where a new one would go. It looks for the spot first
  and leaves the gate where it is, still linked, if there's none, so a world never loses its way back. Permission
  `waycave.admin.resurface`.
- **Fixed: `/gate addworld` no longer opens a closed world.** It wrote `enabled: true` even over an admin's
  `enabled: false`. Now it refuses a closed world and changes nothing, and leaves a listed world's entry alone.
- Fixed: `waycave.admin.station` wasn't declared, so operators had `/gate station` without being given it. It is now off
  by default like every other `/gate` node.
- Fixed: after removing a return gate, the answer told admins to run `/gate addworld` with the cave's name instead of
  the world's. A return gate placed again is also linked back to its cave gate.
- The `cave` suite accepts Wayport 0.5.1's spelling of its countdown line.

Tested on the 0.9.1 build after the review fixes, on throwaway servers on 127.0.0.1 with made-up worlds, with bots.
109 unit tests pass (`./gradlew build`); the placement rules read real blocks, so their tests are in the `surface` bot
suite. That suite runs the 0.9.0 jar first, to reproduce each cause, then upgrades the same server. Claims are real
GriefPrevention claims made by a bot. Cave runs used Posse 0.11.2, Wayport 0.5.1 and 0.4.0; `arrival` used
WelcomeWagon 0.7.0.

| Suite | 26.1.2 | 26.2 | 26.3 |
| --- | --- | --- | --- |
| `surface` | 76/76 | 76/76 | 76/76 |
| `cave` | 69/69 | 63/63 | 63/63 |
| `defaults` | 17/17 | 17/17 | 17/17 |
| `arrival` | 30/30 | 30/30 | 30/30 |
| `handover` | 28/28 | 28/28 | 19/19 |
| `return` | 53/53 | 53/53 | 50/50 |
| `acceptance` | 166/169 | not run | not run |

Fewer checks run on 26.2 and 26.3 because a bot that moves behind ViaVersion is disconnected there, so walking checks
are skipped, and bots can't use blocks on 26.3. The worst case for the search, every spot within 64 blocks passing
everything but a claim, took one search and 400 to 426 ms in one tick; it runs only when a gate is placed or
resurfaced. The three `acceptance` misses are the same as before:
creative permissions, portals and BlueMap's first render, which need a real server.

Not tested: any real game client; where the rules put a gate on real terrain; walking through gates on 26.2 and 26.3
(`acceptance` needs it, so it stays on 26.1.2); `buymenu`, `economy`, `fargate`, `hop` and `arrival-guard`, which this
change doesn't touch; settling for a spot near a build when there's no other; a ravine floor or pillar top built as a
world; giant mushrooms, bee nests and mangrove roots as cover; cover made of water, lava or glass.

## 0.9.0

- **The gate to another server is back, through Wayport's API (D301).** With Wayport 0.5.0 or newer installed and
  running, the start chamber has its gate. Waycave asks Wayport's API about each player, and Wayport answers from that
  player's own `wayport.use` and its own config. A player Wayport allows sees the gate, walks in, is told to stand still
  (`messages.wayport-enter`), and once they have stopped Wayport counts down and sends them. Waycave runs no command and
  lends no rights.
- **Fails closed.** No Wayport, a Wayport that is off, one older than 0.5.0, an API older than version 1, a Wayport that
  isn't set up, or any answer other than a plain yes: the gate is shown to nobody and sends nobody. A player Wayport
  doesn't allow is sent no gate and gets no message at the place it stands.
- Wayport's API is looked up from the server's services manager for every answer and never kept, so a Wayport that was
  disabled or replaced a moment ago is not called and its last yes is not reused.
- A visit starts only by walking in, and Wayport is asked once per visit, so a canceled trip doesn't restart until the
  player steps out and back in, and a player who logs in inside the gate isn't sent anywhere.
- Removed `wayport.command` and `wayport.permission` from `config.yml`: who may use the gate is Wayport's to say. Only
  `wayport.label` is left. `/gate test wayport <player>` says when Wayport is missing, too old or says no.

Tested, on the 0.9.0 build, on throwaway servers on 127.0.0.1 with made-up worlds, Posse 0.11.0, WelcomeWagon 0.7.0,
EssentialsX 2.22.0, Wayport 0.4.0 (no API) and Wayport 0.5.0: 107 unit tests pass (`./gradlew build`), 15 of them new in
`WayportLinkTest`.

| Suite | 26.1.2 | 26.2 | 26.3 |
| --- | --- | --- | --- |
| `cave` | 69/69 | 63/63 | 63/63 |
| `buymenu` | not run | not run | 33/33 |
| `economy` | not run | not run | 10/10 |
| `defaults` | not run | not run | 17/17 |
| `return` | not run | not run | 50/50 |
| `arrival` | not run | not run | 30/30 |
| `arrival-guard` | not run | not run | 18/18 |
| `handover` | not run | not run | 19/19 |
| `fargate` | 22/22 | can't run | can't run |
| `hop` | 12/12 | can't run | can't run |
| `acceptance` | 166/169 | can't run | can't run |

`fargate`, `hop` and `acceptance` need bots that walk, which Paper 26.2 and 26.3 disconnect. The three `acceptance`
misses are the same as on 0.8.0: they need a real server's creative permissions, portals and BlueMap's first render.

Every Wayport gate check passes on all three versions: no gate with no Wayport or with 0.4.0, none shown while Wayport
isn't set up, a player holding only `wayport.use` is sent the gate and transferred by Wayport, a player without it at
the same spot is sent nothing, told nothing and goes nowhere, and no command is run. The bot walks in on 26.1.2; on 26.2
and 26.3 a test-only hook reports the step.

Two older `cave` checks are flaky, and neither is about this gate. "and so is its gate" (a lost world's gate: the server
says hidden, the bot still lists the entities) missed in two of four runs on 26.1.2 during this work, and misses on
0.8.0 as well (one run of `main` on 26.1.2, 46/47). "bob, on the same spot, sees none of it where her trail ends" missed
once on 26.3 and once on 26.2 in ten runs and passed on the rerun; each run builds a different cave, and the check counts
trail blocks within two blocks of a spot the kids' own trail can pass. Both need their own fix.

Not tested: a real game client at the gate; a full trip to a second server from this gate (the bots record the transfer
packet; Wayport's own suites cover the arrival).

## 0.8.0, the buying menu

- **Buying menu (D284).** Players buy a gate by clicking the Trails board, not by typing `/buygate`. A priced world reads
  "(for sale: click the board)". Right or left click opens a menu of the gates they could buy, with price and balance;
  clicking one asks "Buy it?"; a second click on Yes buys it. The same offers are said in chat, each with a name to click,
  for screen readers. Locked gates now say "Buy it at the Trails board". `/buygate` stays as the hidden fallback.
- **Fails closed.** Nothing is offered or bought for a world the player has no visible gate to (so a child never buys
  another group's gate, by the menu or by `/buygate`, which now refuses it too), for a price in money with no Vault and
  economy plugin, or without `waycave.buy`. A second purchase can't start while one is still being granted.
- New messages `buy-menu-*` in `config.yml`; the `gate-locked` message and the gate label changed. Nothing bumped.

Tested: 92 unit tests pass (10 new, in `BuyMenuTest`). The new `buymenu` bot suite is in the test run notes of the PR. Not
tested: a real game client (how the menu looks and reads, the chat names being clicked, which uses a callback); the
`acceptance` and `economy` suites after this change; a board with more than 54 things for sale.

## 0.8.0

Waystation is now Waycave, rebuilt as a cave (K649, D194, D196). Not on any live server.

- **Renamed.** Plugin, jar, `rootProject.name`, package (`com.extantape.waycave`), permissions (`waycave.*`),
  `WaycaveAccessEvent`, `WaycaveHandOverEvent`, the data folder and the world (`waycave`). No old names, commands,
  permissions or folder copies are kept. The upgrade steps are in the README ("Upgrading from Waystation").
- **The cave.** A generated cave replaces the station: a start chamber, a chamber for each world group and side chambers
  with pools and groves, joined by winding tunnels. Planned once from a seed and saved in `cave.yml`; a new group grows a
  new chamber and nothing already built moves. Checked as a plan and again over the real blocks: every chamber and gate
  place can be walked to, or nothing is built into use. Lit by glowing berry vines to at least light 9.
- **Trails.** Moss carpet edged with glow lichen from the start chamber to each gate a player can use, sent to that
  player only.
- **Who sees whom.** In the cave, players see each other only where Posse allows, and nobody does without Posse.
- **Arrival** at the end of the last trail, or in the start chamber when that gate is gone, unusable or unsafe.
- **Trails board** replaces the Departures Board. A world a player lost access to reads (trail closed).
- **Wayport gate**: built, then switched off for 0.8.0 (see below).
- **Players don't type (D284).** The welcome, the escape messages and `/waygate` no longer teach commands. `/cave`
  (was `/station`), `/waygate` and `/return` stay as hidden fallbacks. `/buygate` is still typed.
- Removed: `/gate enlarge` and `waycave.admin.enlarge`, the floor plans, `cave.spacing`, `cave.aisle`, `cave.slots`, the
  wall map (off by default), and `station.mjs`.
- Changed defaults: `cave.y` 64, `cave.tile-depth` 0, `wall-map.enabled` false, `escape.command` `cave`.

Posse, not Mayor (D295, 2026-11-25): the cave crowd asks the plugin named `Posse`, the dependency and the circle nodes
(`posse.circle.*`) follow, and no old name is read. With no Posse, nobody in the cave sees anyone (unit test, and the
`cave` suite's run without it).

Tested, on throwaway servers on 127.0.0.1 with made-up worlds, Paper 26.1.2, 26.2 and 26.3, with Posse 0.11.0, Wayport
0.4.0, WelcomeWagon 0.7.0 and EssentialsX 2.22.0: unit tests pass (`./gradlew build`).

| Suite | 26.1.2 | 26.2 | 26.3 |
| --- | --- | --- | --- |
| `cave` | 47/47 | 42/42 | 42/42 |
| `buymenu` | 33/33 | 33/33 | 33/33 |
| `economy` | 10/10 | 10/10 | 10/10 |
| `defaults` | 17/17 | 17/17 | 17/17 |
| `return` | 53/53 | 53/53 | 50/50 |
| `arrival` | 30/30 | 30/30 | 30/30 |
| `arrival-guard` | 18/18 | 18/18 | 18/18 |
| `handover` | 28/28 | 28/28 | 19/19 |
| `acceptance` | 166/169 | not run | not run |
| `fargate` | 22/22 | not run | not run |
| `hop` | 12/12 | not run | not run |

- **Wayport gate off (D301).** Wayport 0.4.0 made `/wayport` admin-only, so the cave's gate to another server did nothing
  for players. It is hidden from everyone in 0.8.0 and Waycave never runs `/wayport` with borrowed rights. The `cave` suite
  checks that nobody sees it, even a player holding `wayport.use` and `wayport.admin`. It returns when Wayport has an API.
- `acceptance` 166/169: the three that remain depend on what the small made-up copy lacks: vanilla `/tp` in creative,
  nether portals and BlueMap's first render (the same three as before the cave).
- On 26.2 and 26.3 the bots stand still, so those runs skip the checks that walk (arrival, the walks in
  `handover`). `acceptance`, `fargate` and `hop` walk through gates and stay on 26.1.2.
- The older suites were brought up to the cave: chambers instead of platforms, `/cave`, operator checks on the cave floor
  read from the server, the Departures Board and wall map checks dropped (gone), `fargate` checks that its destination
  answers, `economy` runs with still bots on 26.3.
- Not tested: a real game client; an upgrade of a real install (the live install step is rehearsed on a made-up server, 24 checks pass, outside this repo); trails after a chunk reload. The 26.2 and 26.3 `cave` runs are on the final jar; the other suites there ran on the jar before the Wayport gate was switched off, which touches nothing they check.
