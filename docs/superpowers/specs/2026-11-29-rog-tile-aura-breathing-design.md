# The Asus ROG tile breathes red (Aura Breathing)

Chris asked for the ROG eye on Home's Asus ROG tile to breathe red like the logo on his ASUS laptop.

## What ASUS's breathing is

ASUS describes Aura's Breathing effect as "pulsating the lights from 0-100% luminosity in your chosen
color" (rog.asus.com, "How to configure your PC's RGB lighting with Aura Sync"), and red is Aura's default
colour. ASUS publishes no cycle time; Armoury Crate offers slow, medium and fast. We take medium as one
breath every 4 seconds.

## The design

- The ROG eye on the Asus ROG tile (Moonlight, `HomeTiles.Shortcut.MOONLIGHT`) is tinted, every frame, a
  colour between **unlit** and **Aura red**:
  - unlit: `#4A4A50`, a graphite a little lighter than the tile's own gradient (`#3C3C3F` to `#0A0A0B`), as
    the lid's logo shows with its light off, so the eye never disappears;
  - Aura red: `#FF0000`.
- Over one 4 s breath the luminosity is `L = sin²(π·t/4 s)`: unlit at 0 s, full red at 2 s, unlit at 4 s,
  smooth at both ends. The two colours are mixed in linear light (sRGB decoded, mixed, encoded), so the fade
  is even to the eye, as an LED's is.
- No glow: only the eye's own colour changes; nothing is drawn around it.
- The phase comes from the clock (`SystemClock.uptimeMillis() % 4000`), so the breath carries on smoothly
  when the tile moves, and any copy of the tile breathes in step.
- It runs only while the eye is seen: attached, its window visible and focused, and within the screen.
  Every new colour redraws Home's whole 1440p page, so: Home behind an app, the screensaver or standby
  schedules nothing; the gear's panel or an app's options over Home (which take the focus, Home only
  frosted behind them) stop it; scrolled out of sight it draws nothing and looks again every 250 ms; a frame
  whose colour hasn't moved isn't drawn. (Measured on the TV with the first version: Home kept drawing
  24+ frames a second behind the idle gear panel.)
- 10 updates a second (every 100 ms), Chris's pick: each one redraws Home's whole 1440p page, about 47 ms on
  the bedroom TV's chip (measured with framestats), so 30 a second couldn't keep up and held Mango at about 75%
  of a core; 10 costs about a third of that, and a 4 s fade at 10 steps still reads as a smooth breath.
- With Android's animations turned off (animator duration scale 0), the eye is steady Aura red.
- Edit Home Screen moves the same view, so the tile keeps breathing wherever it's put. Only Home's tile
  breathes; the Streaming Store's Deleted from Home row and the options sheet keep the white eye.

## Units

- `ui/AuraBreathing.kt`
  - `colorAt(phase: Float): Int`, phase 0..1 of a breath, pure.
  - `attach(view: ImageView)`: starts and stops the breathing with the view's window visibility and
    attachment; keeps nothing alive after the view goes.
- `HomeTiles.fill`: attaches the breathing to the Moonlight tile's glyph.

## Tests

- `AuraBreathingTest` (Robolectric): unlit at 0, full red at 0.5, symmetric, rising to the peak, steady red
  with animations off; an attached, shown view's tint changes as time passes, and stops being scheduled once
  its window is hidden or it's detached.
- A Home tiles test: the Moonlight tile's glyph breathes, other tiles' glyphs don't.
