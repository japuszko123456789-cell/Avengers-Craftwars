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
sleep 4; click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air"; tap m; sleep 1
tap F5; sleep 1; shot 01_back; tap F5; sleep 1; shot 02_front; tap h; sleep 2; shot 03_menu; tap Escape; sleep 0.5; tap F5; sleep 0.5
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 8" "summon husk 0.5 -60 3 {PersistenceRequired:1b}"; tap v; sleep 3.5; r "data get entity Dev Health"; sleep 4; r "data get entity Dev Health"
r "kill @e[type=!player]" "effect give Dev minecraft:instant_health 1 5" "tp Dev 0.5 -60 0.5 0 5"; sleep 3
n=$(grep -c MINIGAME client.log); tap z
for i in $(seq 200); do [ $(grep -c MINIGAME client.log) -gt $n ] && break; sleep 0.02; done
keys=$(grep MINIGAME client.log | tail -1 | awk '{print $NF}'); echo keys $keys
python3 - "$keys" <<'PY'
import subprocess, sys, time
next_press = time.time() + 1.70
for k in sys.argv[1]:
    time.sleep(max(0, next_press - time.time()))
    subprocess.run(['xdotool', 'keydown', k]); pressed = time.time()
    time.sleep(0.05); subprocess.run(['xdotool', 'keyup', k])
    next_press = pressed + 1.77
PY
sleep 1.2; shot 04_portal; r "data get entity Dev Pos"
tap F5; sleep 0.5; shot 05_portal_behind; tap F5; tap F5
xdotool keydown w; sleep 1.5; xdotool keyup w; sleep 8; shot 06_arrived; r "data get entity Dev Pos" "data get entity Dev Health"
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
