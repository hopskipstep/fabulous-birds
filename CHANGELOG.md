# Changelog

Versions follow [Semantic Versioning](https://semver.org): `MAJOR.MINOR.PATCH`. A patch release (1.0.x) has fixes
and improvements to what is already there, a minor release (1.x.0) adds new features, a major release (x.0.0) breaks
compatibility (worlds, configs or other mods relying on this one). The `+26.3` suffix is the Minecraft version.

## 1.1.2 (Minecraft 26.4)

**Changed**
- Ported to Minecraft 26.4.

## 1.1.2 (Minecraft 26.3)

**Fixed**
- Fixed an issue where songbirds on grass blocks would not be startled during rain.

## 1.1.1 (Minecraft 26.3)

**Changed**
- Seagulls will only accept cooked cod and cooked salmon as an offering.

**Fixed**
- Fixed an issue where a bird would rather look at a player than be startled.
- Fixed an issue that caused a bird to ignore the player for a moment after it stopped resting.

## 1.1.0 (Minecraft 26.3)

**New**
- Seagulls on beaches and stony shores: they glide and soar, walk and peck on the beach, float on the water and
  take off from it, fish for cod and salmon with a plunge-dive, steal food from players, and show where buried
  treasure lies when offered a fish. They come by day and are gone at night. Config section `seagulls`.
  They spend most of the day loafing about (rests of half a minute to almost four minutes, longest on a post or a
  rock), and make for fence posts, walls and rocks whenever there are any nearby.

**Changed**
- The config is much shorter: only the settings that make sense to change (see the README). New: spawn weight and
  group size of songbirds and seagulls. An older config file is turned into the short form on the next start and
  keeps its values for the settings still in it; the tuning values (flight physics, flocking, routine times ...)
  are fixed now. Some settings were renamed: `behaviours.startle_on_player` is `all_birds.shy_of_players`,
  `behaviours.active_shoulder_landing` is `parrots.shoulder_landing`, the sky flock settings are under `songbirds`.
- Songbird legs reach a pixel further up into the body (updated model and textures for all ten variants).

**Fixed**
- Birds sitting on a fence, a wall or a closed fence gate floated half a block above it, and landings on them didn't
  quite reach the top. These blocks are 1.5 blocks tall to everything (so nothing jumps over them); to birds they are
  now as tall as they look. Players and other mobs still can't jump over them.
- Birds landing on a fence post or a wall sometimes slipped past its edge or landed on the very edge and fell off,
  then tried again and again until they gave up. They now sink onto it only once they are well over the narrow top.
- A bird told to land while flying away from its spot could start its final glide at once, circle down far out,
  run out of time just short of the spot, and go around again and again until it gave up.
- A bird that could not get any closer to where it was going (a closed-off spot) never gave up: it kept trying a slow
  flutter, and every try reset its patience.
- A flock follower making a little hop to the next perch was taken over by the flock and sent off on a flight to
  land somewhere near its leader instead.
- Seagulls walking on uneven ground walked into a step and pushed against it until they gave up; now they hop up it.
  Up against something too high to get up on foot (a cliff), they stop walking within a second and fly instead.
- A bird right beside a step or a cliff with somewhere to go up behind it pressed against the face, barely
  climbing, until it gave up. It now flutters straight up the face and over the edge. (Bumping into something
  sideways no longer eats a bird's climb.)
- Sleeping through the night left most of a big sky flock in the sky: the flock only left while it was dark, so a
  smaller flock stayed all next day and kept new ones from appearing. A flock that has seen the night now keeps
  leaving by day, and no longer counts toward the two sky flocks around a player while it does.

## 1.0.2 (Minecraft 26.3)

**Fixed**
- Half of all parrots and songbirds (those with an odd entity id) were never startled by a player walking up to
  them while perched, foraging on the ground or eating seeds. The check ran on ticks those birds' goals never run
  on. The same timing slip kept those birds from renewing the claim on their night roost, so another bird could take
  it.

## 1.0.1 (Minecraft 26.3)

**Improved**
- Birds take off toward open space. When the way toward their target is blocked right where they sit (leaves
  overhead, a wall beside them), they launch toward the nearest open direction and turn once clear, instead of
  flying into the leaves or the wall. Config: `flight.open_takeoff`.
- Birds no longer choose landing spots they can't get to: spots shut inside a pocket of air (a gap inside a
  canopy, a closed room) are skipped, and a spot where a landing failed is avoided for a minute.
  Config: `flight.skip_unreachable`.

**Fixed**
- A bird told to land on a spot under leaves landed on the leaves and kept hopping toward the spot forever. It now
  gives up after a few tries.

**Debugging**
- `/fabulousbirds debug paths` (operators; needs the mod on the client): an in-world overlay of each nearby bird's
  flight: its trail coloured by flight mode, where it is going, landing approach, circles, perch, the spots it gave
  up on, and a label with mode, speed, stamina and running goals.

## 1.0.0 (Minecraft 26.3)

First release: realistic parrot flight and movement AI, and songbirds in ten variants.
