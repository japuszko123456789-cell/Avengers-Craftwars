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
r "data get entity Dev Health"
r "summon minecraft:arrow 0.5 -59 5 {Motion:[0.0d,0.08d,-1.6d]}"; sleep 0.4; shot 01_arrow; sleep 2
r "summon minecraft:arrow 0.5 -59 5 {Motion:[0.0d,0.08d,-1.6d]}"; sleep 2
r "data get entity Dev Health"; r "execute as @e[type=arrow] run data get entity @s Pos"; shot 02_arrows_on_floor
# hovering low switches flight off (flags bit 8 is flying)
tap r; sleep 3; r "data get entity Dev ForgeData.PlayerPersisted"; r "tp Dev 0.5 -59.6 0.5 0 0"; sleep 2; r "data get entity Dev ForgeData.PlayerPersisted"; r "data get entity Dev Pos"; shot 03_low_cut
# turn a full circle, fly, then land: the head must stay put
sleep 2; for i in 1 2 3 4 5 6 7 8; do xdotool mousemove_relative -- 300 0; sleep 0.1; done; sleep 1
tap r; sleep 1.5; xdotool keydown w; sleep 0.8; xdotool keyup w; sleep 1
r "execute as Dev at @s run tp @s ~ -50 ~"; sleep 1.5; tap F5; tap F5; sleep 0.5; tap r; sleep 1.15; shot 04_land_a; shot 05_land_b; shot 06_land_c; shot 07_land_d
r "stop"; sleep 10
pkill java; true
