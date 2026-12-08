# Decisions

Choices the owner made for Waystation, newest first. Server-specific choices live with that server's own notes, not here.
Dates are when the decision was made. Those marked "by" were made while the first version was built, before that date.

| Date | Decision |
| --- | --- |
| 2026-11-28 | Wording (owner): "Welcome to Waycave, traveler!" inside the cave, "Into the Waycave" on return gates, and every waygate keeps its own world name label. No "station" or "line" in text players read: they're trails. Command names and gate ids that hold the word stay, since saved data uses them. |
| 2026-11-28 | Mob guard (design review correction): block hostile and unowned spawns from nature, eggs, spawners and breeding, and such arrivals. Never delete or kill pets, tamed or named mobs, other plugins' companions or NPCs, armor stands, displays, interactions or anything unrecognized: leave it and log. No sweep, and no switch to Peaceful, which would remove mobs. |
| 2026-11-09 | Sealed gates are a setting, `sealed-gates.enabled`, **off** (owner, 2026-11-09: "Off (Recommended)", for Sonoran Realms). Off keeps the promise Waystation already makes and tests: a gate you can't use isn't sent to you at all. On, it shows walled up with no light and no name. Off was recommended because a sealed gate still tells a player, a child included, that a line exists, and kids' privacy comes first. Platforms in `sealed-gates.hidden-groups` always stay hidden. |
| 2026-11-09 | Arrival flow (Helm, for the owner): the station welcome remembers when each player last walked into the station, as one timestamp on the server's own player file (`waystation:station_seen`). It's never shown to other players and never leaves the server. It's the only per-player data the arrival flow adds. Waystation's other per-player data is unchanged: `players.yml` keeps each player's last spot per world, so travel lands them where they were, and where to put them back after a fargate trip. Neither is shown to other players. |
| 2026-11-09 | Arrival flow, plan phase 3: a lobby gate into the station and a welcome inside it, built on the proposed lobby defaults while the owner confirms them. Latchkey stays optional and is read by name. |
| 2026-11-08 | OneBlock moves into the station and is handed to its own add-on, which owns getting in and out. Waystation's part: a `hand-over` gate that fires `WaystationHandOverEvent` and moves nobody (if no plugin takes the player, they stay and are told the world isn't open), and `LandingService`, the spot in front of that world's station gate for the add-on to send players back to. Players won't use OneBlock's own commands. Shipped in 0.4.0. |
| 2026-11-08 | The real-client walkthrough runs on a throwaway copy on Paper 26.2, with the owner's own account as LuckPerms admin on that copy only. The account name is given at setup and never written into this repo. |
| 2026-11-08 | The lobby welcome text stops teaching `/mvtp` and teaches walking through a gate and `/station`. Its exact wording is the server's, kept with the server's notes, not here. |
| 2026-11-08 | Review gate colours and label text for colour-blind players and contrast. Colour never carries meaning alone: a word or shape goes with it. Fixes ship in a 0.3.x with tests where they can be made. Findings in `docs/readability.md`. |
| 2026-11-08 | The return command is named `/return`, and `waystation.return` is granted to nobody by default, operators included. A server gives it out on purpose. |
| 2026-11-08 | Skip 0.2.0 and release one version, 0.3.0, with the move to 26.x, the fix for older configs showing message keys, and the return command. Walking on 26.3 is released untested with bots, marked so in the README and release notes, and waits for a real 26.3 client. |
| 2026-11-07 | ReturnGate is folded into Waystation: a configurable return command sends the player to a fargate destination after a countdown that damage cancels. Multiverse-Core becomes optional, so a single-world server can run Waystation for fargates and the return command alone. |
| 2026-11-07 | Release as soon as it's good, as 0.x versions on GitHub Releases only. Modrinth, Hangar and Spigot wait for the owner's own code review. |
| 2026-11-07 | Paper only: `paper-api` and `paper-plugin.yml`, not Spigot. |
| 2026-11-07 | Target Minecraft 26.1 and later, built and run on Java 25. Drop 1.21.11. Test on Paper 26.1, 26.2 and 26.3. Use newer Paper features where they make things simpler or sturdier, not for their own sake. |
| 2026-11-07 | Released as 0.1.0, public under ExtantApe, MIT. |
| by 2026-11-07 | The default config lists no worlds, so a new server works without editing. An `example-worlds` flag makes two worlds to try it on. Real server settings stay in a private file. |
| by 2026-11-07 | Gradle with Kotlin DSL, group `com.extantape`, built like BlueMapHUD. Repo and jar named `Waystation`. |
| by 2026-11-07 | One jar, readable source. No economy plugin of its own, no database, no client mod. Money goes through Vault when it's there. |
| by 2026-11-07 | No dependency on Multiverse-Portals. Inventories must never be lost or mixed. Admin rights come from permissions (LuckPerms), not from being an operator. |

## 2026-11-14

- **Other plugins' new names (owner, D194, D196, D197, D198):** Waystation reads WelcomeWagon's lobby and arrival event by their new names, and its docs and tests use OneVoid, Posse, Sheriff and the other new names. Waystation itself keeps its name until the Waycave rebuild (K649), as the owner chose. Released as 0.7.2.

## 2026-11-22

- **Waycave answers (owner, Simon's dialogs, 2026-11-22, relayed by the chief of staff):** cave shape "organic tunnels and chambers that are unique to each instance"; trails "Moss and glow lichen (Recommended)", visible only to that player; seeing other players in the cave "Follow Posse's groups (Recommended)"; arrival "End of their last trail", falling back to the start chamber when that spot is gone or unsafe (the lead's pick); the old station world "throw it away, was never used", moved to the Trash at the switch once a backup exists in the normal backup set, with no hold. Generated caves must always connect, with no dead chambers, and tests prove it. Details in `docs/waycave-design.md` (K649).

## 2026-11-24

- **Waycave build (K649).** Decisions the design notes didn't cover, made while building, for the owner to confirm:
  the world is a flat Multiverse world with the cave built high above its ground, because Multiverse loads worlds before a
  generator plugin is up on restart; the cave is planned once and `/gate reseed` leaves it alone; `/gate enlarge` is gone,
  since a chamber is sized for its group's gates plus spares; a world with no place left in its chamber is reported to
  admins and not squeezed in; the Trails board names a world as (trail closed) only to a player who once had a trail to
  it; Posse must list `waycave` as a circle-only world for the cave to follow circles; the Wayport gate runs Wayport's
  command and Waycave's own fargate transfer code is untouched (to retire separately).
- **Cave chat (owner, D287, 2026-11-24):** "Circle-only (Recommended)". The cave world goes in Posse's `circle-only-worlds`, so players there see and chat only with their circles; a player with no circle can't chat in the cave.
- **D284 (owner, 2026-11-24):** "Players never need to type a command in game where a walk-in portal, sign, book, menu or NPC can do the job. Commands stay for admins and as a hidden fallback." Applied: no text teaches a player command. Buying is a menu on the Trails board (below); `/buygate` stays as a hidden fallback.
- **Buying menu (K649, built under D284, for the owner to confirm).** Players click the Trails board, which they already meet in the start chamber and which already lists what is for sale, rather than a sign or lectern at each locked gate (those would be more things to place and look after in a cave that grows). The menu shows only gates the player can see and pay for, asks "Buy it?" on a second screen, and is also written out in chat for screen readers. `/buygate` now refuses a world the player has no visible gate to, as the menu does.
- **Posse, not Mayor (D295, 2026-11-25):** Mayor became Posse 0.11.0 and no old name is read. Waycave asks the plugin named `Posse` (method `mayReach`), the circle permissions are `posse.circle.<name>`, and the cave still fails closed: with no Posse, or one that can't answer, nobody in the cave sees anyone.
- **Install in step with OneVoid (K649, 2026-11-25):** OneVoid 0.2.0 compiles against `com.extantape.waystation` classes and can't load without them, so a server with OneVoid takes a OneVoid release built for Waycave in the same install step. WelcomeWagon needs nothing: Waycave reads it by name.
- **Wayport gate through Wayport's API (D301, built 2026-11-26, K771).** Released in 0.9.0 with Wayport 0.5.0. The gate
  stands only with a Wayport that has API version 1 or newer, and each player sees and may use it only when Wayport's
  own check says yes for that player. Waycave adds no permission of its own for it (`wayport.command` and
  `wayport.permission` are gone), runs no command and lends no rights. Choices made while building, for the owner to
  confirm: Wayport is found by name and called by reflection, like Posse, so Waycave still builds and runs without it;
  a player must stop inside the gate before Wayport is asked to send them, because Wayport's countdown cancels on the
  first step; a Wayport that isn't set up leaves the gate in its place but shown to nobody.
- **Wayport gate off in 0.8.0 (owner, D301, 2026-11-25):** "Wayport API, gate off till then (Recommended)". Wayport 0.4.0 made `/wayport` admin-only, so the start chamber's gate to another server can't work for players. It is hidden from everyone: never placed, an old one removed, nobody sent it, nobody can walk into it. Waycave never runs `/wayport` with borrowed rights. It returns when Wayport has an API, in its own release. The `cave` suite checks that nobody sees or can use it, even a player holding `wayport.use` and `wayport.admin`.

## 2026-11-27

- **Surface gates (owner, 2026-11-27):** "Should have surface gates built in in the first place". Said after a return gate was
  placed underground in a world with a sky. Built in 0.9.1. Cause: the walk from spawn went straight down through solid
  ground until someone could stand, which from a powder snow spawn ended in a cave, and nothing asked about the sky.
- **The rule, chosen while building, for the owner to confirm.** In a world with a sky, a gate Waycave places goes only
  where nothing covers its footprint. Trees and anything a player walks through aren't cover; solid blocks, water, lava
  and powder snow are. No surface spot means no gate and the by-hand message. It also covers a tribute's move, which could
  pick a cave under a column with no good surface spot: it now says there's no safe open ground and takes nothing, so a
  gate can't follow a bed underground. A lobby spot with a roof over it counts as an indoor lobby, and its gate is placed
  as before. Worlds with a ceiling are unchanged. Gates that exist are never moved; the console warns about covered
  return gates (how to move one is in the 2026-11-28 entry). Gates an admin places or moves can go anywhere.

## 2026-11-28

- **Review fixes to the surface rule, chosen while building, for the owner to confirm.** From a code review of 0.9.1
  before release. A return gate Waycave places never goes on any GriefPrevention claim, and prefers spots with no build
  within 6 blocks; it settles for one near a build only when walking from a spawn people stand at. A tree counts as
  open sky only if it grew: leaves that decay, and the logs and bee nests within two blocks of them. Placed leaves, bare
  log roofs, giant mushrooms and mangrove roots are cover. In a world with a sky the walk doesn't pass doors. For a
  buried or roofed spawn, only the biggest ground patch is tried, only if it's most of the surface within 32 blocks and
  at least 100 columns, and never the roof over spawn. The search is bounded at six searches.
- **Moving a covered gate: `/gate resurface`.** It finds the new spot before changing anything and keeps the old gate if
  there's none. The earlier advice, `/gate remove` then `/gate addworld`, could leave a world with no way back.
  `/gate addworld` no longer writes `enabled: true` over an admin's `enabled: false`: it refuses and changes nothing.

## 2026-11-29

- **Cave preview first, before more is built (owner, design review, 2026-11-28 and 2026-11-29).** The new cave's first
  section is built as a separate preview: its own command (`/cavepreview`), its own worlds (`waycave_preview` and
  `waycave_preview_meadow`) and its own `palettes.yml` and `preview.yml`. It never reads or changes the real cave world,
  `cave.yml` or `gates.yml`, and does nothing on a server until asked. The owner walks it in a real client before the full
  generator, wings or migration are built.
- **Look and feel (owner, 2026-11-29):** lots of variation, nothing low, otherworldly but natural, and alive with no
  creatures. Applied: walk areas and passages have at least six open blocks overhead and caverns at least nine; caverns
  peak at 44 to 60 blocks; light sources and glowing features differ by palette and seed; drips, motes, slow glows and
  soft sounds play near players only, with switches for particles and sounds; nothing flashes, nothing frightening, no
  cave mood sounds.
- **Every cave is different, from its own seed (owner, 2026-11-29).** Shape, features and the material mix come from the
  cave's own seed, saved once and independent of the world seed, so a changed world seed changes nothing. The same seed
  rebuilds the same cave; tests prove two seeds differ clearly.
- **Special blocks allowed, sparingly (owner, 2026-11-29).** This replaces the design's limit to ordinary underground
  blocks. Bedrock, obsidian, end stone, froglights, prismarine and the like may be used where they read as natural and
  multiversal. Never anything that falls, burns, flows, hurts, spawns, opens a menu, teleports or is worth taking. This is
  enforced by a safe-block list in code: a palette that names any other block is refused whole and the console says why.
- **Palettes are data (owner, 2026-11-29).** Six named palettes shipped at first (replaced by two, below) in `palettes.yml` (Limestone Hollow, Deep Halls,
  Crystal Geode, Ochre Canyon, Between Worlds, Verdant Grotto), and a server can add its own. The preview has a walkable
  palette gallery and rebuilds in any palette and seed.
- **Admin palette choice like seed blocks: design note only (owner, 2026-11-29).** Written in `docs/waycave-palettes.md`.
  Nothing is built for it yet.
- **Two palettes, Waywillow and Waymaple (owner, 2026-11-29).** This replaces the six trial palettes above. The owner
  approved two concepts ("Approve (Recommended)" for each) and then named them: the cool, lush one is **Waywillow** and
  the warm canyon one is **Waymaple**, one word each. His words on the look: "lots of greens and grays and cooler lights"
  for one, "warm and browns and tans and reds and has warm lights" for the other, "both should be lit equivalently and feel
  magical", and "As long as they all feel different but have equal light levels. They should all glow". Applied and
  enforced by tests: each palette is held to its color balance (Waywillow greys 45, greens 40, pale 12, lavender 3;
  Waymaple tans 40, rust and reds 30, browns 18, sage and teal 12; each within 10 points, nothing over 55 percent of what
  you see); walkway light is evened to the same average in both (within one level); visible glow is held to the same
  amount (trimmed to a shared cap by unlighting berries or closing the highest cracks); and the two share no block, so no
  texture or light source repeats. Places players can't reach are overgrown with the palette's focus.
- **One signature feature per palette (owner direction, 2026-11-29).** Waywillow grows a glowing willow (pale trunk,
  umbrella crown of leaves and moss, long curtains of silver moss and glow berries, cool light inside the crown); Waymaple
  grows an ember maple (a dark red trunk that twists as it rises, tiers of fiery leaf clusters that glow from underneath,
  the Ember Bloom idea kept inside it). Each is grown from the cave's seed at a seeded place and size, off every route,
  gate, label and clear zone, with a trunk straight for seven blocks over any floor near it and everything that spreads
  nine or more up. Their blocks are fixed in code (`Features`), not in `palettes.yml`; a palette names which one it grows.
- **Art rules for every palette (technical artist, 2026-11-29, from the head's art review).** Light sources sit set back
  in hollows, cracks or growth, never as a bare cube on a wall; hanging growth falls in uneven curtains with bare stretches;
  rock layers and patches are broad and calm at a distance, with detail gathered in clusters; walls are scalloped and
  pocketed. Tests hold the first two (lights with three or more open faces under 10 percent, strand lengths varied and
  rarely matching a neighbour).
- **Gate identity (technical artist, 2026-11-29).** A world's gate signature also deals a crown (arch, peak or lintel) and
  sometimes accent bands across the pillars, so gates differ in outline as well as stone. Both ends still match block for
  block.
- **Choices made while building, for the owner to confirm.** The hidden passage is a niche two blocks deep, then two blocks
  of rockfall shown only to players without access. A player with access is hidden from a player without it once on the
  far side of the rockfall, or in the niche when there is no line of sight between them; seen again on the way back. The
  rockfall is client-side only, so the server also moves anyone without access found past it back to the start, refuses
  teleports there, and treats an access check that errors as no. Drops of two or more get a wall lip (1.5 high, too high to
  jump), two high where a neighbour stands a step above.

## 2026-12-03

- **Adventure, full food and no damage in the cave, with everything given back (K1031, D432, owner via Head of Games,
  2026-12-03).** Waycave sets everyone in the cave to adventure, keeps food full and blocks damage, and on the way out
  gives back each player's game mode, food, saturation and health. Per-player data for this lives in
  `plugins/Waycave/cave-stays.yml`, only for players inside or still owed, written atomically as they come in. It
  fails closed: an unknown value comes back as survival, full food and full health, and an unreadable file is moved
  aside with `lost-at` recorded so anyone last seen before then counts as unknown. Multiverse interplay: stats are given
  back at `PlayerChangedWorldEvent` LOWEST, before Multiverse-Inventories saves the profile at LOW; the arrival snapshot
  is taken at MONITOR, after it loads the cave group's profile; the game mode is set a tick after Multiverse-Core's
  `gamemode-and-flight-enforce-delay`, and on the way out Multiverse's enforced mode wins, so the two never undo each
  other. `waycave.admin.keepmode`, default off and not part of `waycave.admin`, lets an admin keep their own mode.

## 2026-12-01

- **Round 8 looks: two as picked and two thickened (owner, Head of Games chat, 2026-12-01).** In his words, "two OG and
  two thickened, jic". Warpglow and Palebloom ship as picked, with sparse curtains (`hang-cover` 0.18 and 0.14), beside
  `warpglow-full` and `palebloom-full`, which are the same looks with `hang-cover` 0.5 and nothing else changed. The ones
  not needed are deleted in a later round. The curtain test holds a look under 0.3 cover to a strand floor scaled to its
  cover (never under 8); unevenness is checked the same way for every look, and the short droops under caps and crowns
  were made uneven to meet it.

## 2026-12-05

- **A look command, and a server's own looks (K975, from the Head of Games brief).** The brief decided: the command works
  from the console and for an in-game admin with a `waycave.admin.<sub>` node, on any server running Waycave; server
  owners add looks as plain files in the `palettes.yml` format in a `palettes` folder, picked up with no code change or new
  jar, with validation that refuses a bad look with a clear error and a reload; the shipped six stay as the examples; the
  existing preview and rebuild code is reused.
- **Choices made while building K975, for the head and the owner to confirm.** The simplest option was taken each time.
  - The look is for the whole cave, since the seeded cave is one cavern. A look per wing or chamber is not built.
  - The command is `/gate look`, and `/waycave` became another name for `/gate`.
  - Its node, `waycave.admin.look`, is not covered by `waycave.admin`, the same as `waycave.admin.rebuild`, because it
    rebuilds the cave.
  - Before the cave's first rebuild, `/gate look <look>` refuses and says how to rebuild, rather than rebuilding on its own.
  - Files are read fresh on every command. `/gate look reload` checks them, lists what it refused and logs each refusal.
  - When two files use one id, the first one read stays (`palettes.yml`, then the folder in name order) and the later one
    is refused. `list` and `reload` can't be ids.
  - A rebuild may use any look that loads, which lifts the six-look limit from 0.10.0. D358 set when the cave is rebuilt,
    not which looks; a server's own look still goes through every gate-place, box and after-swap check.
  - The blocks in `sig:` and `gates:` are now checked against the safe lists too, for every look, shipped ones included
    (they all pass). Before, they were used as written.

## 2026-12-07

- **Flat worlds are for building (K1126).** The owner: "in all flatlands, there should be zero mobs and nothing other
  than the Waygate (no Mobbits allowed, either to come out or follow in). The idea is a true creative platform." Then,
  in answer to the head's questions: flat worlds are only dirt all the way down to bedrock, the ground is breakable, and
  the Waygate area is protected.
- **How that was built, for the head and the owner to confirm.**
  - Which worlds count is a setting, `flat-worlds.worlds`, a list of name patterns. It ships as `["*flatlands"]`, so no
    world name is written into the code. A missing setting, or one that isn't a list of names, falls back to that
    default with one warning; an empty list `[]` means no flat worlds. If config.yml can't be used at all, the default
    still applies. The cave never counts.
  - In those worlds no mob spawns by any route, no mob arrives from another world and the spawning gamerules are turned
    off. What happens to mobs already there is in the next bullet.
  - Armor stands and displays aren't mobs and stay allowed. New Citizens NPCs are refused there too; ones already there
    stay.
  - Mobbits are kept off through Mobbits' own API and sent home, with a chat line, as their player arrives. Mobbits
    stays optional: without it, the spawn and arrival refusals still keep its mobs out.
  - New ground comes from Waycave's own generator (`--generator Waycave`): bedrock, two dirt and a grass top at y -61,
    with no structures, trees or caves. The grass top is the classic flat look; pure dirt is a one-line change. Existing
    worlds keep the ground they have, and no structure is placed in their new chunks.
  - The Waygate area uses Waycave's existing protection box. `Protection.zone` is the one place that sizes it, so the
    planned temples (K1127) only have to widen it there.
- **Mobs already in a flat world, and pets (K1126, owner's answers, 2026-12-07, relayed by the head).** "Remove all
  non-player mobs from flat worlds, but pets must never be lost: send a normal pet (tamed, leashed, named or otherwise
  owned) to its owner's last acceptable place outside the flat world if possible (last safe location in another world,
  or the world spawn), with a clear chat line to the owner first; if no acceptable place is known, keep it safe and
  logged, never delete it. Mobbits go into the Wayhaven [...]. Anything unowned or hostile is cleared. Other plugins'
  NPCs (Citizens) stay as they are and are logged, since they are not mobs." And: "Grass top on the dirt: keep as built."
  This replaces the leave-and-log rule above for pets, named mobs and other plugins' mobs in flat worlds.
  - How it was built (lead's choices, flagged to the head): a pet goes beside its owner if they're in a world it can go
    to, else to where they last stood safely outside flat worlds this server run, their respawn point, or the main
    world's spawn. Worlds it can go to are loaded, not flat and not the cave, which turns visiting mobs back. Where the
    owner last stood is kept in memory only, so after a restart the respawn point or spawn is used. An offline owner's
    chat line waits for their next join, also in memory.
  - A named mob or one on a fence's lead has no owner Waycave can find, so it has no owner's place, and stays and is
    logged. Another plugin's mob that nobody owns is cleared, as the owner's "anything unowned" says.
  - New Citizens NPCs are still refused in flat worlds, since nothing in the answer asked for them to be allowed.
- **Pet rescue tightened after the safety and QA reviews (K1126, the head's decisions, 2026-12-07).** These replace
  the matching choices in the bullet above.
  - A named mob is never deleted, hostile or not: it stays and is logged like any named mob.
  - Only a tamed owner counts as an owner. A mob on a lead, trusting a player or liked by an allay stays and is logged.
  - A pet goes only to a spot that passes the safety check at the moment of the move, each candidate place rechecked and
    nudged to a safe spot within three blocks if needed. If none passes, it stays and is logged. The lead comes off only
    after the pet has arrived.
  - The owner is told only after the move succeeds, so the chat line never says something that didn't happen. A failed
    move is retried quietly, three tries in all, then the pet stays and is logged. This replaces "with a clear chat line
    to the owner first" from the owner's answer; the head made the call so a line can't promise a move that failed.
  - Logs give the kind of mob, the world and what happened, with no player names, pet names or coordinates.
  - A cleared mob drops what it held, wore or carried where it stood.
- **Playing in a flat world (K1126, owner's answers in a dialog, 2026-12-07, relayed by the head).** Waygate margin:
  stays 2 blocks. Game mode: "Always creative". Player-vs-player damage: "Off -- cant break bedrock at bottom though".
  - How it was built (lead's choices, flagged to the head): everyone in a flat world is put in creative once Multiverse
    has set the world's own mode, on the way in, at join and after a reload, and any change to another mode is
    refused. `waycave.admin.keepmode`, the cave's existing node, keeps a player's own mode there too; nobody has it by
    default. On the way out nothing is given back: Multiverse's mode for the next world applies, or where it sets none,
    that world's own mode or the server's default. A player who goes from a flat world into the cave isn't given
    creative back when they leave it.
  - Player-vs-player damage is off by refusing every hit to a player from an entity in a flat world, and block
    explosions. With no mobs there, every such hit comes from a player: a blow, an arrow, a trident, a thrown potion,
    TNT or a crystal. Being set on fire by an entity and harmful effects from a splash potion, a cloud or a tipped arrow
    are refused too. Fire or lava a player places isn't traced to them; creative mode keeps players safe from it.
  - The bottom layer of a flat world can't be broken by anyone, admins included, with no permission to skip it: not by
    hand, an explosion, a piston, fire or an entity. That layer is bedrock in Waycave's ground and in the classic flat
    world, and creative players could otherwise break bedrock. Admins can still change it with `/setblock` or `/fill`.
    This is the simplest rule that keeps anyone from digging through to the void.
