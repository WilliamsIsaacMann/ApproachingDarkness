# Approaching Darkness

Minecraft **1.12.2 Forge** mod. Every **new-moon night** (moon phase 4) is pitch
black with no natural light once the sun is fully gone. All other nights,
daytime and other dimensions are untouched vanilla.

## What it does

- **New-moon blackout** - when the overworld moon phase is `4` (New Moon) and the
  whole rendered sun is below the horizon (time-of-day ticks `13803..22197`),
  natural light is removed completely:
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
- **Blackout starts only when the sun is fully gone** - vanilla mob-night starts
  at tick 12541 while the sun quad is still visibly above the horizon; the full
  sun quad leaves at tick 13803 (about 19:49 on the clock). The blackout starts
  exactly then and ends when the sun reappears at tick 22198 (about 04:12).
- **Normal nights stay normal** - phases 0-3 and 5-7 keep vanilla moonlight.
- **Daytime and other dimensions** - never affected.

## Commands

Root `/approachingdarkness`, aliases `/ad` and `/darkness` (works from console
and players, no op level needed).

| Command | What it does |
| --- | --- |
| `/ad status` | Shows current moon stage, tonight's stage, world day/tick/clock, and whether the pitch-black blackout is active now / will be tonight. |
| `/ad night [0-7\|name]` | Sets the stage **for tonight** and jumps the clock straight to that night's midnight (`18000`) on the correctly phased day. Defaults to `new`, so `/ad night` / `/ad night new` gives an immediate pitch-black new-moon midnight. |
| `/ad moon set <0-7\|name> [now]` | Sets the stage **for tonight** and keeps the time of day. Add `now` to also jump to that night's midnight. The choice is remembered for tonight: if vanilla `/time set` resets the world day counter (and so the moon phase) before that night ends, the mod shifts whole days back so tonight still has the requested stage. |
| `/ad moon clear` | Forgets a remembered stage; the clock is not changed and future nights follow the vanilla cycle. |
| `/ad moon get` | Same as `/ad status`. |
| `/ad moon next` | Advances tonight to the next moon stage. |
| `/ad moon list` | Lists all 8 stages and marks tonight's stage. |

Names: `full`, `waning_gibbous`, `last_quarter`, `waning_crescent`, `new`,
`waxing_crescent`, `first_quarter`, `waxing_gibbous`.

### Fastest test

```
/ad night new      # jump straight to midnight of a New Moon night
/ad status         # Pitch-black new-moon night now: ACTIVE
```

Or, keeping your current time of day and letting the night arrive naturally:

```
/ad moon set new   # stage 4 for tonight (shifts whole days, keeps time of day)
/ad status         # Stage for tonight: 4 (New Moon) [remembered]
```

Wait until the sun is fully gone (clock ~19:49 onward): the sky, moon, stars,
clouds and all natural light go pitch black. Torches/lava still light blocks.

### 1.12.2 `/time set` trap

In 1.12.2 vanilla `/time set <number>` (including `/time set night`, which sets
`13000`, and `/time set midnight`, `18000`) writes the **absolute** world time,
which resets the day counter to day 0 - and day 0 is a **Full Moon** (phase 0).
So `/ad moon set new` followed by `/time set 13000` used to land on a full-moon
evening and nothing happened.

The mod now remembers the `/ad` stage chosen for tonight. During the evening
and night (`12000..22198`) it checks the phase and, if `/time set` changed it,
adds whole days to restore the requested stage and immediately sends
`SPacketTimeUpdate` so the client updates. The memory clears when that night
ends at dawn. `/ad night new` avoids the issue entirely and jumps straight to
the blacked-out midnight.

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
- `stage/MoonStageEnforcer` (Forge `TickEvent.ServerTickEvent`) remembers the
  `/ad` stage for tonight and repairs the phase after `/time set`.

Pure rules live in `com.approachingdarkness.rules.DarknessRules` (moon phase
from world time, sun-fully-gone window `13803..22197`, phase parsing,
tonight-phase selection) and are unit tested without Minecraft.

No MixinBooter or other runtime dependency is required.

## Build and verification (CI only)

`.github/workflows/build.yml`:

1. `build` - ForgeGradle 2.3 / Gradle 4.10.3 / Java 8 build + 21 JUnit tests
   (`DarknessRulesTest` 11, `TransformerTest` 7 against synthetic MCP/SRG classes,
   `RealClassTransformerTest` 3 against the real 1.12.2 `World`, `RenderGlobal`
   and `EntityRenderer` class files) and jar checks.
2. `runtime-smoke` - installs a real headless Forge 1.12.2 server, puts the
   built mod jar in `mods/`, runs with `-Dapproachingdarkness.selftest=true` and
   asserts `APPROACHING_DARKNESS_TEST_RESULT: PASS`:
   - new-moon midnight -> `getSkylightSubtracted()==15`, open-sky light `0`
   - new-moon sunset while the sun is still visible (tick 13000) -> not blacked out
   - new-moon tick 13803 (sun fully gone boundary) -> blacked out, open-sky light `0`
   - new-moon noon -> `0`, open-sky light `15`
   - full-moon midnight -> vanilla `11`, open-sky light `4`
   - `/ad moon set new`, then a hostile vanilla `/time set 18000` (which resets
     the day counter to phase 0) -> enforcer restores day 4 midnight, open-sky
     light `0`, and the remembered stage clears after dawn
   - `/ad night new` -> jumps straight to the correctly phased midnight, open-sky
     light `0`

Download the built jar from the workflow artifact
`approachingdarkness-build-1.12.2-forge` (file
`approachingdarkness-1.12.2-forge-1.0.1.jar`).

## Branding

The project avatar, description banner and mod `icon.png` are **real in-game
Minecraft 1.12.2 screenshots** of this mod's new-moon blackout, captured by
Minecraft's own `ScreenShotHelper` in the headless real-client CI workflow
`.github/workflows/client-capture.yml`. The original 1920x1080 frames live in
`branding/screenshots/`; `python3 tools/make_branding.py` only square-crops and
resizes them (no painted or synthesized artwork).

## License

MIT
