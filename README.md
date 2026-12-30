# Approaching Darkness

Minecraft **1.12.2 Forge** mod. Every **new-moon night** (moon phase 4) is pitch
black with no natural light. All other nights, daytime and other dimensions are
untouched vanilla.

## What it does

- **New-moon blackout** - when the overworld moon phase is `4` (New Moon) and
  night has fallen (vanilla clear-sky night ticks `12541..23459`), natural light
  is removed completely:
  - Server: `World.calculateSkylightSubtracted` returns `15`, which
    `WorldServer.tick` stores into the real `skylightSubtracted` field, so sky
    light is `0` everywhere open to the sky. Block-light checks, mob spawning,
    daylight detectors and similar use the real dark value.
  - Client: the sky dome, sunrise/sunset glow, sun, moon, stars and clouds are
    skipped; fog and the clear color are pure black; the lightmap's moonlight
    factor and minimum-light baseline (`0.95/0.96 -> 1.0`, `0.05/0.03 -> 0.0`)
    are removed so even the gamma slider cannot lift the darkness.
  - **Block light still works**: torches, lava, glowstone and other emitters
    light the world normally. The moon phase 4 texture in 1.12.2 is a dark
    opaque square drawn additively, so the whole sky pass is suppressed rather
    than dimmed.
- **Normal nights stay normal** - phases 0-3 and 5-7 keep vanilla moonlight.
- **Daytime and other dimensions** - never affected.

## Commands

Root `/approachingdarkness`, aliases `/ad` and `/darkness` (works from console
and players, no op level needed).

| Command | What it does |
| --- | --- |
| `/ad status` | Shows current moon stage, tonight's stage, world day/tick/clock, and whether the pitch-black blackout is active now / will be tonight. |
| `/ad moon` or `/ad moon get` | Same as `/ad status`. |
| `/ad moon set <0-7\|name>` | Sets the moon stage **for tonight** (the current night or the upcoming one). Names: `full`, `waning_gibbous`, `last_quarter`, `waning_crescent`, `new`, `waxing_crescent`, `first_quarter`, `waxing_gibbous`. |
| `/ad moon next` | Advances tonight to the next moon stage. |
| `/ad moon list` | Lists all 8 stages and marks tonight's stage. |

Example test flow:

```
/ad moon set new        # stage 4 for tonight (shifts whole days, keeps time of day)
/time set night         # or wait for night
/ad status              # Pitch-black new-moon night now: ACTIVE
```

Setting a stage changes only whole days in `worldTime` (0-7 days forward; the
time of day is preserved), so the vanilla moon cycle continues normally after
tonight. The command sends `SPacketTimeUpdate` immediately so the client's sky
switches at once.

### Moon stages

| Stage | Name |
| --- | --- |
| 0 | Full Moon |
| 1 | Waning Gibbous |
| 2 | Last Quarter |
| 3 | Waning Crescent |
| **4** | **New Moon - pitch-black night** |
| 5 | Waxing Crescent |
| 6 | First Quarter |
| 7 | Waxing Gibbous |

## Implementation

A tiny zero-dependency ASM coremod (`FMLCorePlugin`, `@SortingIndex(1001)` so it
runs after Forge's deobfuscation transformer):

- `World.calculateSkylightSubtracted(F)I` (`func_72967_a`) post-hooked with
  `DarknessHooks` (returns `15` during blackout; the vanilla tick copies that
  into the real skylight subtraction field).
- `World.getSunBrightnessBody(F)F` post-hooked with
  `DarknessHooks.adjustSunBrightness` (returns `0` during blackout).
- `RenderGlobal.renderSky(FI)V` (`func_174976_a`) and
  `RenderGlobal.renderClouds(FIDDD)V` (`func_180447_b`) wrapped to skip while
  `ClientHooks.shouldSkipSky()` is true.
- `EntityRenderer.updateLightmap(F)V` (`func_78472_g`) constants `0.95F/0.96F`
  and `0.05F/0.03F` routed through `ClientHooks.lightScale` / `lightOffset`.
- `EntityViewRenderEvent.FogColors` sets fog RGB to `(0, 0, 0)`.

Pure rules live in `com.approachingdarkness.rules.DarknessRules` (moon phase
from world time, vanilla clear-sky night window, phase parsing, tonight-phase
selection) and are unit tested without Minecraft.

No MixinBooter or other runtime dependency is required.

## Build and verification (CI only)

`.github/workflows/build.yml`:

1. `build` - ForgeGradle 2.3 / Gradle 4.10.3 / Java 8 build + 19 JUnit tests
   (`DarknessRulesTest` 9, `TransformerTest` 7 against synthetic MCP/SRG classes,
   `RealClassTransformerTest` 3 against the real 1.12.2 `World`, `RenderGlobal`
   and `EntityRenderer` class files) and jar checks.
2. `runtime-smoke` - installs a real headless Forge 1.12.2 server, puts the
   built mod jar in `mods/`, runs with `-Dapproachingdarkness.selftest=true` and
   asserts `APPROACHING_DARKNESS_TEST_RESULT: PASS`:
   - new-moon midnight -> `getSkylightSubtracted()==15`, open-sky light `0`
   - new-moon noon -> `0`, open-sky light `15`
   - full-moon midnight -> vanilla `11`, open-sky light `4`
   - `/ad moon set new` -> world time shifted to the new-moon day, then midnight
     -> open-sky light `0`

Download the built jar from the workflow artifact
`approachingdarkness-build-1.12.2-forge` (file
`approachingdarkness-1.12.2-forge-1.0.0.jar`).

## License

MIT
