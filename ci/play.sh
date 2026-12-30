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
r "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "time set noon" "weather clear" "kill @e[type=!player]"
r "gamemode survival Dev" "tp Dev 0.5 -60 0.5 0 5" "item replace entity Dev hotbar.0 with avengerscraftwars:doctorstrange_syringe"
sleep 4; click 3; sleep 2; shot 01_powers
tap h; sleep 2; shot 02_menu; tap Escape; sleep 1
tap F5; sleep 1; shot 03_skin_back; tap F5; sleep 1; shot 04_skin_front; tap m; sleep 1.5; shot 05_suit_front; tap F5; sleep 0.5; tap F5; sleep 1; shot 06_suit_back; tap F5; sleep 0.5; tap F5
r "tp Dev 0.5 -60 0.5 0 8" "item replace entity Dev hotbar.0 with minecraft:air"; sleep 1
tap r; sleep 1.5; r "data get entity Dev abilities.flying" "data get entity Dev Pos"; shot 07_levitate; tap r; sleep 2; r "data get entity Dev abilities.flying" "data get entity Dev abilities.mayfly"
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 8" "summon husk 0.5 -60 8 {Health:200f,Attributes:[{Name:\"generic.max_health\",Base:200}]}"; sleep 1
tap g; sleep 0.8; shot 08_whip; tap F5; sleep 0.3; shot 09_whip_back; tap F5; tap F5; sleep 3; r "data get entity @e[type=husk,limit=1] Health"
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 8" "effect give Dev minecraft:instant_health 1 5" "summon husk 0.5 -60 3 {PersistenceRequired:1b}"; sleep 0.2
tap v; sleep 1; shot 10_shield; r "data get entity Dev Health"; sleep 2.5; tap F5; sleep 0.3; shot 11_shield_back; r "data get entity Dev Health"; tap F5; tap F5
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 5"; sleep 8
# fail: press nothing
tap z; sleep 1.2; shot 12_game; sleep 2; shot 13_failed; sleep 2; r "data get entity Dev Pos"; shot 14_cooldown; sleep 10
# win: press the four keys on time
n=$(grep -c MINIGAME client.log); tap z
for i in $(seq 100); do [ $(grep -c MINIGAME client.log) -gt $n ] && break; sleep 0.02; done
keys=$(grep MINIGAME client.log | tail -1 | awk '{print $NF}'); echo keys $keys
sleep 1.68
for i in 0 1 2 3; do k=${keys:$i:1}; xdotool keydown $k; sleep 0.06; xdotool keyup $k; [ $i = 1 ] && shot 15_progress; [ $i = 1 ] && sleep 0.0; python3 -c "import time; time.sleep(max(0, $( [ $i = 1 ] && echo 1.35 || echo 1.69 )))"; done
sleep 1; shot 16_portal; r "data get entity Dev Pos"
xdotool keydown w; sleep 1.5; xdotool keyup w; sleep 6; shot 17_arrived; r "data get entity Dev Pos" "data get entity Dev Health"
r "stop"; sleep 10
pkill java; true
