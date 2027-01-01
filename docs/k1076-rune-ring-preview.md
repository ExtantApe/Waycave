# K1076 rune ring preview

A look-only preview of the rune ring portal, for a throwaway test server. It has no travel, no permission and no gate behind it. The real portal comes after the owner has seen this and picked the look.

## What you see

A ring of twelve glowing rune marks, about 3 blocks tall, 14 blocks in front of you. Far away (12 blocks or more) the runes are dim. Walking closer lights them one by one. Inside 3 blocks all twelve are lit, with a label: the destination name and "Stand still to travel". Standing inside the ring starts a 5 second count. At the end it says this is a preview.

Three looks: `moon` (pale blue), `ember` (amber), `moss` (green). `calm` turns the particles off.

## Commands (admins with `waycave.preview`, on a throwaway server only)

- `/cavepreview rune moon`, `rune ember`, `rune moss`: places the ring 14 blocks ahead of you
- `/cavepreview rune calm` and `rune calm off`: particles off and on
- `/cavepreview rune off`: removes it

The preview only works where the folder holds the file `waycave-throwaway-server` and the server listens on 127.0.0.1, the same rule as the cave preview.

## Tested

`RunePreviewTest` (lighting steps, no sudden flash, 5 second count) and `test/rune-preview.mjs` on Paper 26.3 with one bot: no rune lit at 14 blocks, 8 of 12 at 6 blocks, all 12 at 2 blocks, calm answers, off removes everything, no errors. Bots cannot judge looks, and the label text and particles are not read back. Nobody has seen it in a real game client.
