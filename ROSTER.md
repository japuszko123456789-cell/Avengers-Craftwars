# Character roster

Every character is data. Adding one needs no Java.

## Files for one character (id `mymod:example`)

| File | Folder |
|---|---|
| Definition | `data/mymod/craftwars_characters/example.json` (datapack) |
| Model | `assets/mymod/roster/models/example.geo.json` (resource pack) |
| Animations | `assets/mymod/roster/animations/example.animation.json` |
| Texture | `assets/mymod/textures/roster/example.png` |
| Sounds (optional) | `assets/mymod/sounds/*.ogg` listed in `sounds.json` |

Or put them in the same places under `src/main/resources` to ship them in the jar.
Start by copying `training_golem`.

## Making the model
In Blockbench choose **Bedrock Entity**, face the model north, then export the geometry and animations.
A bone named `head` turns with the eyes. Animations: `idle`, `walk`, `fly`, `phase`, `death`, plus one
for each ability (its `anim` name). Use plain numbers in keyframes; Molang is not supported.

## Definition fields
`name`, `faction`, `selectable`, `boss`, `model`, `texture`, `animations`, `scale`, `width`, `height`,
`health` (20 = normal), `speed` (1 = normal), `armor`, `equipment` (list of `slot`, `item`, `name`,
`damage`, `custom_model_data`), `abilities`.

A player uses the first four abilities on the ability keys (R, V, G, Z). A boss uses all of them.

## Ability fields
`id`, `name`, `type`, `anim`, `length`, `windup`, `cooldown` (ticks, 20 = 1 s), `damage`, `range`,
`radius`, `count`, `speed`, `knockback`, `lift`, `duration`, `particle`, `sound`, `summon`,
`break_damage`, `min_phase` (1 to 3), `ultimate`, `lightning`.

Types: `melee`, `projectile`, `area`, `zones` (delayed circles on the ground), `beam`, `summon`, `grab`,
`teleport`, `dash`, `flight`, `buff`.

## In game
* `K` opens the character screen, or `/craftwars character <id>` / `none`
* `/craftwars boss <id> duel|squad|raid` (operators)
* `/craftwars boss clear`, `/craftwars list`
* `/reload` rereads definitions, `F3+T` rereads models, animations and textures

## Skins
`doctor_strange`, `thor`, `captain_america`, `hulk`, `doctor_doom` and `doom_bot` use the `humanoid` model,
which takes a normal 64x64 Minecraft skin (4 pixel arms). Replace `textures/roster/<id>.png`.
The shipped textures are plain one-colour placeholders.
