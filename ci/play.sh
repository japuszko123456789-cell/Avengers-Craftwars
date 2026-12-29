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
click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air" "gamemode survival Dev"; sleep 4
tap F5; tap F5; sleep 1
tap r; sleep 0.35; shot 01_call_a; shot 02_call_b; shot 03_call_c; sleep 0.6; shot 04_call_d; sleep 0.5; shot 05_call_e; sleep 4; shot 06_suited
r "attribute Dev minecraft:generic.armor get" "attribute Dev minecraft:generic.armor_toughness get"
tap n; sleep 1; shot 07_open_helmet; tap n; sleep 1; tap F5
r "summon minecraft:husk 2.5 -60 9.5 {NoAI:1b,PersistenceRequired:1b}"; sleep 2; shot 08_jarvis; r "tp Dev 0.5 -60 0.5 12 8"; sleep 1; shot 09_jarvis_lock
# chest laser while looking at the floor
r "tp Dev 0.5 -60 0.5 0 55"; sleep 1; tap g; sleep 0.25; shot 10_beam_start; sleep 0.9; shot 11_beam_fp; r "data get entity Dev Rotation"; sleep 3
# wrist lasers with husks on every side
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 15" "summon minecraft:husk 0.5 -60 6.5 {NoAI:1b,PersistenceRequired:1b}" "summon minecraft:husk 0.5 -60 -5.5 {NoAI:1b,PersistenceRequired:1b}" "summon minecraft:husk 6.5 -60 0.5 {NoAI:1b,PersistenceRequired:1b}" "summon minecraft:husk -5.5 -60 0.5 {NoAI:1b,PersistenceRequired:1b}"
sleep 16; tap F5; tap z; sleep 0.45; shot 12_lasers_a; shot 13_lasers_b; sleep 2; r "execute as @e[type=husk] run data get entity @s Health"; tap F5; tap F5
r "kill @e[type=!player]" "time set midnight"; sleep 3
# flight, at night
tap r; sleep 2.5; shot 14_fp_flying; tap F5; sleep 1; shot 15_hover_back; tap F5; sleep 1; shot 16_hover_front; tap F5
r "tp Dev 0.5 -48 0.5 0 8"; sleep 1; tap F5; xdotool keydown Control_L; xdotool keydown w; sleep 1.5; shot 17_fast_back; sleep 0.5; shot 18_fast_back_b; xdotool keyup w; xdotool keyup Control_L; tap F5
sleep 0.3; xdotool keydown Control_L; xdotool keydown w; sleep 1.5; shot 19_fast_front; xdotool keyup w; xdotool keyup Control_L; sleep 2; tap F5
r "time set noon" "tp Dev 0.5 -46 0.5 0 15"; sleep 2; tap F5; tap F5; sleep 1; tap r; sleep 1.05; shot 20_land_a; shot 21_land_b; sleep 0.5; shot 22_land_c; sleep 2; r "data get entity Dev Pos"; tap F5
r "stop"; sleep 10
pkill java; true
