# Home widgets in the app grid, at Apple's sizes, with full-screen pages

Chris (2026-11-29, after seeing the first widgets on the TV): let him select the widgets and move them anywhere,
snapping into place; they take too much room (his 13-inch iPad's are far smaller); use Apple's standard widget
sizes and grid, found with REA; make both interactive; pressing a widget opens more. Then: design both widgets at
every size and opened, Lucide icons only. Decided with him: widgets live **in the app grid** (any row, the top
one included), sizes **Small, Medium, Large**, pressing one opens a **full-screen page**. Mockups (real data,
3:45 PM 2026-11-29): `~/mango-widgets-design/` (sizes.png, weather-full.png, spurs-full.png, grid-*.png).

## What Apple does (REA, iPadOS 26.5 simulator, iPad Pro 13-inch (M5), `/tmp/rea-ipad-widgets/`)

- A Home Screen page with widgets is a grid of **6 columns × 4 rows in landscape** (4 × 6 portrait); one cell is
  one app or one small widget; pitch 197.5 × 196 pt.
- Small **1×1** (160 × 160 pt), Medium **2×1** (356 × 160), Large **2×2** (356 × 356), Extra Large 4×2 (not
  used here). Continuous corners 27.2 pt (17% of a small widget), content margins 17.56 pt (11%).
- Widgets are kept in **2-column blocks**: a medium asked for at column 2 snaps to column 1; small ones take any
  cell. Default filling: first free place in reading order, apps fill the holes.
- Edit words: "Edit Home Screen", "Edit Widget", "Remove Widget"; resizing ends on an allowed size class.
- Tapping a widget asks to launch its target (its app or a link in it).

## On the TV

- Home's grid is 6 columns (tiles 125 × 75 dp, 24 dp apart; rows 130 dp apart). Widgets are items in the same
  order (`homeOrder`, keys `widget:WEATHER`, `widget:SPURS`) and take cells:
  - **Small** 1×1: **125 × 125 dp**; **Medium** 2×1: **274 × 125 dp**; **Large** 2×2: **274 × 255 dp**
    (Apple's sizes scaled to the TV's grid; Large is a little short of square as TV rows are shorter).
  - Corners 21 dp continuous, content inset 14 dp (Apple's proportions).
- **Anywhere, any size** (Chris, after the REA findings: "make sure they can be resized and placed anywhere on the
  grid"): a widget keeps the cell its top-left corner is on (column, row), at any column where it fits (column +
  width ≤ 6) and any row, the top row included; Apple's 2-column blocks don't apply here. Apps fill the free cells
  around the widgets in Home's order (reading order, first free cell). Each widget's cell and size are saved.
- **Moving** (Edit Home Screen on a widget): the arrows move it one cell at a time in any direction; a widget in the
  way is jumped over to the next place it fits; it can't leave the 6 columns; OK sets it down. Apps move as today
  (through Home's order).
- **Resizing** (hold OK: Small, Medium, Large): the widget keeps its corner if the new size fits there, else moves
  to the nearest place it does.
- **The dock is apps alone** (Chris, on the TV: "I don't want widgets to be placed in the main bar, either above
  or below it"): no widget is ever in row 0 or reaches into it. Widgets go **above the dock** on the wallpaper,
  in two rows hung from the time (Chris: "move the widgets up closer to the time"): row -2's top 16 dp under the
  time (64 dp), row -1 a row (130 dp) lower, a Large taking both; or **under it** (rows 1 and on, with the apps
  round them). A widget saved in the dock by an earlier Mango goes to the nearest place out of it. Moving up or
  down jumps over the dock; nothing above it scrolls the grid. A new widget goes to the first place it fits from
  the top row down, then under the dock. At first: Weather Medium at (0, -2), the Spurs Small at (2, -2).
- **Same size, focused or not** (Chris: "force all widgets to be the same size"): a widget doesn't grow with the
  focus; a 3 dp white outline (90%) inside its edge says it has it, and it lifts on its shadow.
- **The Weather card wears the sky** (Chris: "improve the visuals on the weather card"): its glass takes a wash
  of the sky's tone, deeper at the top and thinning to the frost (clear #2F6FC4, partly cloudy #4672A8, overcast
  or fog #56647A, rain/snow/storms #3E4B5E, night #172038; 60% to 18%), as Apple Weather's widget wears the sky;
  spacing parts its sections, not rules; now is white and semibold, the other hours grey; hour icons 16 dp.
- **In the rows** a widget's top is its row's top (tiles' tops, as the mockup), a Small or Medium ending 5 dp above
  the next row and a Large 5 dp above the row after.
- **A widget without fresh data** (just started, or the network down over 3 hours) keeps its cell and shows its
  name ("San Antonio", "Spurs") and "Updating…", so nothing on Home jumps.
- **A new widget** (turned on from the Home Screen page) goes to the first place it fits just above the dock, then
  the row over that, then under the dock in reading order.
- Widgets are focusable like tiles (Apple TV's focus: they lift and grow a little). Moving through the grid goes
  to the nearest item in that direction.
- **OK** on a widget opens its full-screen page. **Holding OK** opens its options sheet: Small, Medium, Large (the
  current one ticked), Edit Home Screen, Remove Widget (red). Remove Widget turns it off (the Home Screen page's
  switch shows Off; turning it on again places it as a new widget).
- The widgets row above the dock (HomeWidgets as a row) goes; its fetching and keeping stay, shared by the grid's
  widgets and the full-screen pages.

## The widgets (Mango's system: Inter Display, Liquid Glass, white and #DADFE7 words, Lucide icons; the one colour is
the live dot #FF453A)

- Weather: Small (place, temperature, sky, H/L); Medium (+ next 5 hours); Large (+ 5 days with range bars on one
  scale and a dot for now).
- Spurs: Small (both logos; day and time, or the score with the live dot and clock); Medium (sides, records, time
  or score, where to watch, arena); Large (+ quarter scores and the game's leaders during or after a game; before
  one, the next three games).

## Full-screen pages (WeatherPage, SpursPage: activities drawn at 1440p on Mango's glass page)

- Weather: place, the temperature very large, sky, H/L, feels like; wind, humidity, UV index, sunset; the next 12
  hours; 10 days with range bars and the chance of rain when it's 10% or more.
- Spurs: the two sides large with the score (live dot and clock) or the tip-off time, where to watch and the arena;
  quarter scores; leaders (points, rebounds, assists); the next five games with their channels ("TV not
  announced" when ESPN lists none); the Western Conference's first eight with the Spurs' row lit.

## Data

- Open-Meteo, San Antonio: current (temperature, feels like, humidity, wind, UV, day/night, code), 12 hours, 10 days
  (code, high, low, rain chance, sunrise, sunset), every 30 minutes.
- ESPN: the team feed and today's game's own feed as now; the schedule (about 1 MB) and the standings (about 165
  KB) at most once a day, kept as the few rows shown.

## Tests

Packing (blocks, holes, top row, order), the grid's layout and focus with widgets, the options sheet's rows and
what they do, each widget at each size from saved real answers, the pages' contents from saved answers, the new
data parsing (hours, 10 days, linescores, leaders, schedule, standings).
