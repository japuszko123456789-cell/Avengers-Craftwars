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
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "gamemode creative Dev" "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 5" "item replace entity Dev hotbar.0 with avengerscraftwars:ironman_syringe"
sleep 3; for i in 1 2 3; do r "kill @e[type=slime]"; sleep 2; done
r "kill @e[type=!player]" "item replace entity Dev hotbar.0 with minecraft:air"; r "craftwars list"
tap k; sleep 1.5; shot 01_select; tap Escape; sleep 0.5
r "execute as Dev run craftwars character avengerscraftwars:training_golem" "gamemode survival Dev" "tp Dev 0.5 -60 0.5 0 8"; sleep 2; r "data get entity Dev Health"
tap F5; sleep 1; shot 02_player_back; tap F5; sleep 0.8; shot 03_player_front; tap F5; sleep 0.5
r "summon husk 0.5 -60 3 {NoAI:1b}"; sleep 1; sleep 0.3; tap r; sleep 0.3; shot 04_punch; sleep 1.5; r "data get entity @e[type=husk,limit=1] Health"
tap v; sleep 0.9; shot 05_slam; sleep 2; r "data get entity @e[type=husk,limit=1] Health"
tap g; sleep 1.0; shot 06_sigils; sleep 3; tap z; sleep 1.5; shot 07_drones; r "execute as @e[type=avengerscraftwars:character] run data get entity @s Character"
r "execute as Dev run craftwars character none"; sleep 1; r "data get entity Dev Health"; r "data get entity Dev Inventory"; r "data get entity Dev Attributes"
r "kill @e[type=!player]"; tap F5; tap F5; sleep 1
r "tp Dev 0.5 -60 0.5 0 -5" "effect give Dev minecraft:resistance 600 3 true" "effect give Dev minecraft:regeneration 600 3 true"
r "execute as Dev at @s run craftwars boss avengerscraftwars:training_golem duel"; sleep 2; shot 08_boss_a; sleep 1.5; shot 09_boss_b
r "data get entity @e[type=avengerscraftwars:character,limit=1] Health"; sleep 2; shot 10_boss_c; sleep 3; shot 11_boss_d
r "data merge entity @e[type=avengerscraftwars:character,limit=1] {Health:100f}"; sleep 1.5; shot 12_phase; sleep 4; shot 13_fight
r "data merge entity @e[type=avengerscraftwars:character,limit=1] {Health:40f}"; sleep 3; shot 14_phase3; sleep 4; shot 15_fight
r "data get entity Dev Health"; r "kill @e[type=avengerscraftwars:character]"; sleep 3; r "kill @e[type=!player]"
# a still boss to look at: its standing pose, a move and its death
r "tp Dev 0.5 -60 0.5 0 5"; r "execute as Dev at @s run craftwars boss avengerscraftwars:training_golem duel"; r "data merge entity @e[type=avengerscraftwars:character,limit=1] {NoAI:1b}"; sleep 2; shot 16_still
r "kill @e[type=avengerscraftwars:character]"; sleep 0.6; shot 17_death_a; sleep 0.8; shot 18_death_b
r "stop"; sleep 10
pkill java; true
