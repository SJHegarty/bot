# Liero 1.33 Binary Decompilation Notes (`LIERO.EXE` -> `Liero 1⅓`)

## Source Binary
- **Archive**: `lierov133winxp.zip` (official Liero 1.33 freeware distribution from `liero.be`, WTFPL license)
- **Executable**: `assets/LIERO.EXE` (135,856 bytes, dated 1999-02-13)
- **SHA-256**: `e45653ab0f915238f7394b2846b70288d0cc35a2595debc2a49502078398c7d1`
- **Format**: Unpacked 16-bit MS-DOS MZ executable compiled with **Borland Turbo Pascal 7.0**
- **MZ Header**: `hdr_size = 0x1770` (6,000 bytes), `img_size = 0x1fb40` (129,856 bytes), `relocs = 1,492`, Entry `CS:IP = 0000:e4a7` (file `0x0fc17`), Stack `SS:SP = 2127:fff0`, Data Segment `DS = 0x1971` (file `0x1ae80`, initialized static data = 25,648 bytes).

## Code Segment Map (9 Turbo Pascal Units)
| Segment | File Offset Range | Size | Role |
|---|---|---|---|
| `0x0000..0x0e7d` | `0x01770..0x0ff40` | 59,344 B | `MAIN_GAME` (28 procedures, 20,943 asm lines — game loop, worm physics, weapons, rope, AI, level gen) |
| `0x0e7d..0x0ea2` | `0x0ff40..0x10190` | 592 B | Utility unit |
| `0x0ea2..0x0ec2` | `0x10190..0x10390` | 512 B | Utility unit |
| `0x0ec2..0x102c` | `0x10390..0x11a30` | 5,792 B | VGA Mode 13h / blitter unit (`NRColourBegin`/`NRColourEnd` at `0x10fd2`/`0x11069`) |
| `0x102c..0x135c` | `0x11a30..0x14d30` | 13,056 B | SMIX Sound Blaster DMA / XMS mixer unit |
| `0x135c..0x149c` | `0x14d30..0x16130` | 5,120 B | Keyboard IRQ / timer / DOS I/O unit |
| `0x149c..0x14ba` | `0x16130..0x16310` | 480 B | Helper unit |
| `0x14ba..0x14dd` | `0x16310..0x16540` | 560 B | Helper unit |
| `0x14dd..0x1971` | `0x16540..0x1ae80` | 18,752 B | Borland Turbo Pascal 7.0 `System` RTL (`mov dx, 0x1971; mov ds, dx` at `0x16540`) |

## Exact Static Data Tables Loaded Directly from `LIERO.EXE`
At runtime, `LieroExeData.java` opens `assets/LIERO.EXE` directly and parses every table from its authentic file offset:
- `0x1aea8` (32 B): `materials` bitset 5 (worm-passable / see-through mask)
- `0x1aef0` (28 B): `aiParams` (2 × 7 × uint16 CPU AI tuning parameters)
- `0x1af14` (270 B): 30 sound names (`String[8]` Pascal strings)
- `0x1b346` (816 B): 24 `NObjectType` parallel arrays (secondary projectiles: dirt, blood, shells, shrapnel, splinters)
- `0x1b676` (560 B): 40 weapon names (`String[13]` Pascal strings: `SHOTGUN` through `GAUSS GUN`)
- `0x1b8a6` (2,360 B): 40 `Weapon` parallel arrays (all 49 attributes per weapon + `weapOrder[40]`)
- `0x1bdd4` (9 B) & `0x1c1ea..0x1c207`: 9 terrain `Texture` descriptors
- `0x1c212..0x1c2e0` (206 B): 14 `SObjectType` parallel arrays (explosions, smoke, muzzle flashes, teleporter)
- `0x1c2e0` (160 B): `materials` bitsets 0..4 (dirt, dirt2, rock, background, worm-collision)
- `0x1c41e` (1,024 B): `sintab` (256 × int32 16.16 fixed-point `sin`/`cos` lookup table)
- `0x1c825` (16,001 B): `font` (250 × 8×8 bitmap glyphs with variable advance width in byte 63)
- `0x206a6` (768 B): VGA 256-color 6-bit RGB palette (scaled ×4 to 24-bit RGB)

## Physics Constants Extracted from 16-bit x86 Immediate Operands
All core simulation constants are read straight out of `LIERO.EXE`'s x86 instructions (16.16 fixed point, 70 Hz tick rate):
- `WormGravity = 1500` (`0x3bde`/`0x3bd7`), `JumpForce = 56064` (`0x3327`/`0x332d`)
- `WalkVelLeft/Right = 3000` (`0x3f97`/`0x4018`), `MaxVelLeft/Right = ±29184` (`0x3f8c`/`0x400d`)
- `WormFric = 89/100` (`0x39bd`/`0x39c7`), `AimFric = 83/100` (`0x3003`/`0x300d`)
- `MinBounceUp/Down/Left/Right = ±53248` (`0x3a06..0x3b7d`)
- `NRInitialLength = 4000` (`0x32d7`), `NRAttachLength = 450` (`0xa679`), `NinjaropeGravity = 1000` (`0xa895`)
- `NRMinLength = 170` (`0x3206`), `NRMaxLength = 4000` (`0x3229`), `NRPullVel/ReleaseVel = 24` (`0x31d0`/`0x31f0`)

## Companion Binary Formats
- `assets/LIERO.CHR` (35,028 B): 10-byte header (`Liero\0\2\x10\x10\x6e`), followed by 110 large 16×16 sprites, 4-byte gap, 130 small 7×7 sprites, 4-byte gap, and 110 text/UI 4×4 sprites. **Stored in column-major order (`x` outer, `y` inner)** — transposed on load so worms and projectiles render upright.
- `assets/LIERO.SND` (471,754 B): 2-byte count (`30`), 30 × 16-byte directory entries (`name[8]`, `uint32 offset`, `uint32 length`), followed by signed 8-bit 22,050 Hz PCM sound effects.