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

When some lanes don't lead to the next move, the card shows a row of lane arrows, left to
right: the lanes to use are filled in, the others are grey outlines. Under them it says
which in words ("Use the right 2 lanes"). The lanes show as soon as that move is the next
one, so there's time to move over. The voice adds them to its 1-mile or half-mile warning
("In 1 mile, use the right lane to take exit 12"). When a turn comes too soon for a
warning, the lanes are only shown, since it's too late to move over by then.

Routes use toll roads when they're faster, like other map apps. Tap **No tolls** on the
route card to keep away from them; the phone remembers that choice for later trips. It
still uses a short toll stretch when there's no sensible way around one.

**One-time setup:** Android won't let a third-party app take google.com or apple.com links
by itself. Open Newt Maps → **Turn on link opening** → Add links → turn on every link.
