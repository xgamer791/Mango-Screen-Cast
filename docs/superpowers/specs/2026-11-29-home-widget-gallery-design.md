# Home Screen: a widget gallery, and ecobee and Calendar widgets

Chris (2026-11-29, with photos of the panel's Home Screen page and of iOS's widget gallery): show the widgets as
Apple's Home Screen customizer does, two rows of two (Weather and Spurs so far), and design two more: an ecobee
widget for his thermostat ("make sure it works") and a calendar.

## The gallery (the gear panel's Home Screen page)

- Under "Widgets", the four widgets two by two, each as it looks on Home at Small (with what it shows now), scaled
  to the column (125 dp to 118 dp), its name under it and what it's about in grey (San Antonio, Next Game,
  Thermostat, Up Next), as iOS's gallery labels its widgets.
- A badge at each widget's top left corner, 6 dp out past it as iOS's are: a check on a white disc while it's on
  Home, a plus on grey while it isn't (and the widget at 55%). OK puts it on Home (the first place it fits) or takes
  it off. The focus: the panel's 1.025 lift and the 3 dp white outline Home's widgets wear.
- Putting the ecobee on Home while Mango isn't signed in, or the Calendar while it has no calendars, opens its page
  to set it up. Theme and Remove Apps follow as before.
- The previews sit on the panel's glass, which is already frosted: their glass is "flat" (LiquidGlassLayout.flat:
  no frost of its own, only the shade, the wash and the rim), smoked a little more than on Home on Light
  (GlassTheme.galleryShade) so their white words read on light glass.

## ecobee

- ecobee closed its developer keys (2024); Home Assistant (2026.3) signs in as ecobee's own website does, and so
  does Mango (EcobeeAuth): ecobee's Auth0 pages (auth.ecobee.com) walked by hand (email, password, a code if the
  account asks), PKCE, the website's client id, and the code exchanged for an access and a refresh token. Only
  the tokens are kept, never the password. The API is ecobee's own (api.ecobee.com/1/thermostat).
- Asked every 3 minutes (ecobee's advice) while Home or the page is up; shown until 30 minutes old.
- The widget wears what the system is doing as the Weather wears the sky: amber heating, blue cooling, ecobee's
  teal at rest, slate off. Small: name, the temperature inside, what it's doing, the comfort setting or hold and
  the humidity. Medium: the rooms' sensors (white where someone is) or humidity, outside and what's next. Large:
  what it's set to on a scale with a dot for now, the rooms, and humidity, outside and what's next.
- The page: sign-in when signed out (email, password, code). Signed in: the thermostat at the left (very large
  temperature, rooms, next comfort setting), and at the right what can be changed: heat to and cool to (Left and
  Right, sent 1.2 s after the last press as ecobee's own hold setting holds it), Mode (Heat, Cool, Auto, Off),
  Comfort (Home, Away, Sleep), Resume Schedule while held, Sign Out.

## Calendar

- Apple Calendar's widget: the weekday in red over the day large and light, today's next event (a white bar, its
  title, its time) or "No events today"; Medium adds the month with today on a red disc; Large the month and three
  events up next with their days. Red is #FF453A, the Spurs' live dot.
- Events from iCal links (Google Calendar's secret address, iCloud's public link), added on the Calendar page
  (typed, or pasted with the Google TV app's keyboard). Read every 15 minutes, kept from yesterday to five weeks
  ahead, repeats laid out (Agenda: RRULE daily, weekly, monthly, yearly with BYDAY, BYMONTHDAY, BYMONTH, COUNT,
  UNTIL, INTERVAL; EXDATE; RECURRENCE-ID).
