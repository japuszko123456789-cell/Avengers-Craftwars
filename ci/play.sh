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

# cocoon a husk, then lead it
for i in 1 2 3 4; do r "kill @e[type=slime]"; sleep 2; done
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 8" "summon minecraft:husk 0.5 -60 3.5 {Rotation:[180f,0f],PersistenceRequired:1b,NoAI:1b}"
sleep 3; r "tp Dev 0.5 -60 0.5 0 8"; sleep 1; tap z; sleep 6
r "kill @e[type=slime]" "tp Dev 0.5 -60 0.5 0 8"; sleep 2; shot 01_cocooned; r "data get entity @e[type=husk,limit=1] ForgeData"
click 3; sleep 2; shot 02_after_click; r "data get entity @e[type=husk,limit=1] ForgeData"
r "tp Dev 0.5 -60 -6.5 0 8"; sleep 4; r "data get entity @e[type=husk,limit=1] Pos"; shot 03_dragged
r "kill @e[type=slime]" "tp Dev 0.5 -60 -6.5 facing entity @e[type=husk,limit=1] eyes"; sleep 1
r "data get entity @e[type=husk,limit=1] Pos"
r "execute at @e[type=husk,limit=1] run tp Dev ~ ~ ~-2.5 0 8"; sleep 2; shot 04_before_release
xdotool mousedown 3; sleep 1.5; xdotool mouseup 3; sleep 2; shot 05_released_by_hold
r "data get entity @e[type=husk,limit=1] Pos"
r "tp Dev 0.5 -60 -20.5 0 8"; sleep 4; r "data get entity @e[type=husk,limit=1] Pos"; shot 06_stays
r "stop"; sleep 10
pkill java; true
