#!/bin/bash
# Fotos da tela do Corsário (ver corsario-fotos.yml).
PKG=com.stradaos.launcher.corsario.debug
ACT=$PKG/com.stradaos.launcher.Main
OUT=fotos; mkdir -p $OUT
adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && break; sleep 3; done
sleep 10
adb shell input keyevent 82 || true
adb shell wm size 1280x720; adb shell wm density 160; sleep 4
adb install -r -g teste.apk | tail -1
adb shell pm list packages | grep stradaos
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO READ_EXTERNAL_STORAGE; do adb shell pm grant $PKG android.permission.$p >/dev/null 2>&1; done
# GPS: velocidade em nós (0 = parado)
VEL=0
( while true; do adb emu geo fix -49.2733 -25.4284 935 8 $(cat /tmp/vel 2>/dev/null || echo 0) >/dev/null 2>&1; sleep 1; done ) &
GEO=$!
echo 0 > /tmp/vel
shot() { adb shell screencap -p /data/local/tmp/s.png && adb pull /data/local/tmp/s.png "$OUT/$1.png" >/dev/null; echo "foto $1"; }
go() { adb shell "am start -n $ACT --es prueba '$1'" >/dev/null; sleep "${2:-4}"; }
adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 15
go idioma:pt 6
go tema:oscuro 4
go "pref:car_name=s:Corsa Max" 3
go "pref:car_tag=s:Sedan 2009" 3
go pref:accent=-30177 4
go pista-demo:Olha_oq_ce_fez_comigo 4
adb shell am start -n $ACT >/dev/null; sleep 12
shot 1-inicio-parado
# andando: sobe a velocidade aos poucos (o conta-giros adivinha a marcha)
for v in 5 9 13 17 21 25 28 30; do echo $v > /tmp/vel; sleep 3; done
sleep 4
shot 2-inicio-andando-55kmh
# mapa em tela cheia: toca no botão pelo texto
adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; adb pull /data/local/tmp/ui.xml ui.xml >/dev/null 2>&1
B=$(python3 - <<'PY'
import re
s=open('ui.xml',encoding='utf-8').read() if __import__('os').path.exists('ui.xml') else ''
m=re.search(r'text="Tela cheia"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
print('%d %d'%((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else '')
PY
)
echo "botão tela cheia: $B"
[ -z "$B" ] && B="728 111"   # onde o botão fica na tela 1280x720
if [ -n "$B" ]; then adb shell input tap $B; sleep 6; shot 3-mapa-tela-cheia; adb shell input keyevent 4; sleep 3; fi
echo 0 > /tmp/vel; sleep 5
adb shell am start -n $PKG/com.stradaos.launcher.DiarioActivity >/dev/null; sleep 8
shot 4-diario-de-bordo
adb shell input keyevent 4; sleep 2
go ajustes:3 6
shot 5-ajustes
kill $GEO 2>/dev/null
ls -l $OUT
exit 0
