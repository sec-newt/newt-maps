# Newt Maps

A private Android app, part of the Newt family (built from
[newt-android-template](https://github.com/sec-newt/newt-android-template)).
It follows the [house style](NEWT_STYLE.md).

> **A personal project, in early development.**

## Install

Releases are built and signed by GitHub Actions. Install and update with
Obtainium from this repository's Releases page.

## What it does

Tap a Google Maps or Apple Maps link (or Share → Newt Maps), and it shows the place in
big type with one button per installed map app (Organic Maps, CoMaps, Magic Earth,
OsmAnd). Text-only Google links are looked up on OpenStreetMap's Nominatim,
not Google. Short links are followed only through Google's or Apple's own servers.

If Nominatim can't find the place, the "Couldn't find it" screen offers **Ask Google
(test)** for Google links. That sends the link to Google, so it only happens when you tap it.

**Driving directions:** a route always starts from where you are right now. If the
phone hasn't had a new location in the last 30 seconds, it waits for one (up to 15
seconds) instead of using an old one. Turns are spoken as directions, like other map
apps, so music from other apps gets quieter while it talks, and its own voice doesn't.
Over car Bluetooth, the phone's media volume sets how loud it is. Turning the phone
sideways keeps the route, the place shown on the map and a trip in progress.

The card at the top always shows your next move, even when it's miles away. For an exit,
it shows the exit number in green ("Exit 12"), the road it leads to, and the places it
heads toward, like a highway sign. When the road you're on just changes its name, the card
and the voice skip that and go straight to the move after it. Getting onto a long stretch,
the voice says how long you'll be on it and where you'll leave it ("Continue on I 99 for
5 miles, then take exit 12"). Before a highway exit, ramp, fork or merge at the end of a long
stretch, it also warns 2 miles ahead, on top of the closer warnings.

When some lanes don't lead to the next move, the voice says which to use in its 1-mile or
half-mile warning ("In 1 mile, use the right lane to take exit 12"), and from then on the
card shows a row of lane arrows, left to right: the lanes to use are filled in, the others
are grey outlines. Screen readers say which in words ("Use the right 2 lanes"). When a turn
comes too soon for a warning, the arrows show near it (at most the last half mile) and nothing
is said, since it's too late to talk someone over by then.

**Tap the empty search box** to see your saved places, and under them **Recent**: the last 8
places you picked from a search. They're kept on the phone only; ⋮ next to Recent clears them.

**A place's card** has one big **Directions** button, then **Save** (or ✏ rename and 🗑
remove once it's saved) and **⋮**, which holds Set as home, Share, Copy coordinates and
Open in another map app. A place with no address shows its coordinates instead. The 🏠
button on the map finds a route home in one tap. Once a home is set, long-press the Newt Maps
icon on the home screen and tap **Drive home** to open straight to the route home (drag it out
to keep it on the home screen as its own icon).

**The route card** shows the time, distance and a big **Start**. Under it, **Route options**
says what's on ("No tolls · avoiding 1 road") and opens the switches: No tolls, No highways,
Shortest, and the roads you've marked to avoid.

**Speed:** while driving, the bottom left shows how fast you're going and, when the map data
has it, the speed limit on a white sign. Your speed turns red once you're 5 mph over. The
limit comes from OpenStreetMap through your own route server, along with the route, so
nothing else is asked of anyone. Where OpenStreetMap has no limit, the sign stays hidden.

**Add a stop on the way:** while driving, tap **+** on the bar at the bottom. The search box
comes back (the voice keeps going); find the gas station or restaurant, then tap **Add stop**
on its card. It's fitted in among the stops still ahead wherever it adds the least
driving, and where you were headed stays last. **Back to trip** (or Back) returns to the
directions without adding anything, even while the stop is still being looked up.

**While driving**, drag the map to look around and a **Re-center** button appears; tap it to
follow your arrow again. When the map is following you, the same button says **Overview** and
shows the whole route.

**Directions keep going in the background.** Switch to music, answer a text or let the screen
lock, and the voice still calls every turn. While a trip is under way a notification shows the
next turn ("0.3 mi · Main Street") and when you'll get there; tap it to come back to the map. It
goes away when you arrive or tap Stop. The first trip asks to allow notifications; say no and
the voice still works, the notification is just hidden. Swiping Newt Maps away ends the trip.

Routes use toll roads when they're faster, like other map apps. Tap **Route options** on the
route card, then **No tolls**, to keep away from them; the phone remembers that choice for later trips. It
still uses a short toll stretch when there's no sensible way around one.

**One-time setup:** Android won't let a third-party app take google.com or apple.com links
by itself. Open Newt Maps → **Turn on link opening** → Add links → turn on every link.
- **On the car's screen:** shows the map and directions on the car through
  [Gearslip](https://github.com/twinksoftware/Gearslip), a free stand-in for Android Auto. With
  both installed, Newt Maps is in Gearslip's app list; **Car preview** in Gearslip shows it
  without a car. It has zoom, moving the map (by touch or the car's knob), your saved places and
  **Where am I**. Tap Where am I on the phone once first, to allow location. Google's own Android
  Auto hides apps that didn't come from the Play Store, so it doesn't list Newt Maps.
  - **Places:** tap **Places** on the car for Home, your saved places (nearest first) and the
    recent ones. One tap finds the route and starts the trip, with the phone locked or Newt Maps
    not even open. It uses the route options last set on the phone. If no route can be found, it
    says why and offers **Try again**. The car decides how long the list may be (12 places in
    Gearslip); saving and searching stay on the phone.
  - **Directions:** start from Places on the car, or pick the place and tap **Start** on the phone.
    The car shows the next turn, the lanes to use, the turn after it when it comes right away, the
    time and distance left, and the route with your arrow on it. Open Newt Maps on the phone and the
    same trip is there. Move the map and **Re-center** brings it back. Ending the trip on either
    screen ends it on both; unplugging the car doesn't end it, and the phone carries on.
  - **Practice driving** (Settings) works on the car too; the map then says PRACTICE DRIVE the
    whole way. Turn it off before a real trip.
  - **Who can see it:** only Gearslip may connect, checked by its signature. It's shown your home,
    saved and recent places and the trip, which is what it puts on the car's screen.
  - **Voice:** Gearslip speaks the turns through the car in its own words, which are shorter than
    Newt Maps' and leave out the lanes. Turn that off in Gearslip's own settings on the car
    (Spoken directions), not with Newt Maps' voice button.
- **Dark after sunset:** the map and its buttons go dark at night, even with the phone set to
  light, and back to light in the morning. Sunset is worked out on the phone from the date and
  where the map is; nothing is looked up. Turn it off in Settings → Driving → Dark after sunset.
- **Black ICE colors:** follows Newt Home. Type `ice on` at Newt Home's prompt and this app
  uses the same neon cyan-on-black colors in dark mode; `ice off` goes back to Tokyo Night.
  Light mode stays as it is.
