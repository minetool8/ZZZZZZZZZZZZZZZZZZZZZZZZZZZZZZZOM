# Zombie AI Overhaul (Forge 1.20.1, Java 17)

## Build
1. Install JDK 17.
2. Copy the Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/`) from the official Forge 1.20.1 MDK
   into this folder (or run `gradle wrapper --gradle-version 8.1.1` if you have Gradle installed).
3. Check `voicechat_api_version` in `gradle.properties` against https://maven.maxhenkel.de/repository/public
4. `./gradlew build` -> jar in `build/libs/`. Test with `./gradlew runServer` / `runClient`.
5. Put Simple Voice Chat (Forge 1.20.1) in `run/mods/` to test hearing.

## Commands (permission level configurable, default 2)
- `/zombieai sight <distance>`
- `/zombieai hearing <distance>`
- `/zombieai status`   (anyone)
- `/zombieai reload`
- `/voice calibrate`   (anyone, no op needed)
Settings persist in `config/zombieai-common.toml`.

## What is and isn't scaled
- Hitbox width/height and eye height: scaled via EntityEvent.Size (server + any client with the mod).
- Model: scaled in a client render hook (client with the mod only).
- NOT scaled: step height, attack reach, shadow, sounds. Clients without the mod see normal-size models.
- Size is derived from the entity UUID, so it is stable across save/load and cannot be re-rolled.
- Vanilla clients: the mod can be server-only (they just won't see bigger models).

## Senses
- **Sight:** zombies are blind. They only see a player within **1 block** with a clear line of sight (fixed, cannot be raised).
- **Hearing** is their real sense. Noise priority (a zombie goes to the higher one even if a lower one is closer;
  same priority = the closer one wins):
  1. gunshots / Zombie Awareness sounds (TACZ gunfire, mining, doors)
  2. shouting
  3. speakers / radios playing through Simple Voice Chat
  4. normal talking (and sprinting)
  5. walking / whispering
- Speakers/radios are detected from Simple Voice Chat sound packets that do not come from a player's microphone.
  `/zombieai debug` shows how many such packets the server has seen (if it stays 0 next to a playing radio, tell me which radio mod you use).

## Getting past walls
- **Wall hop** (`WallHopGoal`): a zombie that wants to go somewhere (chasing, or walking to a sound) but has stopped moving
  leaps onto the ledge in front of it, onto a 1-block ledge only (jump apex ~1.5 blocks; fences and walls can no longer be hopped). It only fires when a free landing
  spot with a solid floor exists on top of the obstacle, so it never jumps blindly. Config: `movement.wallHopEnabled`.
- **Smart approach** (`ApproachResolver`): if a sound is 3+ blocks above the zombie and no walkable path leads up to it
  (player on a roof edge, cliff, tower) the zombie walks to the ground directly **beneath** the sound instead of hunting for
  the way to the same edge. If a real path exists (stairs, ramps) it takes it. Beneath the sound it waits ~5 seconds and
  hops up if the ledge is low enough. Config: `movement.smartApproach`.

## Close noticing, shout rage, no knockback
- A zombie that is awake or walking to a sound targets the nearest player within `combat.noticeRadius` (default 4 blocks)
  that it has a clear line to, even if someone else made the sound. A far sound never pulls it off such a player.
  This also fixes zombies that stopped 1 block from a player without attacking.
- **Shout rage**: a zombie that hears a shout gets +25% speed and breaks blocks in its way (75% faster than its base
  breaking speed) for `combat.rageSeconds` (default 30, refreshed by every shout). Respects `mobGriefing`.
  Obsidian-hard blocks and bedrock are never broken (`combat.breakMaxHardness`).
- **Unstick** (`UnstickGoal`): a zombie that stands still although the straight line to its goal is physically free
  (e.g. modded non-solid blocks the pathfinder treats as blocked) walks straight there.
- Zombies and husks take no knockback.

## Smarter digging, no drowning, no riding
- Zombies first check for a real walkable path to the player / sound. Only if there is none do they dig (any hunting
  zombie at base speed, enraged ones 75% faster, `combat.breakWhenNoPath`). What blocks them is decided from the real
  collision shapes: vertical slabs and other partial blocks they can pass are never broken, low steps are walked over,
  1-block ledges are leapt. Vision uses several rays per target, so a player half hidden behind a partial block is seen.
- Zombies never convert to drowned (conversion event cancelled).
- Zombies never mount anything (boats, minecarts, animals, modded seats) and are dismounted if already riding.

## Physical pathfinding and sight (collision-shape based)
- `PhysicalPath`: an A* that judges walkability from the real collision shapes (body fits, something to stand on),
  not from block path types. When vanilla pathfinding fails, `UnstickGoal` walks this route instead.
- Digging only happens when BOTH vanilla and the physical search find no route, and only when the goal is within
  ~1.6 blocks of the zombie's height.
- Sight uses a ray that only stops at blocks that are both visible and solid, tested against their true shape.

## Digging is a last resort, low blocks are walked over
- A zombie digs only when the physical search covered everything reachable and found no route (a search that merely
  ran out of nodes counts as "unknown": it keeps walking the best partial route instead, and never digs).
- Snow layers, slabs, carpets and other low partial blocks: while one is next to a zombie its step height is a full
  block, so it walks over them seamlessly like ground (no hop, no stall, no spinning). Reset to 0.6 elsewhere.

- While a zombie is next to low partial blocks it steers along the physical route itself (horizontal waypoints),
  instead of vanilla path following, which is known to orbit its waypoints (spin) on partial blocks.

## Hit reaction: grudge + scream
- Any damage from a player (melee, arrow, gun, explosion...) makes the zombie hunt THAT player for `combat.grudgeSeconds`
  (30), ignoring every sound. It knows where he is (up to `grudgeTrackRange`, 100 blocks); seeing / reaching him renews it.
- The FIRST time a zombie is ever hit: `hitScreamChance` (30%) to scream. If it cannot find the player for the full
  grudge time: `lostScreamChance` (50%) to scream. A scream calls every zombie within `screamRadius` (125).
- Scream animation (`ScreamGoal`): the zombie stops, snaps its head up to the sky, then screams with violent head
  shaking, a roar and rough growls. Only head rotation and sound are touched; walk/arm/attack animations stay vanilla.
- Zombies now always notice a player within `noticeRadius` (4) with a clear line, awake or not.
- `/zombieai testscream [quiet]` (op): spawns a zombie in front of you that screams at once (animation test). `quiet` = nobody is called.

## Search, chase boost, sneak scare
- After walking to a sound and seeing nobody, a zombie searches: it wanders inside `combat.searchRadius` (20) of the
  place the sound came from at `searchSpeed` (30%) for `searchSeconds` (30), then stands still. A new sound, seeing a
  player or being hit ends the search. (`SearchAreaGoal`)
- Chasing a player: +5% speed, then +10%, +15%, +20%, +25% (one step every `chaseBoostStepSeconds` = 2 s). Losing the
  player resets to the zombie's own speed.
- Killed mid scream: the roar / growl sounds are stopped for everyone nearby.
- A zombie that does not see a sneaking player within `sneakScareRadius` (7) lets out a short zombie growl (two different random zombie sounds, cut off after a few ticks) that everyone
  nearby hears: the sound is cut after `sneakScareCutTicks` (12), cooldown `sneakScareCooldownSeconds` (10).
- Note: config files already generated keep their old values (hitScreamChance 0.25): edit or delete the .toml.

## Real scream, called zombies get angry
- The scream uses real scream sounds (Enderman scream, Ghast scream, Ravager roar) layered for loudness, repeated
  while screaming. `combat.screamVolume` (8 = audible ~128 blocks). Killed mid scream: all of them are stopped.
- Every zombie within `screamRadius` (125) that hears it becomes enraged (+25% speed, block breaking 75% faster,
  for `screamRageSeconds` = 120) and walks to the screamer no matter what: other sounds, searching, idle, even a
  grudge are overridden, and it does not give up on the way. Only a player SHOUT redirects it. A player right next
  to it (noticeRadius) is still fought.
- Config files already generated keep old values (screamRadius 100): edit or delete the .toml.

## Custom scream sound, scream pose
- The scream plays one of three included sounds (`scream_zombie/demon/cod.ogg`, mono OGG, loudness-normalized), random per scream; `screamPlayAllThree` plays all at once.
  `combat.screamLayers` (4) copies are stacked for loudness, `screamVolume` sets the range, `screamTicks` the length.
- Scream pose: 2 s hold, the scream, 2 s hold. During all of it the zombie stands still, shivers (vanilla freezing
  shake, no freeze damage), leans its back backwards (`screamTiltDegrees`, client render hook) and its head is thrown
  up; the body is locked, only the head turns. Then it walks / runs on.
- Zombies angered by a scream lose the boost once within `screamCalmRadius` (5) of the screamer.

- Range: `screamRadius` 250 (zombies called) and `screamVolume` 16 (audible ~256 blocks), `screamLayers` 6 stacked copies.
- Leaning back keeps the legs still (`screamKeepLegsStill`, client side): the model is tilted with the legs hidden and
  the legs are drawn again untilted. If it ever renders wrong, set it to false.
- Config files already generated keep old values (screamRadius/screamVolume/screamLayers): edit or delete the .toml.

## Hit location reactions
- The hit point (bullet / arrow entry into the hitbox, or the attacker's line of sight for melee) gives the zone.
  Head / shoulders / torso: the body above the hips is knocked in the direction of the hit (client animation).
  `hitReactStrength` scales the knock. Hits to the legs have no reaction (the fall / crawl system was removed).
- `/zombieai testhit head|rshoulder|lshoulder|torso` spawns a zombie and hits it there.
- PixelGore: not hooked into; with it installed the leg trick of the scream lean is skipped.

## Doors and glass only, breaching, bottles, door-bash noise, stacking
- Zombies break ONLY doors (vanilla and modded) and glass / glass panes. Nothing else is ever broken. A zombie that
  cannot reach a player in a building looks around the player for the door or glass it can reach, walks next to it and
  breaks it (`RageBreakGoal`, `BreakRules`).
- Crawl fixes: a route needs crawling only where a crawl-sized body fits and the standing body does not (floor offset of
  slabs / stairs / snow layers / carpet is taken into account); being squeezed must last ~1 s; a leftover crawl pose is
  ended; a standing zombie's hitbox is checked every second and put right if it is off.
- Bottles (all ConquestReforged blocks / items with "bottle" in the name, plus `bottleBlocks`), LEFT click in every game mode: left click
  on a bottle block picks it up, left click with a bottle in hand throws it like a snowball (snowball sound; it breaks with
  the glass sound on landing and every zombie within `bottleNoiseRadius` (10) comes), shift + left click places it.
  `/zombieai bottleinfo` shows the id of the block you look at / the item in your hand and whether it counts.
- Door bashing: sounds listed in `doorBashSounds` (default: the vanilla zombie door sounds) played within 8 blocks of a
  player call every zombie within `doorBashNoiseRadius` (40). Add KickShatter's exact sound id if it is a different one.
- Stacking (`StackClimbGoal`): a zombie stuck below its goal climbs up along a neighbouring zombie and stands on its
  head, walking on towards the goal (piles of several zombies work). Only this idea of Enhanced Hordes; nothing else of it.

## Bottle changes
- One shared 10 s cooldown for throwing (`bottleThrowCooldownSeconds`); bottles stack to 3 (`bottleMaxStack`, extra is
  split into other slots / dropped).
- The thrown bottle is its own projectile (`ThrownBottle`): launch speed `bottleThrowSpeed` 1.5 and gravity `bottleGravity`
  0.03 are a thrown snowball's numbers; it is drawn 2.5x bigger. In the hands the bottles are 2.5x bigger too, through
  item model files for the ConquestReforged bottles in this mod (`assets/conquest/models/item/`; this mod loads after
  ConquestReforged so they win).


## Latest changes
- Removed the "crawl through 1-block gaps" AI. Zombies no longer drop into the crawl pose on their own. Only the crawl of
  zombies shot in the legs (and `/zombieai testcrawl`) is kept. `crawlEnabled` and `crawlTunnelDistance` are gone.
- Searching zombies walk at 30% speed (`searchSpeed` default 0.3, was 0.6).
- Sneak scare: two different random zombie growls (zombie, husk, drowned, zombie villager, zombified piglin, hurt, zoglin),
  cut after a few ticks (`sneakScareCutTicks` default 6). Sounds are sent by name (no registry numbers).
- A player whose hitbox touches a zombie's hitbox is targeted and attacked right away, even when sneaking.

## Crawl system removed
- No crawl pose, no crawl hitbox, no crawl AI, no fall after a leg shot, no `/zombieai testcrawl`. Zombies saved by the
  old version have their crawl state wiped when they load. The aggression meter (more damage taken = faster, up to
  +20%) stays; it now counts only real (head) damage.

## Head-only health (`[body]` in the config)
- The whole health pool is in the head. A hit on the head does its damage; a hit on the torso, arms or legs does
  **none** (shoot the body to pieces, it keeps coming). `headStartFraction` (0.77) is where the head begins in the
  hitbox; babies use 0.62.
- Damage with no place on the body (fire, lava, explosions, drowning, fall, magic, /kill, void) counts as a head hit
  (`nonLocationalDamageHitsHead`, default true) so zombies still burn, blow up and drown.
- Needs a located hit: arrows / bullets (any `Projectile`) use the point where they entered the hitbox, melee and
  hitscan guns use the attacker's crosshair ray.

## Water
- Standing in water ONE block deep: speed is `wadeSpeedFactor` (0.8) of walking speed, i.e. only 20% slower
  (vanilla: about 80% slower).
- 60% of zombies / husks (`swimmerChance`, fixed per zombie from its UUID) can swim: in deeper water they stay on the
  surface (`SwimGoal`), path across it and move at `swimSpeedFactor` (0.5) of walking speed. The other 40% sink and
  wade along the bottom like vanilla zombies (and can drown).

## Floor routing (pathfinding to another floor)
- Cause of the old bug: a zombie beneath its target counted as "arrived", and the stuck-fix ignored targets more than
  1.5 blocks above it; the approach logic also sent it beneath a high sound as soon as vanilla's path check failed.
- Now a zombie that stands still with its target on another floor starts a collision-shape route search (time-sliced:
  300 nodes per tick per zombie, 1500 per tick server-wide, `floorRouteMaxNodes` per search) and walks the route
  (stairs, ramps, steps). It re-plans when the target moves. Only when the search covers everything reachable and
  finds nothing does it wait beneath the target as before. Jittered sound points inside walls are snapped to a
  standable spot first. `floorRouting = false` switches it off.

## Wall squeeze for zombies (client, `wallSqueeze*`)
- Touch'n Motion's wall squeeze, for zombies, hitbox part only: it measures the room left and right of the body
  (same rays, margins and 0.12 s smoothing), shifts the model away from the wall (max 1.5 model pixels) and, when the
  hitbox is against the wall, turns it sideways (up to `wallSqueezeMaxTurnDegrees`, 68 like Touch'n Motion).
- It transforms the whole model (render PoseStack), so Fresh Animations / EMF keep animating the limbs untouched.
  Touch'n Motion's own jar is not modified and is not needed for this.

## Getting up from the real ragdoll pose (get-up rework)
- The zombie is put where the ragdoll's HIPS are (not where the corpse entity is), turned the way the body points, and starts from
  the exact torso / head (pitch, turn, tilt) / arm / leg angles the ragdoll had. The corpse is removed in the same tick the zombie
  becomes visible (no empty gap). If the live ragdoll is gone, the synced pose is read instead; the log line
  `[undread] ragdoll read from ...` says which source was used (and `ragdoll pose not available` means a tidy fallback start).
- Broken-leg and non-procedural get-ups no longer start from a prepared pose: every limb leaves the ragdoll pose at its own moment.
- Procedural get-up: limbs are sprung bodies (gradual acceleration, lag, slight overshoot), efforts vary and pause, slips jerk the
  body, the body finds its balance after standing, and the last 10 ticks fade into the live idle pose. Crawler / headshot-fall
  get-ups fade in from the live pose. Vanilla humanoid models have no elbows or knees, so limbs bend only at shoulder / hip.

## Physics fake death (same entity)
- A body hit that adds up (`fakeDeathDamage`) may, by chance (`fakeDeathChance`), fell a zombie as a PixelGore ragdoll of its OWN body:
  same entity, same UUID, AI off. The ragdoll has PixelGore's joints and part-to-part / world collision. Clients draw every model part
  where the ragdoll's part is (`FakeDeathClient`). A head hit never does this.
- After `fakeDeathMinSeconds`..`fakeDeathMaxSeconds` it gets up: the procedural get-up starts from the ragdoll's limb angles in that tick.
- `/zombieai test fakedeath` summons one. Log lines start with `[fakedeath]`.
