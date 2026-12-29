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
tap F5; tap F5; sleep 1
tap r; sleep 0.8; shot 02_arm_flying; sleep 0.4; shot 03_arm_on; sleep 1.4; shot 04_legs; sleep 1; shot 05_chest; sleep 3; shot 06_suited_front
tap F5; sleep 2; shot 07_first_person_hud
tap m; sleep 0.5; shot 08_sending_away; sleep 6
tap r; sleep 0.7; shot 09_fp_gauntlet; sleep 0.4; shot 10_fp_gauntlet_b; sleep 8
tap h; sleep 2; shot 11_menu; tap Escape; sleep 1

# flight
tap r; sleep 3; shot 12_fp_hover; r "data get entity Dev Pos"
tap F5; sleep 1; shot 13_hover_back; tap F5; sleep 1; shot 14_hover_front; tap F5
r "tp Dev 0.5 -50 0.5 0 5"; sleep 1; tap F5; xdotool keydown Control_L; xdotool keydown w; sleep 2; shot 15_fast_back; xdotool keyup w; xdotool keyup Control_L; tap F5
xdotool keydown Control_L; xdotool keydown w; sleep 2; shot 16_fast_front; xdotool keyup w; xdotool keyup Control_L; tap F5
sleep 8; r "data get entity Dev Pos"; shot 17_still_flying_no_kick
# drop from height: superhero landing
r "tp Dev 0.5 -48 0.5 0 15"; sleep 2; tap F5; tap F5; tap r; sleep 1.3; shot 18_landing; sleep 2; r "data get entity Dev Health"; tap F5

# weapons
r "kill @e[type=!player]" "tp Dev 0.5 -60 0.5 0 5" "summon minecraft:husk 0.5 -60 7.5 {NoAI:1b,Rotation:[180f,0f],PersistenceRequired:1b}"
sleep 3; xdotool keydown v; sleep 0.6; shot 19_repulsor_fp; sleep 0.4; xdotool keyup v; r "data get entity @e[type=husk,limit=1] Health"
tap F5; xdotool keydown v; sleep 0.5; shot 20_repulsor_third; xdotool keyup v; tap F5; tap F5
r "kill @e[type=!player]" "summon minecraft:iron_golem 0.5 -60 9.5 {NoAI:1b,PersistenceRequired:1b}" "tp Dev 0.5 -60 0.5 0 2"; sleep 3
tap g; sleep 0.4; shot 21_unibeam_charge; sleep 0.9; shot 22_unibeam_fp; sleep 3; r "data get entity @e[type=iron_golem,limit=1] Health"
sleep 14; tap F5; tap g; sleep 1.4; shot 23_unibeam_third; sleep 3; tap F5; tap F5
r "kill @e[type=!player]" "summon minecraft:husk -5 -60 12 {NoAI:1b,PersistenceRequired:1b}" "summon minecraft:husk 0.5 -60 14 {NoAI:1b,PersistenceRequired:1b}" "summon minecraft:husk 6 -60 12 {NoAI:1b,PersistenceRequired:1b}" "tp Dev 0.5 -60 0.5 0 0"; sleep 3
tap z; sleep 0.25; shot 24_missiles; sleep 0.3; shot 25_missiles_b; sleep 4; r "execute as @e[type=husk] run data get entity @s Health"
tap n; sleep 1; tap F5; tap F5; sleep 1; shot 26_faceplate_open; tap F5; tap n

# the spider syringe takes over, then the lead from the main hand
r "kill @e[type=!player]" "gamemode creative Dev" "item replace entity Dev hotbar.0 with avengerscraftwars:spider_syringe" "tp Dev 0.5 -60 0.5 0 8"; sleep 2; click 3; sleep 2; r "item replace entity Dev hotbar.0 with minecraft:air" "gamemode survival Dev"; tap m; sleep 2; shot 27_spider_now
r "summon minecraft:husk 0.5 -60 3.5 {NoAI:1b,Rotation:[180f,0f],PersistenceRequired:1b}" "tp Dev 0.5 -60 0.5 0 8"; sleep 2; tap z; sleep 6; tap c; sleep 2; shot 28_lead_fp
tap F5; r "tp Dev 0.5 -60 1.0 60 20"; sleep 3; shot 29_lead_third
r "stop"; sleep 10
pkill java; true
