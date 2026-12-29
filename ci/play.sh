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
click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air" "gamemode survival Dev"; sleep 4; shot 01_no_suit_hud
tap r; sleep 8
tap m; sleep 0.5; shot 01_sending_no_text; sleep 6; tap r; sleep 8
tap r; sleep 3; shot 02_fp_hover
tap r; sleep 3
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 5" "summon minecraft:iron_golem 0.5 -60 8.5 {NoAI:1b,PersistenceRequired:1b}"
sleep 3; xdotool keydown v; sleep 0.5; shot 03_repulsor_fp; sleep 0.33; shot 04_repulsor_fp_b; xdotool keyup v
tap F5; tap F5; xdotool keydown v; sleep 0.6; shot 05_repulsor_front; sleep 0.27; shot 06_repulsor_front_b; xdotool keyup v
tap F5; sleep 1; tap g; sleep 0.45; shot 07_charge_fp; sleep 4
r "data get entity @e[type=iron_golem,limit=1] Health"
sleep 13; tap F5; tap F5; tap g; sleep 1.4; shot 08_unibeam_front; sleep 3; tap F5
tap z; sleep 0.3; shot 09_missiles
r "stop"; sleep 10
pkill java; true
