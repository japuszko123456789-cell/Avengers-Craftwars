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
sleep 4; click 3; sleep 2; r "attribute Dev minecraft:generic.max_health get" "attribute Dev minecraft:generic.attack_damage get"
r "item replace entity Dev hotbar.0 with avengerscraftwars:hulk_syringe"; sleep 2; click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air"
r "damage Dev 9 minecraft:generic"; sleep 0.7; r "damage Dev 9 minecraft:generic"; sleep 0.7; r "damage Dev 1 minecraft:generic"; sleep 0.7; r "damage Dev 3 minecraft:generic"; sleep 4
r "attribute Dev minecraft:generic.max_health get" "data get entity Dev Health"
shot 01_first
# front view while looking up, level and down
tap F5; sleep 0.4; tap F5; sleep 0.6
n=2; for p in -90 -60 -35 0 40; do r "tp Dev 0.5 -60 0.5 0 $p"; sleep 1.2; shot 0${n}_front_$((p+90)); n=$((n+1)); done
tap F5; sleep 0.6; r "tp Dev 0.5 -60 0.5 0 -60"; sleep 1.2; shot 07_first_up; tap F5; sleep 0.5; r "tp Dev 0.5 -60 0.5 0 -60"; sleep 1; shot 08_back_up
r "tp Dev 0.5 -60 0.5 0 0"
# hurting him while big only tops the bar up a little
sleep 10; shot 09_before_hit; r "damage Dev 6 minecraft:generic"; sleep 0.8; shot 10_after_hit
# then time how long until he calms down
for i in $(seq 30); do date +%T.%N >> rcon.log; r "attribute Dev minecraft:generic.max_health get"; if tail -1 rcon.log | grep -q ' 20'; then break; fi; shot 11_bar_$(printf %02d $i); sleep 4; done
r "stop"; sleep 10
pkill -9 java
ls -l client.log server.log > sizes.txt
for f in client.log server.log; do
  cut -c1-220 $f | sed 's/^\[[0-9:]*\]//' | head -n 300000 | sort | uniq -c | sort -rn | head -40 >> top.txt
  { head -n 2500 $f; echo ......; tail -n 1500 $f; } | cut -c1-400 > $f.cut; mv $f.cut $f
done
true
