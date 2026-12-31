# Still Here (Forge 1.20.1)

## Build the .jar
1. Install JDK 17.
2. Download the Forge 1.20.1 MDK (47.x) from files.minecraftforge.net and unzip it.
3. Delete the MDK's `src` folder and copy this project's `src` folder in its place.
4. In `gradle.properties` set `mod_id=stillhere`, `mod_name=Still Here`, `mod_group_id=com.stillhere`.
5. Run `gradlew build` (Windows) or `./gradlew build`.
6. The jar is in `build/libs/`. Put it in your `mods` folder.

Multiplayer: the server and every player need the mod.

## Playing
- Use a new world. He joins after about 2 minutes.
- Sleep in your main bed first: that becomes "home". (`/stillhere base` changes it.)
- Every 2 nights slept starts the next episode.
- Talk in normal chat. "follow" and "stay" control him.
- The ending: reach the bottom of the tower in episode 6, then answer in chat.

## Recording commands (cheats/op needed)
`/stillhere status`, `/stillhere episode 1-6`, `/stillhere nights <n>`,
`/stillhere scare`, `/stillhere base`, `/stillhere houseedits false`

## Warning
Episode 3 digs a room under the home bed and puts a hatch two blocks east of it.
It skips chests and furnaces, but can replace other blocks there. Back up your world.

## Version 2
Custom skins that decay across episodes, glowing eyes, screen darkness near the figure,
three original sounds, episode title cards, tree chopping, and him copying your words and crouch.
Keep the whole `src` folder when copying: the art and sounds are in `src/main/resources`.

## Final version: the clown
From episode 4 he may say your name. **Do not turn around.** Wait a few seconds and it leaves.
Look back and it rushes you, with a flashing full-screen face and a loud scream (no damage).
Commands: `/stillhere callname`, `/stillhere jumpscares false`.

## It heard you
From episode 4, at night, something may call you over using his name. If you go, it hunts you.
It hears sprinting and mining; crouch to stay quiet. Get into bed to end it (or survive 90 seconds).
It never kills you. With house edits on it can break doors, torches and glass panes (they drop).
Survival mode only. Commands: `/stillhere mimic`, `/stillhere hunt`.

## Version 3
- Right-click him while holding food, a diamond, a bed, a sword or nothing.
- He shows as typing, reacts to nightfall, low health and respawns, and understands more words.
- Sharper skins, smoke effects, camera tremble, tape static, lunging jumpscare, sound subtitles.

## Version 4: the other you
- A double wearing your skin appears and mirrors your steps (`/stillhere other`).
- In-game screen glitches that use your player name (`/stillhere glitch`). Nothing touches your PC.
- He notices when you rejoin the world.
- Kindness counts: feed him or give diamonds (and don't hit him) to unlock a third ending by choosing "leave".

## Version 5
Dead cornfield with scarecrows, a copy of your own house near the village, about 170 signs in the sign room,
dark red fog, and a hunched run. Use a new world. F1 (hide HUD) also hides the screen effects.
