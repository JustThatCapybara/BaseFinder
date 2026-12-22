# Base Finder (Fabric client mod, Minecraft 1.21.11)

Scans the chunks the server has sent you (up to 32 chunks out) for chests, barrels,
shulkers, ender chests, beacons, diamond/netherite/emerald/gold blocks, etc.

When it finds a base you get, in chat: BASE FOUND, whether it looks raided,
the chunk, the block and its coordinates, how many chests there are and how far away it is.
A purple line leads to it (visible through walls) with a tall purple beam on the spot.

## Group detection and underground filtering
- Surface storage is ignored; detections must be at least 4 blocks below the local surface.
- A single chest or small group is ignored by default.
- Default alert requires at least 8 underground storage blocks and a nearby group of at least 4.
- Storage blocks within 3 blocks of each other are treated as one room/group.
- Example: 1 chest = ignored; 45 nearby underground chests = alert.

## Raided or not (a guess from chest counts and layout)
- 15 or more chests/barrels/shulkers = LIKELY NOT RAIDED
- 4 or fewer = LIKELY RAIDED (2 chests side by side = one double chest left)
- gaps in rows of chests also count as a sign of looting
- anything in between = UNSURE
The game does not send chest contents to the client, so this can never be certain.

## Build with GitHub (nothing to install)
Upload everything in this folder to a GitHub repository. The Actions tab builds the jar
(.github/workflows/build.yml). Download "basefinder-jar" from the finished run.

## Install
Fabric Loader + Fabric API for 1.21.11, then put the jar in .minecraft/mods.

## Commands
/basefinder toggle
/basefinder radius <1-32>
/basefinder threshold <1-100>   (lower = more sensitive, default 4)
/basefinder full <n>            (n+ chests = not raided, default 15)
/basefinder raided <n>          (n or fewer chests = raided, default 4)
/basefinder clear               (remove purple lines)
/basefinder reset               (forget everything and rescan)
