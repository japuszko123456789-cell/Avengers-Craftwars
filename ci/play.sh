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
cat > /tmp/win.py <<'PY'
import subprocess, sys, time, re
log = open('client.log', errors='replace'); log.seek(0, 2)
def wait(word, limit=8):
    end = time.time() + limit; buf = ''
    while time.time() < end:
        part = log.readline()
        if not part: time.sleep(0.005); continue
        if word in part: return part.strip()
    return None
subprocess.run(['xdotool', 'keydown', 'z']); time.sleep(0.15); subprocess.run(['xdotool', 'keyup', 'z'])
line = wait('MINIGAME')
keys = line.split()[-1]; print('keys', keys)
at = time.time() + 1.72
for k in keys:
    time.sleep(max(0, at - time.time()))
    subprocess.run(['xdotool', 'keydown', k]); pressed = time.time(); time.sleep(0.04); subprocess.run(['xdotool', 'keyup', k])
    print('sent', k, wait('PRESS', 1))
    at = pressed + 1.75
PY
for attempt in 1 2 3; do python3 /tmp/win.py | tee -a rcon.log; sleep 1; grep -q 'Portal open' client.log && break; sleep 11; done
shot 04_portal; r "data get entity Dev Pos"; tap F5; sleep 0.6; shot 05_portal_behind; tap F5; tap F5
xdotool keydown w; sleep 1.2; xdotool keyup w; sleep 8; shot 06_arrived; r "data get entity Dev Pos" "data get entity Dev Health"
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
