# Waycave palettes and choosing one

Status: palettes and the preview are built (0.10.0, not released). Choosing a palette with a seed block is a design
note only. Nothing below the "Choosing a palette" heading is built.

## What a palette is

A palette is a named look in `plugins/Waycave/palettes.yml`: rock layers, floor and carpets, plants where people walk
and overgrowth where they can't, hanging curtains, light set in hollows and cracks, shelf growths and groves, the water,
the signature feature, the color balance it aims for, and the ambient particles and sounds. Six ship with Waycave:
Waywillow (cool, lush), Waymaple (warm canyon), the round 8 looks Warpglow and Palebloom with their sparse curtains as
picked, and `warpglow-full` and `palebloom-full`, the same two with thicker curtains (`hang-cover` 0.5). The owner asked
for both versions of each (2026-12-01) and will drop the ones not needed later. A server adds its own by adding a
file in `plugins/Waycave/palettes/`, in the same format (K975); the comments at the top of `palettes.yml` explain every
key, and the README's "Your own looks" section has an example. An id is lowercase letters, digits, `_` and `-`, up to
24 characters, and doesn't start with `-`.

Every block must be on Waycave's safe list (`Palette.SAFE_SOLID`, `SAFE_LIP`, `SAFE_DECOR`, with particles and sounds on
their own lists). Nothing that falls, burns, flows, hurts, spawns, opens a menu, teleports or is worth taking. A palette
naming anything else is refused whole, and the console says which block and why. Since K975 that includes the blocks in
`sig:` and `gates:`, and `/gate look` lists every refusal with its file. If every palette is refused, the
preview doesn't build at all.

The cave's shape comes from its own seed. The palette only changes what it's made of, so the same seed in two palettes
gives the same cave in two materials.

## Choosing a palette (design note, not built)

Modelled on how TARDIS lets a player pick a console by placing a seed block. Here it is admin-only, because the cave is
shared by everyone on the server.

1. **Where:** a pedestal in the preview gallery, one per palette, each topped with that palette's signature block (for
   example moss for Waywillow, a red mushroom block for Waymaple).
2. **How:** an admin with `waycave.admin.palette` right-clicks a pedestal, or holds that palette's seed block and uses
   `/gate palette <id>`. A menu shows the palette's name, its blocks and two choices: preview it (rebuild only the preview
   cavern) or use it for the next cave build.
3. **Confirm:** using it for the real cave asks a second time and says what will change: the next `/gate replan build`
   uses it, and nothing already built changes until then.
4. **Saved:** the choice goes in `cave.yml` as `palette: <id>` next to the cave's seed. Changing it never changes the seed.
5. **Safe defaults:** with no choice saved, the cave's seed picks a palette, so every server still gets its own look. A
   palette that is later refused (a block removed from the safe list, a typo) falls back to the seed's pick and warns
   admins, never to an unsafe block. Players without the permission see the pedestals as plain decoration and get no menu.
6. **Seed blocks:** no new item. The seed block is a normal block the admin already holds; nothing is crafted, dropped or
   given, so nothing can be duplicated or traded.

Open questions for the owner: whether a palette can differ per wing (each group's cavern its own palette), and whether
to let admins enter a seed by hand as well as rolling one.
