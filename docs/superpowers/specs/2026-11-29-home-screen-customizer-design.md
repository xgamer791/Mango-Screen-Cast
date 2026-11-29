# Home Screen: a customizer in the gear's panel, and Weather and Spurs widgets on Home

Chris asked (2026-11-29) to replace the panel's Google Home tile with a Home Screen button that turns the
whole slide-out panel into a Home Screen customizer: widgets for Home, Light or Dark theme (Light is what
there is today), and removing apps in bulk. Then: a beautifully designed Spurs widget (when they play, who,
where to watch) and a weather widget for San Antonio by default, "like Apple would design them, minimalist
and beautiful". Decided with him in the brainstorm (mockups in `~/mango-home-customizer`):

- Mango's own widgets, not Android app widgets.
- Weather and Spurs only. No team picker: the widget is the Spurs.
- On the wallpaper above Home's top row, display only (never focused).
- Light and Dark, no Automatic.
- Remove Apps does what Delete App does, for each app picked.

## 1. The panel

- `PanelTiles`: the Google Home tile becomes **Home Screen** (Lucide `house`), in the same place. Google
  Home's smart-home screen leaves the panel.
- Home Screen opens a page inside the panel the way Sleep timer does: the page covers the panel's tiles,
  the focus goes to its first row, Back returns to the tiles (on Remove Apps, Back returns to the Home
  Screen page), the gear closes the whole panel as always. Every colour on it comes from the panel's `ink`
  (GlassInk) and repaints with it (`dress`), as the Sleep timer page's rows do.
- The page, under the title "Home Screen":
  - **Widgets**: `Weather` and `Spurs` rows, each saying `On` or `Off` at its end; OK turns it the other
    way.
  - **Theme**: `Light` and `Dark` rows, Lucide `check` at the end of the one in use; OK picks it.
  - **Apps**: `Remove Apps`, ending in Lucide `arrow-up-right` (the one end-of-row glyph).
- Remove Apps, a second page: every tile on Home in Home's order, each row starting with Lucide `circle`
  (`circle-check` when picked); OK picks or unpicks. Under them a red `Remove N Apps` row (hidden while none
  is picked). OK on it asks once, as tvOS does: "Delete N apps?" (Cancel with the focus, Delete red). Then,
  for each picked app, exactly what Delete App does: an app the TV can uninstall goes through the TV's
  uninstaller (which asks for each, one after another); anything else comes off Home at once.
- Every choice is saved as it's made (no Save); it survives restarts and updates.

## 2. The theme

- **Light** is today's: clear frosted glass, white text.
- **Dark** is smoked glass: the same frost under a dark veil, white text, the same rims.
- It applies to Mango's glass: the gear's panel and its pages, Home's dock and the widgets, an app's
  options sheet. Android's and the TV's own screens can't follow it.
- Changing it repaints what's on screen at once.

## 3. The widgets

- Above Home's top row, on the wallpaper, left-aligned with the row's first tile: Weather, then Spurs (each
  288 × 196 dp, 16 dp apart, ending 16 dp above the dock, 20 dp corners, Mango's glass in the theme's tint). A widget switched off
  leaves its place to the next. None is ever focused; the remote's focus moves exactly as before.
- Type: Mango's Inter Display (no new faces); text white, secondary text `#DADFE7`; no accent colours.
  Icons: Lucide only.

### Weather (San Antonio by default)

- San Antonio, Texas (29.4241, −98.4936), Fahrenheit, from Open-Meteo (free, no account):
  `api.open-meteo.com/v1/forecast` with current temperature, weather code and day/night, and five days of
  code, high and low, in `America/Chicago`.
- Laid out as Apple Weather's medium widget: `San Antonio` with Lucide `navigation` at the top left, the
  temperature large and light under it; at the top right the sky's icon, the condition in words, and
  `H:67° L:48°`. Under a hairline, five columns: Today and the next four days, each its day, icon, high,
  and low in grey.
- Icons by WMO code: 0 `sun`/`moon` (day/night), 1–2 `cloud-sun`/`cloud-moon`, 3 `cloud`, 45–48
  `cloud-fog`, 51–57 `cloud-drizzle`, 61–67 and 80–82 `cloud-rain`, 71–77 and 85–86 `cloud-snow`, 95–99
  `cloud-lightning`. Words: Clear, Partly Cloudy, Overcast, Fog, Drizzle, Rain, Snow, Thunderstorms.
- City is a setting (`homeWeatherCity`, with its coordinates) with San Antonio as the default; there's no
  picker yet.

### Spurs

- From ESPN's public team feed `site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/sa` (about
  20 KB): the Spurs' record and their next or current game (date, state, period and clock, scores, venue,
  broadcasts). The opponent's record from its own team feed, once a day.
- Laid out as Apple Sports: the two logos facing each other (ESPN's `500-dark` logos, downloaded once and
  kept), each with its short name and record under it; between them one large element:
  - before the game: `Today`, `Tomorrow` or the weekday, and the tip-off time in Central time (`3:00 PM`,
    the meridiem smaller);
  - during it: the score, and the period and clock in place of the day;
  - after it: `Final · Won` or `Final · Lost` and the score, until 6 AM the next day (Mango keeps the last
    score it saw).
- Under a hairline: Lucide `tv` and where to watch on the left (the national broadcaster and the Spurs'
  own, never the opponent's local one; `DAZN SAS` shows as `DAZN`; nothing if none is listed), the arena on
  the right in grey.

### Data

- Fetched on a background thread (as the updater does: `HttpURLConnection`, `org.json`), while Home is in
  front: on Home's start, then every 30 minutes; the Spurs every 30 seconds while a game is live.
- The last good answer of each is kept on the device and shown at once when Home opens. A widget whose
  data is more than 3 hours old (or never came) isn't shown.
- A widget only redraws when its data changes (no animation), so it costs Home nothing between updates.

## Units

- `ui/home/HomeScreenSettings.kt`: the switches, the theme and the weather city, on Mango's preferences
  (its own small file, apart from `Settings.kt`).
- `ui/home/GlassTheme.kt`: Light and Dark, and the tints each glass takes.
- `ui/home/HomeScreenPage.kt`: the panel's Home Screen and Remove Apps pages.
- `ui/home/Weather.kt` (parse Open-Meteo, the icon and words for a code) and `ui/home/WeatherWidget.kt`.
- `ui/home/Spurs.kt` (parse ESPN: the game, its state and words, where to watch) and
  `ui/home/SpursWidget.kt`.
- `ui/home/HomeWidgets.kt`: the row above the top row, fetching and keeping data, showing what's on.
- Changes to `PanelTiles.kt`, `SettingsMenuActivity.kt` (open the page), `HomeActivity.kt` and
  `activity_home.xml` (the row), the panel's and dock's glass (the theme), `AppOptionsActivity.kt` (the
  delete steps shared with Remove Apps).

## Tests

- Parsing: real Open-Meteo and ESPN answers saved as fixtures (pre-game, live, final), checked field by
  field; where-to-watch filtering; the WMO table; the day words (Today, Tomorrow, weekday) and Central time.
- The panel: Home Screen tile in Google Home's place and opening the page; the switches and theme saved;
  Back from each page; Remove Apps picking, the count, and the delete steps for each kind of app.
- Home: the row shows the widgets that are on and have fresh data, never takes the focus, and the top
  row's focus and keys are unchanged.
