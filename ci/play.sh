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
st() { r "data get entity Dev Pos" "data get entity Dev abilities.flying"; }
for c in thor doctor_strange thor; do
  r "gamemode survival Dev" "execute as Dev run craftwars character avengerscraftwars:$c" "tp Dev 0.5 -60 0.5 0 8"; sleep 3; st
  tap r; sleep 1.5; st; shot fly_$c; tap r; sleep 2; st
  r "tp Dev 0.5 -60 0.5 0 8"; sleep 1
  [ $c = doctor_strange ] && { tap g; sleep 2; st; r "tp Dev 0.5 -60 0.5 0 40"; sleep 5; tap g; sleep 2; st; }
  tap r; sleep 1
done
r "execute as Dev run craftwars character none" "data get entity Dev abilities"
r "stop"; sleep 10
pkill java; true
