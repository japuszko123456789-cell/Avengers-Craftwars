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
tap r; sleep 8
r "summon minecraft:husk 2.5 -60 9.5 {NoAI:1b,PersistenceRequired:1b}" "tp Dev 0.5 -60 0.5 -12.5 6"; sleep 3; shot 01_jarvis_lock
r "kill @e[type=!player]" "time set midnight"; tap r; sleep 3; r "tp Dev 0.5 -52 0.5 0 25"; sleep 2; tap F5; tap F5; sleep 1; shot 02_night_hover_front; tap F5; sleep 1; shot 03_night_first
r "stop"; sleep 10
pkill java; true
