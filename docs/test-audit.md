# Test audit

What Waycave (called Waystation before 0.8.0) promises, and the tests that prove it. Newest first.

## 2026-12-17: Multiverse change notice (K1179, 0.14.0)

- Promise: when Multiverse adds, removes or regroups a world, the console and every online admin are told what changed and that `/gate relayout` checks again; `/gate relayout` reads the groups from disk first.
- Covered: `StationChangesTest` (5 tests) for the wording; bot: `handover.mjs` (console line for a world made mid-run, one line per change, `/gate relayout` answers Done), 32 of 32 on Paper 26.1.2.
- Gaps skipped (and why): the chat line to an online admin (the bot isn't an admin; a one-line loop over permissions); Paper 26.2 and 26.3.

## 2026-12-07: flat worlds for building (K1126, 0.14.0)

| Promise | Covered by |
| --- | --- |
| `flat-worlds.worlds` patterns pick the worlds, case doesn't matter, the cave never counts, an empty list means none | `FlatWorldsTest` (3 tests); bot: `flatworlds.mjs` startup listing names only the four `*flatlands` worlds |
| A missing or broken list still keeps the default flat worlds mob-free (fails closed) | `FlatWorldsTest.aBrokenConfigStillKeepsTheFlatWorldsMobFree` |
| The shipped config lists `*flatlands` and has both player messages | `FlatWorldsTest.theShippedConfigListsFlatlandsAndTheMessagesAreThere`; `WordingTest`, `ReadabilityTest` |
| The spawning gamerules are off in every flat world, at startup and for a world made later; a world that isn't flat keeps them | bot: `flatworlds.mjs` (7 rules in `kids_flatlands`, `spawn_mobs` in a new world, `spawner_blocks_work` control in `survival`) |
| No mob spawns by any route (natural, egg, breeding, spawner, command, plugin, tamed, named, Mobbit, NPC, thrown egg, slime split, golem), a real spawner and `/summon` make nothing, each with a control outside | bot: `flatworlds.mjs` (13 routes, both ways, plus the real spawner and `/summon`) |
| Armor stands and text displays are still allowed | bot: `flatworlds.mjs` |
| No mob arrives from another world: wild, hostile, tamed, Mobbit and another plugin's, each left alive where it was; a control arrives elsewhere | bot: `flatworlds.mjs` |
| Mobs already there when a world is listed or a far chunk loads: hostile and ownerless mobs (other plugins' included) are cleared, counted, and drop what they held or wore | `FlatWorldsTest` (fate tests); bot: `flatworlds.mjs` (near and far chunks). Drops: no test, as no bot case gives a cleared mob an item yet |
| A named mob is never deleted, hostile or not; a mob on a lead, trusting or liked stays (only a tamed owner counts) | `FlatWorldsTest.aNamedMobIsNeverDeletedEvenWhenHostile`, `aPetWhoseOwnerIsUnknownStaysAndIsNeverCleared`; bot: named pig stays |
| A tamed pet goes only to a spot that is safe at the moment of the move, in order: beside the owner, last place, respawn point, main spawn, nudged up to three blocks; if none is safe it stays and is logged | `FlatWorldsTest.aPetGoesToTheFirstPlaceThatIsSafeNowInOrder`; bot: alice's cat to her last place, a never-seen owner's cat and wolf to the lobby spawn, alive (88/88 on 26.1.2 and 26.2, 81/81 on 26.3, jar a14c901, 2026-12-07) |
| The owner is told only after the pet arrives; a failed move is retried quietly, capped at three tries | `FlatWorldsTest.aFailedMoveIsTriedAFewTimesThenLeft`; bot: alice's chat line after the move (passing on 26.1.2, 26.2 and 26.3, jar a14c901). A failed teleport isn't forced in any test |
| Logs name the kind of mob, the world and the outcome only, no player, pet name or coordinates | bot: `flatworlds.mjs` "naming no player and no place" (passing on 26.1.2, 26.2 and 26.3, jar a14c901) |
| An NPC stays and is logged; a Mobbit's body goes and Mobbits returns it to the Wayhaven; nothing that might be someone's is deleted | `FlatWorldsTest`; bot: `flatworlds.mjs` |
| A wrongly typed `flat-worlds.worlds` (one name, a number, a section, a list with a non-name) uses the default with one warning; `[]` means none; missing means the default | `SettingsFlatWorldsTest` (4 tests) |
| A config.yml Waycave can't use still keeps flat worlds mob-free (fail-closed registration) | `FlatWorldsTest.aBrokenConfigStillKeepsTheFlatWorldsMobFree`; bot: `flatworlds.mjs` corrupt config.yml case (passing on 26.1.2, 26.2 and 26.3, jar a14c901) |
| The Mobbits-home line isn't dropped because a different flat-world line went out in the last few seconds | `FlatWorldsTest.oneLineNeverHidesADifferentOne` |
| Mobbits never come out in or follow anyone into a flat world, by a Waygate or a plain teleport, with one kind message; they come back outside; a control comes out elsewhere | bot: `flatworlds.mjs` with the real Mobbits jar |
| The line to Mobbits fails closed: an old, missing or throwing Mobbits is left alone or reads as no Mobbits out | `FlatWorldsTest` (3 tests) |
| The ground is breakable and buildable away from the Waygate, and not in front of it | bot: `flatworlds.mjs` (dig and place, both places) |
| A spawn egg makes nothing and says why; it works in a world that isn't flat | bot: `flatworlds.mjs` |
| Waycave's generator makes bedrock, two dirt and grass, air above, and nothing else | `FlatWorldsTest` (2 tests); bot: `flatworlds.mjs` with `mv create ... --generator Waycave` |
| No structure generates in new ground of a flat world; the same seed outside does get a village | bot: `flatworlds.mjs` (village counted from a spectator bot) |
| Always creative in a flat world: on arrival, on joining, a change out refused, keepmode holders keep theirs, and the next world's own mode applies on leaving | `FlatPlayTest` (modes, refusals, leaving); bot: `flatworlds.mjs` Playing section, with a control outside |
| No player hurts another in a flat world: blow, arrow, trident, thrown potion, TNT, even with PvP on in Multiverse; a control blow hurts outside | `FlatPlayTest` (hits, effects); bot: 5 hits at health 20 plus the control. Set on fire by an entity, splash, cloud and tipped arrow effects: unit only, as bots can't trigger them |
| The bedrock floor stays: no break in creative, no explosion, no piston; the same bedrock breaks outside | `FlatPlayTest` (floor, generator's bedrock at the bottom); bot: break, TNT, piston, each with a control. Burning and mob changes: no bot test |

- Fixed while testing: `Server.count` in `test/harness.mjs` read only a lower-case `count:`, and 26.1.2 says `Count:`, so it
  always gave 0 there. Checks expecting none passed without looking. The `quickfix` cave-spawner check was one of them;
  rerun on 26.1.2 on 2026-12-07, it passes, and the whole `quickfix` suite passed 81 of 81 there with a 1800 second
  limit (jar a14c901, upgrading from the v0.9.1 release jar).
- Bot runs of this version, all on 2026-12-07 on small made-up servers, with the Waycave jar built from a14c901 (21:31)
  and the real `Mobbits-0.14.0.jar` (15:55, a3f5f6a's sources): `flatworlds` 88/88 on Paper 26.1.2 and on 26.2, 81/81
  on 26.3 (bots through ViaBackwards on 26.2 and 26.3, not walking; block checks skipped on 26.3).
- Playing rules (creative, no PvP, bedrock floor), jar built 23:09 from these sources on 7ae9877: 327 unit tests,
  `flatworlds` 109/109 on 26.1.2 and on 26.2 (not walking) on 2026-12-07. 26.3 ran 99/100: the control that a blow hurts a bot outside flat worlds failed (health stayed 20 after damage, checked with plain damage, a repeat blow and a wait; bot is in survival, not invulnerable), so the five no-damage checks on 26.3 pass vacuously and are covered only by 26.1.2, 26.2 and the unit tests. Probed 2026-12-08: the server answers every damage command, even out-of-world, with 'Target is invulnerable to the given damage type', in a world that isn't flat, where Waycave cancels only entity blows and block explosions. The bot can't be hurt on 26.3; the cause is on the bot or server side, not Waycave. The cave's handling of
  creative from a flat world has no bot test, because Multiverse's enforced mode hides it there.
- Gaps skipped (and why): a real client, which bots can't show; Citizens itself, whose mark the hook imitates; the block
  checks on 26.3, where bots can't use blocks; a world taken off the list, which only leaves the gamerules off and is logged; a cleared mob's drops, as no bot case
  gives a cleared mob an item yet; a failed move and its retries, as no test forces a failed teleport; an offline owner joining to read
  the queued line and a respawn point as the landing, which the unit test for the order covers but no bot does.

## 2026-12-05: look command and a server's own looks (K975, unreleased)

| Promise | Covered by |
| --- | --- |
| The six shipped looks load from `palettes.yml` with no problems, with their gates and signature trees | `LooksTest.theShippedSixLoadWithNoFolderAndNoProblems` |
| A `.yml` file in the `palettes` folder adds a look, named with its file; files load in name order; other files and hidden files are ignored | `LooksTest` (3 tests); bot: `look.mjs` list and reload |
| A look naming a block off the safe lists is refused whole, with its file, and never stops the others | `LooksTest.anUnsafeBlockRefusesThatLookOnly`; bot: `look.mjs` (list, `rebuild dry`, `look <id>`) |
| Unsafe or malformed `sig:` and `gates:` entries are refused; a block state may only set the axis | `LooksTest.anUnsafeSignatureTreeIsRefused`, `anUnsafeGateIsRefused`, `anAxisOnASafeBlockIsFine` |
| A duplicate id keeps the first and names it; `list` and `reload` can't be ids; a file can't give gates to another file's look | `LooksTest` (3 tests) |
| Broken YAML, a file that isn't a set of keys, an empty file and a missing `palettes.yml` are problems, never a crash | `LooksTest.brokenYamlRefusesTheWholeFile`, `aMissingShippedFileIsAProblemNotAThrow` |
| `waycave.admin` and `waycave.admin.rebuild` don't grant `/gate look`; `waycave.admin.look` does; the console always can | `CaveRebuildTest.waycaveAdminAloneCantChangeTheLook`; bot: `look.mjs` |
| The node is declared, off by default | `AdminCommandTest.everySubcommandNodeIsDeclaredOffByDefault` |
| Switching refuses with no rebuilt cave, the same look, an unknown look (listing the looks) and a refused look (saying why) | `CaveRebuildTest` (3 tests); bot: `look.mjs`, with no file changed |
| A rebuild needs a named look that loaded; a look no file gives refuses | `PreflightTest.refusesEachBadFact` |
| A server's own look switches in, and every block and gate checks out | bot: `look.mjs` |

- Gaps skipped (and why): the tab completion list, which only reads the last ids; switching with players on and in a real
  client, which bots can't show; the preview's use of the folder, since it calls the same `Looks.load` the tests cover.

## 2026-12-04: MobSquad renamed Mobbits (D461, K899, 0.13.0)

- Promise: hostile mobs from the chosen plugins never get into the cave, and the default list names Mobbits by its new namespace `mobbits`.
- Covered: `MobGuardTest.theDefaultChosenPluginsAreMobbitsAndCitizens` reads the shipped `config.yml`; `MobGuardTest` and `CaveSafetyTest` use a `mobbits` key for the chosen-plugin cases.
- Also covered: the `harmfree` (54 of 54) and `quickfix` (81 of 81) bot suites, rerun on Paper 26.3, 26.2 and 26.1.2 at 13373bd with the stand-in carrying the `mobbits` mark.
- Gaps skipped (and why): the other bot suites, since the change doesn't touch them; the real Mobbits and Citizens plugins, whose marks the test hook imitates.

## 2026-12-02: cave rebuild command (K986, unreleased)

| Promise | Covered by |
| --- | --- |
| A rebuild runs only when every fact is good; each bad fact refuses with its reason; unknown is a refusal | `PreflightTest` (6 tests) |
| Disk must hold twice the backup plus 512 MB | `PreflightTest.diskMustHoldTwiceTheBackupAndAMargin` |
| The backup reads back exactly; a changed, swapped, cut-short, padded or foreign file is refused | `SnapshotTest` (11 tests) |
| Every gate gets a safe place in all six looks, or none does, at the largest shipped gate size (3x5, read from `config.yml`) and in three groupings | `GateSitesTest.everyShippedLookPlacesAll31GatesSafely`, `theSizeIsTheLargestShippedLook`, `refusesWhenThereIsNoRoomForEveryGate` |
| Duplicate ids, impossible sizes and a plan with no spawn refuse | `GateSitesTest.refusesTwoGatesWithOneIdAndAnImpossibleSize`, `refusesALayoutWithNoSpawn` |
| The check after a swap refuses a blocked gate and names differing blocks | `GateSitesTest.theCheckAfterASwapRefusesAGateWhoseFloorIsBlocked`, `theBlockCheckNamesWhatDiffers` |
| The hidden passage is sealed, or the rebuild refuses | `LivePlanTest` (5 tests) |
| A block outside the old cave in the box refuses, named; unreadable refuses; height limits refuse | `BoxCheckTest` (6 tests); bot: `rebuild.mjs` foreign block |
| cave.yml's rebuild record reads back exactly; anything missing or malformed makes it unreadable | `SeededTest` (3 tests) |
| `waycave.admin` alone can't rebuild; the rebuild node can | `CaveRebuildTest` (3 tests); bot: `rebuild.mjs` |
| Rebuild settings refuse unknown words; defaults match the design note | `CaveRebuildTest` (3 tests) |
| Undo window: 0 is always, past it refuses, unreadable or future dates refuse, a cut-short rebuild always undoes | `CaveRebuildTest` (6 tests) |
| Apply refuses a dry run older than 15 minutes, or dated ahead of the clock | `CaveRebuildTest.aDryRunIsGoodForFifteenMinutesAndNoLonger` |
| Apply refuses when `gates.yml` or `cave.yml` changed, or can't be read | `CaveRebuildTest.applyRefusesWhenGatesYmlOrCaveYmlChanged` |
| Apply refuses when one block in the box changed since the dry run | `CaveRebuildTest.applyRefusesWhenOneBlockInTheBoxChanged` |
| A block with contents in the box refuses the dry run, named with its place | `CaveRebuildTest` (3 tests); bot: `rebuild.mjs` chest |
| The journal is on disk before blocks move, stays until the gates pass, and survives a restart | `CaveJournalTest` (3 tests) |
| A cut-short rebuild refuses a second rebuild and the cave build | `CaveJournalTest.aSecondRebuildCantStartOverAJournal`, `ensureBuiltRefusesOverACutShortRebuild`, `finishWithoutAJournalOrASeededCaveRefuses` |
| The cave is closed while blocks move, after a cut-short rebuild and after a failed put-back; open during a dry run | `CaveRebuildTest` (2 tests), `CaveJournalTest` |
| While closed, nobody arrives from another world; with nowhere else to go they're kicked | `CaveRebuildTest` (4 guard tests, the rule all three handlers use) |
| A dry run changes no block or file | bot: `rebuild.mjs` (marker block, both files, no backup folder) |
| Apply refuses without a dry run, after a refused one, a second time, and with a player inside | bot: `rebuild.mjs` |
| Apply builds, and every gate stands at its checked place | bot: `rebuild.mjs` |
| A changed backup makes undo refuse and change nothing | bot: `rebuild.mjs` |
| Undo puts back every block and the old gates | bot: `rebuild.mjs` (plugin's own full compare, marker, 111 samples against the backup file, gate list) |

| A failed block check puts the old cave back by itself, and it opens again | bot: `rebuild-fail.mjs` (test fault `verify`) |
| A throw while placing stops once, is logged once, and the put-back runs | bot: `rebuild-fail.mjs` (test fault `place`) |
| A put-back that fails partway keeps the cave closed (teleport refused, status cut short) until undo restores it | bot: `rebuild-fail.mjs` (`verify,putback`) |
| An undo that fails partway keeps the cave closed; a second undo restores it | bot: `rebuild-fail.mjs` (`restore-place`) |
| A server stopped partway through apply comes back closed, isn't built over, and undo restores every block | bot: `rebuild-fail.mjs` (`slow`, stop, start; samples against the backup file, gate list) |
| Test faults can't be reached from a live server: they need the test-only plugin as well as a JVM property | `CaveRebuildTest` (2 tests: the property's parsing, no shipped file names it or the plugin); bot: `rebuild.mjs` runs with the property set and no plugin, and passes with no fault fired |
| Undo writes its journal before its first block; a stop mid-undo restarts closed and a second undo picks up the same backup | `CaveJournalTest.undoOfAFinishedRebuildWritesItsJournalBeforeAnyBlockMoves`; bot: `rebuild-fail.mjs` (`slow`, undo, stop, start, teleport refused, second undo, `.pre-undo` copies present) |
| An unreadable cave.yml keeps the cave closed and refuses undo's journal | `CaveJournalTest.undoRefusesWhenCaveYmlCantBeRead` |
| An entity the backup would lose (pet, leashed or named mob, frame, armor stand, boat) refuses the dry run, named; despawning mobs and players don't | `CaveRebuildTest` (2 tests); bot: `rebuild.mjs` armor stand |
| Undo counts the gates it will drop | `CaveRebuildTest.undoCountsTheGatesItWillDrop` |
| An arrival in the cave at a spot that isn't safe goes to the cave spawn; spectators don't | `CaveRebuildTest.unsafeArrivalsInTheCaveGoToItsSpawn`; bot: `rebuild.mjs` (tp from the lobby into rock) |
| The closed cave sends people to their own respawn point or the main world, never another world; else kick | `CaveRebuildTest.theClosedCaveSendsPeopleHomeOrToTheMainWorldNeverElsewhere` |

Gaps: the kick with no other world (the bot server always has one), the join and respawn guards as wired (the teleport
guard is now bot-tested in the closed cave; the shared rule all three use is unit-tested), and a bot walking through a
rebuilt gate (26.1.2 only). Added 2026-12-02 after review: the expiry, file and box fingerprint tests, the journal
tests, the guard rule, blocks with contents, and gate places at 3x5. Added later the same day: the test faults and
`rebuild-fail.mjs`, which close the gaps for the automatic put-back, a put-back or undo failing partway, a throw in the
place timer and a stop partway through apply. Skipped as overkill: `CaveRebuild`'s chunk tickets and batching, which
the bot run exercises end to end. Added after the safety and QA reviews the same evening: undo's journal and its
mid-undo stop, the unreadable cave.yml, entities, the gate drop count, unsafe arrivals and where the closed cave sends
people. Still gaps: the 25 ms tick budget and the fargate return check (both need a real server under load or a second
server; the rehearsal measures the first), a step throwing where no code expected it (no fault reaches those spots),
and the folder flush, which is best effort and only checked not to throw.

## 2026-12-01: four round 8 looks, two as picked and two with full curtains (0.10.0, not released)

| Promise | Covered by |
| --- | --- |
| Six shipped looks, all valid, with their plain labels | `theShippedPalettesAreWaywillowWaymapleAndTheFourRound8Looks` |
| Each full-curtain look is its original with `hang-cover` 0.5, same gates, three worlds | `eachFullCurtainLookIsItsOriginalWithThickerCurtains` |
| Ids may join words with a hyphen, never start with one | `aPaletteIdMayJoinWordsWithAHyphenButNotStartWithOne` |
| Curtains uneven in every look; sparse looks held to a floor scaled to their cover, never under 8 | `hangingGrowthFallsInUnevenCurtains`, `theStrandFloorScalesOnlyForSparseLooks` |
| Color balance for every look whose aims the census reads (Waywillow, Waymaple); the skipped looks are held to the reason | `eachPaletteShowsItsColorBalance` |
| The plugin's copies of the looks build like the concept renders | `thePluginBuildsEachConceptLikeTheRenders` (now six) |

Gaps: the four round 8 looks' color aims aren't checked, because the census files their warped, cherry and round 8
plant blocks as "other" (Warpglow's green aim gets 0 to 1 percent, Palebloom's pale is over the 55 cap); they need new
aims or a census for round 8 blocks. `CavePreviewTest` builds every look without the garden, sig and gate style the
server applies; the concept tests build the round 8 looks with it. A one-off probe with the style applied gave the same
curtain results except Palebloom (16 to 23 strands, unevenness 0.41 to 0.73). Palebloom seed 1 hangs exactly 8
strands, the floor, so a small generation change there can turn the test red.

## 2026-11-29: the preview's art pass (0.10.0, not released)

| Promise | Covered by |
| --- | --- |
| Exactly two palettes, Waywillow and Waymaple, both valid | `theShippedPalettesAreWaywillowAndWaymaple` |
| An unsafe plant, hanging block or unknown signature refuses the palette whole | `anUnsafePlantOrFeatureIsRefusedWhole` |
| The palettes share no block, light sources included | `thePalettesShareNoBlocksAndNoLightSources` (three seeds) |
| Each palette's visible color balance is within 10 points of its targets, nothing over 55 percent | `eachPaletteShowsItsColorBalance` |
| Walkway light within one level, light from visible sources within 1.5 and at least 6, visible glow within a quarter | `bothPalettesAreLitAndGlowAlike` |
| Lights sit in the rock: under 10 percent with three or more open faces | `lightsSitInTheRockNotOnIt` |
| Hanging growth in uneven curtains | `hangingGrowthFallsInUnevenCurtains` |
| Each palette grows its signature, at a seeded place and size | `eachPaletteGrowsItsSignatureFeatureAtASeededPlaceAndSize` |
| Safety with the new growth, features, scoops, seep pools and seams: walking, drops, traps, light 9, clear zones, nothing low, the dead end | the existing tests, now over both palettes and six seeds; `test/preview.mjs` on 26.3 |

Gaps: the look itself (renders only, no real client yet); 26.1.2 and 26.2 weren't rerun for this pass; the census
measures faces next to open space, not what a player sees from a spot. Skipped as overkill: per-block family lookups
(the balance test covers them).

## 2026-11-29: the cave preview (0.10.0, not released)

| Promise | Test |
| --- | --- |
| Every target (gate, welcome sign, passage mouth, second chamber) can be walked to with steps of one | unit `everyPlaceThatMattersIsReachableOnFoot` (6 seeds x 6 palettes); bots: `check` on the built world |
| No drop of two or more beside anywhere a player can reach, jumping included | unit `noDropsOfTwoOrMoreAndNoTraps`; bots: `check` |
| Water one deep at most, no lava, magma, powder snow, floor spikes or spawners | same |
| Light 9 or more on every reachable spot | unit (the plan's own light count); bots: `check` reads the server's light engine |
| Nothing hangs in the gate's or labels' clear zones | unit `gatesAndLabelsHaveClearZones`; bots: `check` |
| Nothing low: six open blocks over every walkable spot, the cavern peaks at 44 to 60 | unit `nothingIsLowAndTheCavernIsTall`; bots: peak |
| Without access, the rockfall is a dead end and nothing past it can be reached | unit `withoutAccess...`; bots: the fake rock is sent, the teleport is refused, a player found past it is moved back |
| A player with access is hidden from one without only after turning out of sight, and seen again on return | bots, five positions with two viewers |
| Both gate ends hold identical block data; signatures are unique per world | unit `gateSignatures...`, `theGateIsThreeLayersDeep...`; bots: 189 cells compared |
| Labels: "Welcome to Waycave, traveler!", the world's name, "Into the Waycave"; arrival title | bots (title by walking, 26.1.2 only) |
| No creatures in the preview worlds, even by /summon | bots |
| Palettes refuse unsafe blocks whole; six ship and all are valid | unit `aPaletteWithAnUnsafeBlockIsRefusedWhole`, `theShippedPalettes...` |
| Same seed rebuilds identically; two seeds differ clearly; palette changes material, not shape | unit |
| The gallery shows every palette with a sign, lit, with no drops | unit `theGalleryShowsEveryPaletteWithASign` |

Gaps, and why: the ambient sounds and particles, the slow glows and the tab list while a player is hidden have no bot
test (bots can't hear, and seeing particles needs a real client); they go on the real-client list. An access check that
throws is handled as no in code but not provoked in a test (it needs a broken permissions plugin). Walking into the
gate is bot-tested on 26.1.2 only.

## 2026-12-01: the harm-free cave (0.10.0, not released, K945)

| Promise | Proved by |
| --- | --- |
| No damage of any kind in the cave apart from `/kill` | unit `CaveHavenTest` (every damage cause); `harmfree`: generic, fall, lava, fire, drowning, magic, a mob's attack, an explosion and a hit from another player, with generic damage and a player's hit outside the cave as the controls |
| `/kill` still works in the cave | `harmfree` |
| The void puts a player back at the cave's spawn, unhurt | `harmfree` |
| Hunger doesn't drop in the cave, even with the hunger effect | unit `CaveHavenTest`; `harmfree`, with the same effect outside as the control |
| At start-up a cave left in survival is set to adventure, hunger off and PvP off, and the console says so | `harmfree` (a cave world saved in survival with hunger and PvP on) |
| Survival players are switched to adventure in the cave and back on the way out to a survival world; others are left alone | `harmfree` |
| No hostile mob appears in the cave however it is made: `/summon`, another plugin, a name tag, an unknown reason | unit `MobGuardTest`; `harmfree` judges by whether the server spawned the mob at all, with the same spawns outside the cave as the control; `quickfix` |
| Hostile mobs marked by a plugin in `cave.hostile-mobs-from` (MobSquad, Citizens) are let in and can arrive by teleport | unit `MobGuardTest`; `harmfree` (shulkers, which a peaceful world keeps) |
| `cave.harm-free: false` leaves damage, hunger and the world's settings alone | `harmfree` |
| A `config.yml` Waycave can't use keeps the cave harm-free and every hostile mob out, even with `harm-free: false` in the file; it fails closed | unit `CaveSafetyTest`; `harmfree` "A broken config.yml keeps the cave safe" (damage, hunger, a commanded zombie, a MobSquad critter and a zombie sent in, each with a control outside), which fails on db7af83 |

Gaps, and why: real MobSquad and Citizens aren't installed (their marks are imitated by the test hook); a cave world
Waycave creates is peaceful, so the game removes hostile zombies and the like a tick after they spawn there, and the
"let in" checks use shulkers, which stay; a wither, thorns and a real fall from a height aren't staged (the same cause rule covers
them, unit tested); no real client. The test stand-in turns off GriefPrevention's fresh-spawn PvP shield, so the PvP control
outside the cave can land.

## 2026-11-29: quick fixes (0.10.0, not released)

| Promise | Proved by |
| --- | --- |
| No "station" or "line" in shipped text players read | unit `noShippedTextPlayersReadSaysStationOrLine` (config.yml values) |
| Old default wording is rewritten once with backups; custom text is untouched | unit `WordingTest`; `quickfix`, upgrading a server 0.9.1 built |
| An upgrade never rebuilds the cave | `quickfix` (no build line, cave.yml unchanged); unit `anExistingPlanIsUnchangedSoAnUpgradeNeverRebuildsTheCave` |
| Stepping out of a gate shows one title and one chat line; no trip, no message | `quickfix`, with a refused player and a command teleport as controls |
| No vine in any clear zone | unit over 60 seeds; `quickfix` reads the blocks the player's game holds, new cave and cleared old cave, with the old cave as control |
| Light 9 or more on every walkable block | unit (model); `quickfix` reads the server's own light, new cave and after clearview |
| A dry run changes nothing; undo restores | `quickfix`; unit `ClearViewTest` for the plan and record |
| The mob guard blocks what it should and never removes or blocks anything protected | unit `MobGuardTest`; `quickfix`: real spawns announced by the test hook with each reason, one real spawner block, `/execute ... tp` arrivals, a wait of over a minute, and the same spawns outside the cave as the control |

Gaps, and why: arrivals through a portal aren't staged (same rule as teleports, unit tested only); real egg, dispenser and
breeding actions aren't performed (the test hook asks the server to spawn with that reason); Citizens, MobSquad and other
real plugins aren't installed (their marks are imitated); the arrival title at a hand-over gate, an island post and a
return from a fargate has no check of its own; leashed mobs through a gate aren't tested; no real client.

## 2026-11-28: review fixes to surface gates (0.9.1)

All in the `surface` bot suite, on made-up terrain, with real GriefPrevention claims made by a bot, unless said otherwise.

| Promise | Proved by |
| --- | --- |
| A return gate Waycave places never goes on anyone's claim | claimed (gate outside a 20-block claim, with 0.9.0 inside it as the control and the flat world near spawn as a second); fenced (all claimed: no gate) |
| Away from builds: a spot with chests close by is passed over when there's another | yard (gate past chests up to 10 from spawn, with 0.9.0 among them as the control) |
| `/gate resurface` takes a gate out of a claim | "Moving one to the surface", claimed |
| A built roof of bare logs or placed leaves is cover; a tree that grew isn't | pergola (gate outside the roof, with 0.9.0 under it as the control); canopy (decaying leaves and branches, gate under them) |
| The roof over a roofed spawn is never used, even as the only open ground | roof (a building in a lake: no gate), with the no-spot message |
| Only the ground is used for a buried or roofed spawn | hill, house, pergola place on the ground; roof and fenced get none |
| The fallback is bounded and measured | fenced, the worst case here: every spot passes but the claim. At most 6 searches and under 2 seconds, with the time printed |
| `/gate resurface` moves only when there's a spot, and keeps the gate and both links when there isn't | hill (moved to the surface), sealed (stays, still linked) |
| `/gate resurface` only takes return gates | station-hill refused, unmoved |
| The covered-gate warning never advises removing the gate | the warning checks for hill, strip, sealed and pergola; unit test `theCoveredGateAdviceNeverSaysToRemoveIt` |
| `/gate addworld` never opens a world switched off, and keeps a listed world's entry | shut (refused, still `enabled: false`), under (label kept) |
| Every `/gate` node is declared off by default | unit test `everySubcommandNodeIsDeclaredOffByDefault`, which found `waycave.admin.station` missing |

Gaps, and why: settling for a spot near a build when there's no other has no world of its own; doors in the walk are covered only by house, whose doorway is open; giant mushrooms,
bee nests and mangrove roots as cover share the one rule the log and leaf roofs test; a ravine floor and a pillar top
aren't built (they fall under the same "most of the surface" rule as the roof); no real client has looked at a placement.

## 2026-11-27: surface gates (0.9.1)

All in the `surface` bot suite, on made-up terrain, unless said otherwise.

| Promise | Proved by |
| --- | --- |
| The cause: 0.9.0 walks down through solid ground from a powder snow spawn into a cave | "0.9.0 walks down through solid ground", run with the 0.9.0 jar |
| Two more ways 0.9.0 went underground: the search 12 up or down, and a spawn with no surface spot | the next two 0.9.0 checks |
| A buried or powder snow spawn still gets a gate on the ground above | hill, by height and by the floor under it |
| A cave within 12 blocks under the walk gets no gate | strip |
| No surface spot: no gate, and the by-hand message, on a first start and when placing again | strip, sealed |
| Trees and branches overhead are still the surface | canopy, with a check that the leaves really are over the gate |
| Spawn indoors: the gate is outside | house |
| A platform in the air and a flat world still work | island, world |
| A world with a ceiling works as before | under (a Nether world with a netherrack roof) |
| An indoor lobby keeps its gate indoors | hall |
| An upgrade moves and removes nothing | every gate from 0.9.0 compared after the upgrade |
| The log names each covered return gate and how to place it again, once, and no open one | warnings for hill, strip and sealed; none for world, canopy, island, under or hall |
| `/gate remove` alone doesn't bring a gate back; `/gate addworld` places it on the surface, linked both ways, moving nothing else | "Placing one again" |
| An admin may put a gate underground and it stays; the log says it is covered | "A gate an admin puts underground" |
| A tribute never takes a gate under cover; it takes nothing when there is no open spot | sealed tribute: no menu, the message, the gate unmoved |
| A bed in a cave still gets a tribute offer, and the gate lands on the surface above | hill tribute, paid in hearts |

Gaps, and why: water, lava, glass and stripped logs as cover have no world of their own (they share the one rule that
powder snow and stone are tested through); a claim covering the surface is covered for tributes by `acceptance`; the
fallback on real terrain, where it can pick a roof or a ravine floor, isn't built into a world here; no real client has
looked at a placement. The suite has no unit tests behind it, since the rule reads real blocks and tags.

Run on the 0.9.1 build, 2026-11-27: `surface` 52/52 on 26.1.2, 26.2 and 26.3; `defaults`, `arrival`, `handover` and
`return` all pass on all three; `cave` 67/69, 62/63 and 63/63; `acceptance` 166/169 on 26.1.2. Counts and the reason for
each miss are in the CHANGELOG. Found while running: the `cave` suite expected Wayport 0.5.0's spelling of the countdown
line and now accepts both.

## 2026-11-26: the Wayport gate through Wayport's API (0.9.0, D301, K771)

| Promise | Proved by |
| --- | --- |
| No gate with no Wayport, or with a Wayport that has no API (0.4.0): never placed, none in `gates.yml`, none sent even to a player holding `wayport.use` and `wayport.admin` | `cave` bots, first boot and "A Wayport without the API" |
| An API that is too old, missing a call, of another shape, or that throws is treated as no API or a no | `WayportLinkTest` |
| With the API but Wayport not set up, nobody is sent the gate or can use it, a player holding `wayport.use` included | `cave` bots, "no destination set up" |
| A player Wayport allows (her own `wayport.use`, no op, no `wayport.admin`) is sent the gate, told to stand still, counted down by Wayport and transferred once to Wayport's destination | `cave` bots, "Wayport set up" (walked on 26.1.2; by the test hook's step on 26.2 and 26.3) |
| A player Wayport doesn't allow, at the same spot, is sent nothing, told nothing and goes nowhere | `cave` bots: bob next to alice, by the server's answer, by what his game holds, and by stepping in |
| Taking `wayport.use` away hides the gate again and closes it | `cave` bots, last Wayport checks |
| Wayport's log names no player and gives no address during the gate checks | `cave` bots |
| Waycave runs no command for anyone and lends no rights | `cave` bots: no `/wayport` command issued in the server log, Wayport logs the transfer itself; the code path is gone (`performCommand` removed) |
| Walking through never counts as stopping; stopping is noticed once per visit, so a canceled trip doesn't restart | `WayportLinkTest` (the `Still` cases) |
| Wayport's service is looked up for every answer: a replaced provider, a withdrawn one and an older one are each noticed on the next call, and a lookup that fails is a no | `WayportLinkTest` (`theServiceIsLookedUpEveryTimeAndNeverKept` failed against the first version, which kept the provider per plugin instance) |
| Only `STARTED` or `ALREADY_COUNTING` from Wayport counts as sent, and an answer added later is a refusal | `WayportLinkTest` |

Run on the 0.9.0 build, 2026-11-26: `cave` 69/69 on 26.1.2, 63/63 on 26.2 and 26.3; `buymenu`, `economy`, `defaults`,
`return`, `arrival`, `arrival-guard` and `handover` all pass on 26.3; `fargate` 22/22 and `hop` 12/12 on 26.1.2;
`acceptance` 166/169 on 26.1.2 with the same three misses as before.

Flaky checks found, to fix on their own (neither is about the Wayport gate):

- "and so is its gate" on 26.1.2: the server says the gate is hidden and the bot still lists its entities. It also misses
  on `main` at 0.8.0 (46/47 in one run on 26.1.2), so it is older than this change.
- "bob, on the same spot, sees none of it where her trail ends": missed once on 26.3 and once on 26.2 in ten runs. Each
  run builds a different cave, and the check counts trail blocks within two blocks of the end of alice's trail, where a
  kids' trail in a shared tunnel can pass. It didn't miss in the 0.8.0 logs kept from before, so whether it is the same
  on 0.8.0 is not shown. The per-gate trail checks (the end of each trail is carpet for its own player and plain floor
  for the other, 26 checks a run) passed every time.

Gaps skipped, and why: a real client at the gate (batched with the other real-client checks); logging in inside the gate
(the visit starts only on a move event that crosses into it, the same edge every other gate uses and `acceptance`
covers).

## 2026-11-25: the older suites brought to the cave, Posse, and the Wayport gate off (K649)

| Promise | Proved by |
| --- | --- |
| Nobody in the cave sees anyone without Posse, or when Posse can't answer | `CaveCrowdTest` (null answers are a no); `cave` bots, last section: Posse's jar removed, two players who shared a circle see nobody |
| The cave asks the plugin named Posse and reads `posse.circle.*` | `cave` bots: the shared circle shows two players to each other, and leaving the circle hides them |
| The Wayport gate is off: never placed, none in `gates.yml`, none sent to a player holding `wayport.use` and `wayport.admin`, nothing runs `/wayport` for her (D301) | `cave` bots, "The Wayport gate stays off" |
| Operators can't change the cave floor, `/setblock` or `/fill` in the cave | `acceptance`, read from the server, with the survival-world control in the `cave` suite |
| Gates, permissions, inventories, protection, tribute and buying still hold in the cave | `acceptance` 166/169 on 26.1.2: the three that remain need the real server's creative permissions, portals and BlueMap's first render |
| Fargates: who sees one, coming back, and that a destination that doesn't answer sends nobody | `fargate` on 26.1.2 (an older client only where ViaVersion is), `hop` on two servers, `arrival-guard` |
| The lobby gate, the welcome and sealed gates | `arrival` on all three versions. The Departures Board and wall map checks are gone with those features; the Trails board is in the `cave` suite |

Gaps and why: `acceptance`, `fargate` and `hop` walk through gates, which bots can't do on 26.2 and 26.3, so they stay on 26.1.2.
The live install step (`design/waycave` in the server kit) is rehearsed on a made-up server, not on a copy of the live one by this suite.

## 2026-11-24: the Waycave rebuild (K649)

What the cave promises, and what proves it. Counts and versions are in the CHANGELOG and the PR.

| Promise | Proved by |
| --- | --- |
| The same seed and groups give the same cave; another seed a different one | `CaveTest`: same seed, another seed |
| A group added later adds a chamber and moves no chamber, tunnel or gate place | `CaveTest`: added later (20 seeds); `cave` bots: every gate where it was, a chamber more, the sampled blocks unchanged |
| Every chamber, tunnel point and gate front can be walked to from the start, and no walkable ground is cut off | `CaveTest`: 200 seeds with 1 to 7 groups; `cave` bots: the plugin's walk over the real blocks passed |
| No dead chamber: each has gates or a feature | `CaveTest`: no dead chambers (40 seeds) |
| Floors step at most one block, two blocks of headroom everywhere | `CaveTest`: floors and headroom |
| Every walkable block is at light 9 or more (so nothing spawns) | `CaveTest`: light (25 seeds, simulated light) |
| Tunnels are 3 to 5 blocks wide and wind; gate places are spaced, clear of doors, face the middle, and fit | `CaveTest`: widths, sockets, capacity |
| Each player sees only their own gates | `cave` bots: two bots, 13 gates, 26 checks, at the same coordinates |
| Each player sees only their own trails, and another player on the same spot sees plain floor; nothing is placed in the world | `cave` bots: carpet at the end of every trail, 26 checks; real block is not carpet; `TrailRouteTest` for the shape |
| A trail is walkable ground, connected, starts by the monument and ends in front of its gate; stable per player, different between players | `TrailRouteTest` (25 seeds, every gate place) |
| Players see each other only where Posse allows; fails closed without Posse | `CaveCrowdTest` (rule, null answers); `cave` bots: shared circle (control), no shared circle, joining and leaving a circle, and a run without Posse |
| A lost access closes the trail, the gate and reads (trail closed); a regained one reopens; a world never held is never named | `TrailsBoardTest`; `cave` bots: board text, trail and gate gone and back, bob's board |
| Nobody can change a block in the cave | `cave` bots: a survival bot's break is refused. Control: the same break works in a survival world |
| Arrival is at the end of the last trail, else the start chamber | `CaveCrowdTest` (every reason to fall back); `cave` bots (26.1.2 only): lands two blocks in front of the gate; with the gate removed, in the start chamber |
| The Wayport gate exists only with Wayport, and only a player who may use it sees it | `cave` bots: absent without, present with, seen by one player and not another, walking in runs Wayport's command (26.1.2 only) |
| Old gates from an older install are re-pointed at the new world | Not tested yet (see gaps) |
| Buying is two clicks: the first only asks, only Yes buys, nothing else does | `BuyMenuTest` (click map, every other slot); `buymenu` bots: opening, choosing, an empty and a picture square, No, then Yes; balance and access read after each |
| Nothing is offered or bought for a gate the player's group can't see; `/buygate` agrees | `BuyMenuTest` (the rule); `buymenu` bots: finn (Legacy denied) lacks it in menu and chat and is refused by `/buygate`, gus (control) buys it the same way |
| A price in money with no Vault or economy is not offered | `buymenu` bots: a run without Vault offers the XP-priced gate only; `/buygate` is refused, nothing granted |
| Someone who can't afford it is told and charged nothing | `buymenu` bots: 0 levels, the Yes square says "Not enough yet", a click takes nothing; with 5 levels (control) she buys |
| Nobody opens another player's board | `buymenu` bots: finn's right and left click on dora's click spot open nothing; `waycave.buy` false opens nothing and says so |
| No text a player reads teaches a command | `BuyMenuTest`: every `buy-menu-*` message, `gate-locked` and the gate label |

### Gaps

- **Walking on 26.2 and 26.3.** A 26.1 bot that moves is disconnected there, so those runs skip arrival and the Wayport walk. Arrival's rule is unit tested and was walked on 26.1.2.
- **A real client.** Nothing about how it looks, reads or feels is checked.
- **The upgrade.** The re-pointing of a Waystation install's return gates (`repointStale`) and the rename steps have not been run against a copy of a real install. The rehearsal on a stopped copy is the Head's.
- **Trails across a chunk reload.** The resend when a chunk reaches a player (`PlayerChunkLoadEvent`) isn't exercised by a bot: the bots stay in range.
- **The older suites** (`acceptance`, `fargate`, `defaults`, `hop`, `economy`, `return`, `handover`) were renamed mechanically and not run. Several assert the old platforms, floor tiles and `/gate enlarge`. K24's last checks are still to run against Waycave on a stopped real copy.
- **The buying menu's real look.** A bot reads item names and lore from the packets; how it looks and reads in a client, and a click on the chat names (an Adventure callback), are not exercised.
- **Hand-placed gates in the cave** get no trail: a trail follows the plan to a gate place.

### Skipped as overkill

- The shape of the wall noise and the exact blocks of walls and ceilings: only that the result is connected, lit and the same each time.
- Posse's own rules: Posse tests those. Waycave tests only what it does with the answer.

## 2026-11-11: the older suites' failures on the stand-in (K24)

Acceptance on the stand-in: 164/169, up from 161.
- **Fixed in the test, 3:**
  - "chest opened for the crash test", and "after kill -9: the worn piece is still worn", which needs that chest. An earlier check left a nether portal at the meadow's spawn, and the crash test's bot landed on it, went to the Nether and lost its bed. The portal is now removed once its check is done, and the bed is set after the bot reaches the chest.
  - "op can't break ground at a world gate" passed on both later runs: still flaky, not changed.
- **Need the real server's own setup, 5:** "admins keep /mvtp", "and can still send someone else", "creative: vanilla /tp still works", "nether portals still work" and "world gate is a BlueMap marker". They test that server's groups, creative permissions, portal linking and BlueMap config, not Waystation.
- **Run on a stopped copy of the real server by the Server lead, 2026-11-11:**
  - Pass: "admins keep /mvtp", "and can still send someone else", "creative: vanilla /tp still works", "nether portals still work", and all 15 OneBlock checks.
  - Not yet a verdict: the BlueMap checks. The copy script turns BlueMap's web server off. A rerun with it on is first at the Server lead's next rehearsal.
  - The rerun with BlueMap on (same day, 177/185): all four BlueMap checks pass, so all five setup checks pass on the real copy.
  - Open: "a move changes no block" found 7 of 67,840 blocks different there. It finds 0 on the stand-in. Waystation's code sets no world block on a move (only display entities), and the test itself cuts a platform into real terrain just before, which lets water, leaves and loose blocks settle. That's the likely cause, not a proven one. The check now names the blocks that differ, and reports how much the chunk changes by itself in the 5 seconds before the move, so the next run on a copy settles it.
  - The copy's other failures come from that server's own settings, not from Waystation or the checks. Its tribute chests and gate prices aren't set up the way the suite's are, and the test-only hook plugin isn't on it. The crash test needs the chest, so it fails with it.

## 2026-11-11: other versions (K349)

- `return` on 26.2: 53/53. On 26.3: 50/50. On 26.3 the bots run with physics off, so the walking and jumping checks are replaced by a piston-push check. Both runs used the harness that now deletes its own servers, and neither left a folder behind.
- `acceptance`, `station` and the other walking suites can't run on 26.2 or 26.3: through ViaBackwards, a 26.1 bot's movement gets it kicked. That's unchanged, and those suites stay on 26.1.2. The arrival guard's 26.2 → 26.3 path is rehearsed by the Server lead on copies.

## 2026-11-11: the whole repo (K23)

Every promise in the README, `docs/decisions.md` and the shipped config's comments was checked against the real check names in `test/*.mjs` and the unit tests. The mappings in the sections below held up. What follows is only what they didn't cover.

Gaps that must be covered (security, safety or money), each with the test that closes it:

| Promise | Test to add | Status |
| --- | --- | --- |
| Arriving at a gate gives 5 seconds of protection | acceptance: "arriving at a gate: damage within 5 seconds is stopped" (20 → 20) and its control after 5 s (20 → 16.8) | passes, 2026-11-11 |
| `waystation.move.<world>` false stops a tribute move | acceptance: "waystation.move.meadow false: no chest opens, and they're told", "and nothing is taken or moved", and the control after unsetting | passes, 2026-11-11 |
| A dead gate is drawn only for those with access to its world, admins and `waystation.admin.seedead` | acceptance: "a dead gate isn't sent to a player with no access and no seedead" | passes, 2026-11-11, with its control: once given `seedead`, the player is sent the dead gate (33 entities). The control first failed because the check read a bot that had been disconnected by the suite's earlier restart. That was a test bug, not a plugin bug (K478, closed). |
| The arrival guard has no bypass, operators included, and the whitelist still applies | `arrival-guard.mjs`: "an operator's direct join is refused too", "with a valid pass but off B's whitelist, still refused" (with a control that the pass was given) | passes, 18/18, 2026-11-11 |
| `waystation.return` is granted to nobody, operators included | `return.mjs`: "an operator without an explicit grant is refused too" | passes, 53/53, 2026-11-11 |
| `waystation.buy` false stops buying | acceptance: "waystation.buy false: nothing bought, nothing charged" | passes, 2026-11-11 |
| With no economy plugin, a money price charges nothing and opens nothing | `economy.mjs`, restarted without EssentialsX: "no economy plugin: a money price is refused", "and no access is granted" | passes, 10/10, 2026-11-11 |
| Each player's data (`players.yml`, seen marks) is shown to nobody else | by reading: the board, the wall map and the welcome only ever read the viewing player's own record. A unit test would test the shape of the code, not a path anyone can reach, so it's skipped | skipped, with this reason |

Smaller gaps, not added now:

- The default for `waystation.fargate.<name>` (nobody has it): covered indirectly. "No permission: sent no entities" is the same code path.
- Tribute written to the server log: a convenience for admins, not a promise to players.
- GriefPrevention's own claim settings (only the bed-trust case is tested): waits for a run with GriefPrevention configured like the real server.
- The three layers of the access check, one at a time: walking into a refused gate is covered as a whole.

Correction to the audit agent's report: the 5-second protection exists (`Travel.arrivalGuard`); only its test was missing.

Acceptance on the stand-in: 161/169, the same 8 as before.

Known limits, unchanged: walking on 26.3 (bots can't), the arrival guard on the 26.2 → 26.3 path (the Server lead rehearses it on copies), BlueMap and OneBlock checks plus the 8 stand-in failures (they wait for the real copy, K24), and the flaky "op can't break ground at a world gate".

Overkill: `ReturnCommandTest.everyReturnMessageTheCodeUsesIsInTheShippedConfig` overlaps the live "a config.yml from before the return command still shows the shipped messages". It stays, because it's cheap and fails before a server starts.

## 2026-11-10: the arrival guard, fargate checks, and stepping clear (0.7.0)

| Promise | Covered by |
| --- | --- |
| On a guarded server, only a transfer with a valid pass gets in: a direct join, no pass, a reused pass and someone else's pass are refused before any world | bots `arrival-guard` (two servers); unit `ArrivalGuardTest` (9 tests: also a forged or altered pass, a pass for another server, an expired pass, a client that never answers) |
| No usable key means nobody gets in and nobody is sent | unit `withoutAUsableKeyNobodyGetsIn`, `theKeyFileMustBeLongEnoughAndPrivate` (and a key problem never prints the key) |
| A pass is spent on the client once used | bots "B overwrites the pass on the client" |
| A fargate sends nobody to a server that doesn't answer, and says so | bots "with B down, nobody is transferred", "and they are told, kindly" |
| A teleport or respawn that lands a player at a gate can't let the gate take them on their first step | bots "walking straight in from where a teleport put them does nothing", with the control once they've stepped clear; OneVoid's suite plays Multiverse-Inventories' last-location teleport |
| Paper-only servers don't try to build a station every 30 seconds | by reading: `Station.sync` returns before `generate` without Multiverse-Core (no bot check: the return suite runs Paper-only and showed no such warning) |

Acceptance on the stand-in: 153/161, the same 8 as 0.6.0. One check ("op in creative can't break the station floor") read the bot's own view after a refused dig and failed once; it now asks the server, and passes.

**Not covered:** the guard on the 26.2 server → 26.3 client → 26.3 server path the guarded server uses; the bots can't speak 26.3 without ViaVersion, which the guarded server doesn't have. The Server lead rehearses it on copies of both real servers.

## 2026-11-10: the --json console, and the Vault-blocked checks (0.6.0)

| Promise | Proved by |
| --- | --- |
| Every `/gate` command answers exactly one `ea-result` line with `--json`, ok or an error with a stable code | unit `AdminCommandTest` (6 tests): once only, even if the code tries twice; a failure is the only answer; people get no JSON. Live `arrival`: unknown subcommand, `already-exists`, `not-found` |
| `describe` lists every subcommand, each needing its own `waystation.admin.<sub>` node, optional arguments last | unit `describeListsEverySubcommandButHelp`, `everyCommandNeedsItsOwnNode`, `optionalArgumentsOnlyComeLast`; live `arrival` |
| `list` answers in pages with a cursor to the next one; `create`, `test` and `remove` answer with the gate | live `arrival` |
| A player without `waystation.admin` gets `no-permission` and no data | live `arrival` |
| Without `--json`, the commands read as before | live `arrival` ("gate list reads as before") and every suite that parses `/gate list` text |
| Negative coordinates are values, not flags | Signalbox 0.3.1 unit test. Found by `acceptance` here: Signalbox 0.3.0 refused `-60`, so `/gate create`/`move` with a negative y failed |
| Buying a gate: price shown, can't afford refused with nothing charged, charged exactly, the gate opens, a failed grant refunds in full | `acceptance` "Buying a gate", 7/7, and `economy` 8/8 with EssentialsX, both on 26.1.2. Unblocked by VaultUnlocked 2.20.3 (Modrinth, SHA-512 checked) in place of Vault |
| A plugin's veto event stops a gate | `acceptance` "plugin event hook vetoes the gate" |
| The hand-over to a world's own plugin | `handover` 28/28 on 26.1.2 |

`test/prepare-small.mjs` now adds Vault or VaultUnlocked to the stand-in when the jar folder has one. Results on Paper 26.1.2: `acceptance` 153/161, with the OneBlock section skipped. The 8 failures are exactly the stand-in list below (the real server's set-up, BlueMap's first render, the flaky op check, and the two crash checks after the OneBlock section). `arrival` passes 39/39 on 26.1.2 with WelcomeWagon 0.3.0, the 10 `--json` checks included.

**Still open:** walking through gates and fargates on 26.3 (bots are disconnected when they move there; the newest ViaVersion builds were checked on 2026-11-10), and everything on the real-client list.

## 2026-11-09: the arrival flow (0.5.0, branch arrival-flow)

Covers what the arrival flow adds, and the first run of the older suites since there was no room for a real copy.

| Promise | Proved by |
| --- | --- |
| The lobby world's return gate stands by the lobby, not by the world's spawn, with the lobby label, leading to the station | `arrival`, without WelcomeWagon (config lobby) and with WelcomeWagon (its lobby). `ArrivalTest` |
| WelcomeWagon's lobby wins over Waystation's own setting, and WelcomeWagon stays optional, read by name | `arrival`: "found WelcomeWagon's lobby by name", "gives way to it"; the run without WelcomeWagon |
| When the lobby moves (config and reload, or WelcomeWagon's lobby and the next arrival), the gate is placed again by the new spot | `arrival`, both runs. `ArrivalTest.whenTheLobbyGateIsPlacedAgain` |
| A gate placed as an ordinary return gate before the lobby was known is replaced | `ArrivalTest`. This was a real bug: a removed gate was never placed again until its world's "done" mark was cleared |
| The station welcome comes on a first visit, counts what that player can reach, and doesn't repeat on a quick return or a re-login | `arrival`. The 30-day gap: `ArrivalTest.aWelcomeIsDueOnTheFirstVisitAndAfterTheGap` |
| The Departures Board: one per player in the station, listing only the worlds that player can use, under their platform | `arrival`: two players with different access |
| A new grant shows on the board within seconds, and leaving the station takes your board away | `arrival`: grant, then a console count of board entities, 2 then 1 |
| Board text: headings in order, an empty board says so in words, platform names can't inject formatting | `DeparturesBoardTest` |
| The wall map: each player is sent their own marker only, where they stand, and a picture with only the gates they can see | `arrival`: two players apart with different access, read from the map packets each receives |
| The wall map's ids are saved, so restarts reuse its maps instead of making new map files | `arrival`: `wallmap.yml` holds 4 ids |
| The picture: every gate fits, platforms carry their number as well as a colour, unseen gates leave no trace, colours stay distinct | `StationPictureTest` |
| Sealed gates, off by default: a gate you can't use, and its name, aren't sent to you at all | `arrival`: a player without access, near the gate |
| Sealed gates on: the gate is sent walled up, with no name, while players with access still see it open and named | `arrival` |
| A platform in `sealed-gates.hidden-groups` stays hidden even with sealing on | `arrival` |
| A reload redraws the board in the new settings (the label backing, for one) | `station`: "label-backing 0 keeps Minecraft's own background". It caught the board keeping its old plate until fixed |
| What per-player data is kept, and that none is shown to other players | `docs/decisions.md`, 2026-11-09 |

`arrival` passes 29/29 on Paper 26.1.2, 26.2 and 26.3, with and without WelcomeWagon 0.3.0. Unit tests: 31. How the board, the wall map and a sealed gate look, and whether the marker turns with you, need a real client (tests.md T12).

### The older suites, on a small made-up copy

`test/prepare-small.mjs` builds a 290 MB stand-in instead of copying the real server (62 GB). It has the same world,
inventory-group and LuckPerms group names, all flat and empty. Results on Paper 26.1.2:

- `station`: 51/51.
- `acceptance`: 147/161, with the OneBlock section skipped.

What still needs the real copy, or something the stand-in can't have:

- **Blocked on Vault (owner step N58), unblocked 2026-11-10 (see above):** "Buying a gate", 5 checks (`can't afford`, `buying works`, `charged exactly`,
  `the gate now lets them through`, `grant fails: full refund`). Also the test hook plugin, which needs Vault, so
  "plugin event hook vetoes the gate". The `economy` and `handover` suites need Vault too.
- **Needs a OneBlock plugin:** the whole OneBlock section, 7 checks. It's skipped on the stand-in with a line saying so.
- **Needs the real server's set-up:**
  - "creative: vanilla /tp still works" and "nether portals still work" depend on the real server's creative permissions and portal plugins;
  - "admins keep /mvtp" and "can still send someone else" depend on its admin groups;
  - "world gate is a BlueMap marker" needs BlueMap's first render, which downloads Minecraft's client files.
- **Not settled yet:**
  - "chest opened for the crash test" and "after kill -9: the worn piece is still worn" failed on the stand-in. They come
    right after the skipped OneBlock section, so they may depend on its state. Rerun them on the real copy before reading
    anything into them.
  - "op can't break ground at a world gate" passed in one stand-in run and failed in the next, so it's flaky on flat ground.

Each of these runs on the real copy once there's room and the owner says so. The stand-in is for the everyday runs.

## 2026-11-09: the hand-over (0.4.0)

This pass covers only what 0.4.0 added. A full audit of the rest of the repo is still due.

| Promise | Proved by |
| --- | --- |
| A `hand-over` world gets a station gate and no return gate | `handover`: gates. Control: an ordinary world still gets its return gate |
| Walking through fires `WaystationHandOverEvent`, once, with the right gate and world, unhandled at first, with the inventory screen closed | `handover`: walking through |
| Unhandled: the player stays, is told the world isn't open, the console says why, and nothing in their inventory changes | `handover`: walking through. Control: the same walk with a listener that handles it |
| Handled: the listener moves the player, with no "isn't open" message | `handover`: walking through |
| `landing()` is two blocks in front of the station gate, facing away from it | `handover`: landing() |
| `landing()` is empty for a world with no gate, and for the station itself | `handover`: landing() |
| Standing on the landing spot doesn't trigger the gate | `handover`: landing() |
| A death in the hand-over world can respawn at `landing()`, with a spawn point set there, and the two inventory groups stay apart both ways | `handover`: a death in the hand-over world |
| `hand-over` with `enter-command` is refused with a reason, and the running settings stay | `handover`: config |

### Gaps

- **Walking through on 26.3.** Bots behind ViaVersion are disconnected when they walk, so on 26.3 the event, the
  unhandled message and the handled trip aren't tested. A real 26.3 client has to check them. On 26.3 the bot gets
  into the hand-over world with `/mvtp`, and the death is done by the test plugin (health set to 0, respawned from the
  server side), since `/kill` and the bot's respawn request don't get through. Paper fires the same events either way.
- **A death without keepInventory.** The suite keeps inventory on death so it can prove the two groups stay apart. Items
  dropping in the hand-over world is that world's plugin's business, and that plugin tests it.
- **The older suites** (`acceptance`, `station` and the rest) weren't rerun for 0.4.0. They need a copy of a real
  server, and there wasn't room for one. The paths they cover changed only by a rename (`enter-command` worlds still
  skip the return gate through the same check). The unit tests pass.

### Skipped as overkill

- The event's getters on their own: the suite reads every field from a real event.
- `LandingService` being unregistered on disable: Bukkit does that for every plugin, and the README says to treat a
  missing service as "Waystation isn't running".
