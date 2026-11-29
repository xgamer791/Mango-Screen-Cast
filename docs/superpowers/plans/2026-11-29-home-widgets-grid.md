# Home widgets in the app grid: implementation plan

> For agentic workers: implement task by task (superpowers:subagent-driven-development), TDD, frequent commits.

**Goal:** the spec `docs/superpowers/specs/2026-11-29-home-widgets-grid-design.md`: Weather and Spurs widgets as items
in Home's 6-column app grid at Apple's sizes (Small 1×1 125×125 dp, Medium 2×1 274×125, Large 2×2 274×255), movable
and resizable through hold-OK and Edit Home Screen, opening full-screen pages on OK.

**Where:** worktree `/tmp/msc-home`, branch `claude/home-widgets-grid` (from `origin/claude/liquid-glass-panel`).
Android TV app under `android-tv/`; code in `app/src/main/java/com/mangoscreencast/tv/` (`ui/`, `ui/home/`).

**Run tests:** `cd /tmp/msc-home/android-tv && export JAVA_HOME=$(/usr/libexec/java_home -v 21) && ./gradlew -q
:app:testDebugUnitTest --tests '<pattern>'`; results in `app/build/test-results/testDebugUnitTest/*.xml`. All tests
(`./gradlew -q :app:testDebugUnitTest`) must stay green. Robolectric tests use `@Config(sdk = [34], application =
Application::class, qualifiers = "w960dp-h540dp-xhdpi")`; Robolectric leaves windows GONE and unfocused
(`dispatchWindowVisibilityChanged`/`dispatchWindowFocusChanged` in tests when a view depends on them).

**Mockups to match (real data):** `~/mango-widgets-design/sizes.png`, `weather-full.png`, `spurs-full.png`,
`grid-rest.png`, `grid-rows.png`, `grid-edit.png`; their HTML/CSS (exact type sizes in px at 1920×1080 = 2 px per
dp) in `~/mango-widgets-design/render.mjs`.

**House rules:** Lucide icons only (`ic_lucide_*` vector drawables; make new ones with
`python3 -I tools/catalog/to_vector.py <lucide-static svg> <name> 24 '#FFFFFFFF' '<note>' > res/drawable/ic_lucide_<name>.xml`,
the SVGs are in `~/mango-home-customizer/assets/package/icons/`); one end-of-row glyph (`ic_lucide_arrow_up_right`);
Mango's fonts only (Inter Display regular/medium/semibold via `ResourcesCompat.getFont`); words white or `#DADFE7`,
the only colour the live dot `#FF453A` and the destructive red already used for Delete App; comments in the house's
plain voice (what and why, as the surrounding code writes them). Commit messages like `TV app: <what changed>` with
the line `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Don't push.

## Task A: the data
- `ui/home/Weather.kt`: a full forecast from Open-Meteo: current (temperature, feels like, humidity, wind speed in
  mph and its compass words, UV index, day/night, code), the next 12 hours (time label, temperature, code, day/night),
  10 days (date, code, high, low, rain chance, sunrise, sunset). `url` asks for all of it. Keep `parse` of the old
  small answer working. Test against `src/test/resources/home/openmeteo_sa_full.json` (and the old fixture).
- `ui/home/Spurs.kt`: from a game's own feed (`espn_event_live.json`): each side's quarter scores and the game's
  leaders (points, rebounds, assists: short name and value) per side. From the team schedule
  (`espn_sa_schedule.json`): the next N games after a time (date, opponent abbreviation and short name, home or away,
  tip-off, where to watch by the existing `whereToWatch` rule). From the standings (`espn_standings_west.json`): the
  Western Conference by win percentage (rank, abbreviation, short name, wins, losses, games back). Tests field by field.

## Task B: the hub, the packing, the widgets at three sizes
- `ui/home/WidgetData.kt`: one per process (from `HomeWidgets`' fetching and `WidgetStore`): asks Open-Meteo and ESPN
  when due (as now; schedule and standings at most once a day, kept as the rows shown), keeps the answers, and tells
  listeners when something changed. Pages and widgets read it. `HomeWidgets` stops being a row on Home.
- `ui/home/HomeGrid.kt`: places a Home: `place(widgets: List<Placed widget: key, size, column, row>, apps: List<key>,
  columns = 6)`: widgets on their own cells (a widget overlapping an earlier one, or not fitting the columns, moves to
  the first place in reading order where it fits), then apps in order on the first free cells in reading order; returns
  each item's (column, row) and the number of rows. Also `moved(widget, direction, others)`: one cell that way, jumping
  over a widget in the way to the next place it fits, never out of the 6 columns (null if it can't move), and
  `resized(widget, size, others)`: its corner if the new size fits there, else the nearest place it does, and
  `firstFree(size, ...)` for a new widget. Tests: apps only; widgets anywhere (any column, the top row, a Large in row
  0) with apps flowing around them; overlaps resolved; moving in four directions including jumps and edges; resizing
  in place and when it must move.
- `ui/home/WidgetViews.kt`: `WeatherWidget` and `SpursWidget` drawn at a given size (Small, Medium, Large) as the
  mockups, from WidgetData; the Spurs before, during and after a game at each size (Large: quarter scores and
  leaders in and after a game, the next three games before one). Glass as now (`widgetGlass`), corners 21 dp, inset
  14 dp. Tests per size and state (texts shown); render each to PNG with Robolectric NATIVE graphics into /tmp to
  look at (don't commit PNGs).

## Task C: the grid, the options, Home
- `ui/AppGrid.kt`: items take 1×1, 2×1 or 2×2 cells laid out by `HomeGrid.place` (tiles stay 125×75; widgets their
  sizes); the dock grows upward for a widget in row 0 (as tall as its tallest item there); the focused-name title only for tiles; the dock's ends,
  scrolling into rows and lifting/moving work with spans. Keep every existing AppGrid behaviour and test.
- `ui/HomeTiles.kt` / `HomeScreenSettings`: widget items `widget:WEATHER`, `widget:SPURS` when on, each with its
  saved size and cell (new settings: size and column/row per widget; first time: Weather Medium at (0,0), Spurs Small
  at (2,0)); apps keep Home's order around them (`homeOrder` holds apps only).
- Edit Home Screen on a widget: lifted, arrows move it cell by cell anywhere (`HomeGrid.moved`), OK sets it down and
  saves its cell; on an app: as today.
- OK on a widget opens its page (Task D's activities; until then a stub intent); holding OK opens the options sheet:
  `AppOptionsActivity` for a widget key shows Small, Medium, Large (current ticked), Edit Home Screen, Remove Widget
  (red); picking a size saves it (`HomeGrid.resized`) and Home re-lays out; Remove Widget turns the widget off.
- `HomeActivity`: no widgets row; re-fills the grid when the Home Screen page or the options changed a widget (the
  `shown` comparison in `fillWall` includes them) and when WidgetData changes (widgets redraw in place).
- Tests: grid with widgets (positions, dock height, focus moves), options sheet rows and actions, HomeTiles keys.

## Task D: the pages
- `ui/home/WeatherPageActivity.kt`, `ui/home/SpursPageActivity.kt` (manifest entries; drawn with
  `Canvas1440Layout.setContentView`, on Mango's glass page background as SettingsActivity's), laid out as
  `weather-full.png` and `spurs-full.png` from WidgetData; Back returns to Home. Tests: what each shows from saved
  answers.

## Then
Full tests, push the branch, CI's APK on the TV (`adb install -r -i com.mangoscreencast.tv`), screenshots of Home, the
rows, the options sheet and both pages; tell the other session (Mango Screen One) to merge.
