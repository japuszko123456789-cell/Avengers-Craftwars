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
armor() { r "item replace entity Dev armor.head with diamond_helmet" "item replace entity Dev armor.chest with diamond_chestplate" "item replace entity Dev armor.legs with diamond_leggings" "item replace entity Dev armor.feet with diamond_boots"; }
armor; sleep 1; r "data get entity Dev Inventory"
tap r; sleep 0.5; r "data get entity Dev Inventory"; r "execute as @e[type=item] run data get entity @s Item.id"; shot 01_armor_fell; sleep 8
r "item replace entity Dev armor.chest with elytra"; sleep 0.5; r "data get entity Dev Inventory"
r "kill @e[type=item]" "tp Dev 0.5 -60 0.5 0 3" "summon husk 0.5 -60 14.5 {NoAI:1b}"; sleep 1
tap v; sleep 3; r "data get entity @e[type=husk,limit=1] Health"
tap v; sleep 3; r "data get entity @e[type=husk,limit=1] Health"
r "tp Dev 0.5 -60 0.5 0 -8"; tap F5; tap F5; sleep 1; xdotool keydown v; for i in a b c d e f g h i j; do shot 02_bolt_front_$i; done; xdotool keyup v; tap F5; sleep 1
# spider-man in armour: poses must carry the armour
r "kill @e[type=!player]" "gamemode creative Dev" "item replace entity Dev hotbar.0 with avengerscraftwars:empty_syringe"; sleep 1; click 3; sleep 2
r "item replace entity Dev hotbar.0 with avengerscraftwars:spider_syringe"; sleep 1; click 3; sleep 2
r "item replace entity Dev hotbar.0 with minecraft:air" "gamemode survival Dev" "fill -3 -60 4 3 -52 4 stone"; armor; sleep 1
r "tp Dev 0.5 -60 1.5 0 10"; sleep 1; tap F5; sleep 1; shot 11_spider_stand
tap g; shot 12_spider_shoot; sleep 2
r "tp Dev 0.5 -60 3.3 0 -20"; sleep 0.5; xdotool keydown w; xdotool keydown space; sleep 0.9; shot 13_spider_climb_a; r "data get entity Dev Pos"; shot 14_spider_climb_b; xdotool keyup space; xdotool keyup w; sleep 0.5; shot 15_spider_cling
tap m; sleep 2; shot 16_spider_suit_on; xdotool keydown space; sleep 0.4; xdotool keyup space; sleep 0.5; shot 17_suit_climb
r "data get entity Dev Inventory"
r "stop"; sleep 10
pkill java; true
