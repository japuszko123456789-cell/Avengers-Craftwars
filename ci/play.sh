set -x
mkdir -p shots run run-server
true > rcon.log
echo eula=true > run-server/eula.txt
printf 'online-mode=false\nenable-rcon=true\nrcon.password=test\nrcon.port=25575\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\ndifficulty=easy\nview-distance=4\n' > run-server/server.properties
printf 'onboardAccessibility:false\npauseOnLostFocus:false\nguiScale:4\nrenderDistance:4\ntutorialStep:none\nskipMultiplayerWarning:true\nsoundCategory_master:0.0\nmaxFps:30\n' > run/options.txt
r() { python3 ci/rcon.py "$@" | tee -a rcon.log; }
shot() { import -window root -resize 1280x720 shots/$1.png; }
tap() { xdotool keydown $1; sleep 0.3; xdotool keyup $1; }
click() { xdotool mousedown $1; sleep 0.3; xdotool mouseup $1; }

gradle runServer --no-daemon > server.log 2>&1 &
for i in $(seq 120); do grep -q 'RCON running' server.log && break; sleep 5; done
gradle runClient > client.log 2>&1 &
for i in $(seq 120); do grep -q 'Dev joined the game' server.log && break; sleep 5; done
sleep 40
W=$(xdotool search --name 'Minecraft' | tail -1); xdotool windowfocus $W; xdotool mousemove 960 540; sleep 1
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "gamemode creative Dev" "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 0" "item replace entity Dev hotbar.0 with avengerscraftwars:spider_syringe"
sleep 3; click 3; sleep 3; tap m; sleep 2
r "item replace entity Dev hotbar.0 with minecraft:air" "gamemode survival Dev"

# one block step: must NOT climb
r "fill -2 -60 2 2 -60 2 minecraft:stone" "tp Dev 0.5 -60 1.6 0 0"; sleep 3
xdotool keydown space; sleep 0.3; r "data get entity Dev Pos"; shot 01_one_block_jump; xdotool keyup space; sleep 2
# tall wall: climbs
r "fill -2 -60 2 2 -52 2 minecraft:stone" "tp Dev 0.5 -60 1.6 0 0"; sleep 3
xdotool keydown w; sleep 0.3; xdotool keydown space; sleep 0.9; shot 02_climb_first; xdotool keyup space; sleep 0.2; xdotool keyup w
r "data get entity Dev Pos"
r "tp Dev 0.5 -57 1.69 0 0"; xdotool keydown w; sleep 0.2; tap F5; sleep 0.6; shot 03_climb_third; xdotool keyup w
r "tp Dev 0.5 -57 1.69 0 0"; xdotool keydown w; sleep 0.4; shot 04_climb_third_b; xdotool keyup w; tap F5; tap F5; sleep 3

# cocoon a zombie, then lead it
r "fill -2 -60 2 2 -52 2 minecraft:air" "gamemode creative Dev" "kill @e[type=!player]"
r "tp Dev 0.5 -60 0.5 0 12" "summon minecraft:husk 0.5 -60 4.5 {Rotation:[180f,0f],PersistenceRequired:1b}"
r "tp Dev 0.5 -60 0.5 facing 0.5 -59 4.5"; sleep 1; tap z; sleep 5
r "data get entity @e[type=husk,limit=1] Pos"
r "tp Dev 0.5 -60 0.5 facing 0.5 -59.4 4.5"; sleep 2; shot 05_cocooned
tap v; sleep 2; shot 06_leashed
r "tp Dev 0.5 -60 -7.5 0 15"; sleep 4; r "data get entity @e[type=husk,limit=1] Pos"; shot 07_dragged
r "gamemode spectator Dev" "tp Dev 8 -57 -6 facing 0.5 -60 -6"; sleep 3; shot 08_dragged_side
r "gamemode creative Dev" "tp Dev 0.5 -60 -7.5 0 15"; sleep 3; shot 09_after_spectate
tap v; sleep 3; r "data get entity @e[type=husk,limit=1] Pos"

# swing past a block so the web has to bend round it
r "kill @e[type=!player]" "gamemode survival Dev" "fill -6 -48 -4 6 -48 40 minecraft:stone" "fill -1 -55 6 1 -54 7 minecraft:stone" "tp Dev 0.5 -60 0.5 0 -40"; sleep 3
tap F5; xdotool keydown r; sleep 0.5; shot 10_swing_a; sleep 0.6; shot 11_swing_b; xdotool keyup r; sleep 1; shot 12_swing_released
r "stop"; sleep 10
pkill java; true
