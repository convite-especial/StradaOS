#!/bin/bash
# Caça-bugs do Corsário: (1) caixa de apps: o toque num app vai para trás? (2) troca de tema: o app fecha?
PKG=com.stradaos.launcher.corsario.debug
ACT=$PKG/com.stradaos.launcher.Main
OUT=fotos; mkdir -p $OUT
adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && break; sleep 3; done
sleep 10
adb shell input keyevent 82 || true
adb shell wm size 1280x720; adb shell wm density 160; sleep 4
adb install -r -g teste.apk | tail -1
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO READ_EXTERNAL_STORAGE; do adb shell pm grant $PKG android.permission.$p >/dev/null 2>&1; done
( while true; do adb emu geo fix -49.2733 -25.4284 935 8 0 >/dev/null 2>&1; sleep 2; done ) &
shot() { adb shell screencap -p /data/local/tmp/s.png && adb pull /data/local/tmp/s.png "$OUT/$1.png" >/dev/null; echo "foto $1"; }
go() { adb shell "am start -n $ACT --es prueba '$1'" >/dev/null; sleep "${2:-4}"; }
top() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" ; }
vivo() { adb shell pidof $PKG >/dev/null && echo "VIVO" || echo "MORTO"; }
adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 15
go idioma:pt 6
adb shell am start -n $ACT >/dev/null; sleep 8
adb logcat -c
shot a1-inicio
# ---- 1) caixa de apps: botão Apps do dock (barra compacta) e depois o 1º app da grade
adb shell input tap 1161 655; sleep 4
shot a2-caixa-de-apps
echo "antes: $(top)"
adb logcat -c
adb shell input tap 110 170; sleep 5
adb logcat -d -s StradaCaixa:* ActivityTaskManager:I ActivityManager:I | tail -30
shot a3-depois-do-toque-1o-app
echo "depois: $(top)"
adb shell input keyevent 3; sleep 3
adb shell am start -n $ACT >/dev/null; sleep 5
adb shell input tap 1161 655; sleep 4
adb logcat -c
adb shell input tap 330 170; sleep 5
adb logcat -d -s StradaCaixa:* | tail -5
adb shell dumpsys activity top | grep -E "View|Layout|Grid|Main" | head -80
shot a4-depois-do-toque-2o-app
echo "depois 2: $(top)"
adb shell input keyevent 3; sleep 3
adb shell am start -n $ACT >/dev/null; sleep 5
# ---- 2) temas
if [ -n "$TEMAS" ]; then
for t in "tema-premium:aurora" "tema-premium:cobalto" "tema-premium:" "diseno:izq" "diseno:lateral" "diseno:normal" "diseno:velo-1" "diseno:velo-2" "diseno:base" "tema:claro" "tema:oscuro"; do
  adb logcat -c
  go "$t" 8
  echo "== $t: $(vivo)"
  n=$(echo "$t" | tr ':' '-')
  shot "t-$n"
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $ACT >/dev/null; sleep 10
  echo "   reabrir: $(vivo)"
  adb logcat -d | grep -A25 -E "FATAL EXCEPTION|AndroidRuntime: java|Process: $PKG" | head -60 > "$OUT/crash-$n.txt"
  [ -s "$OUT/crash-$n.txt" ] && { echo "   CRASH:"; head -25 "$OUT/crash-$n.txt"; }
done
fi
adb shell "run-as $PKG cat shared_prefs/launcher.xml" > $OUT/prefs-final.xml 2>/dev/null
# fotos para o repositório (daqui, para não depender do passo seguinte)
( cd $OUT && git init -q -b fotos && git config user.name github-actions && git config user.email github-actions@users.noreply.github.com && git add -A && git commit -q -m fotos && git push -f "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" HEAD:bugs-corsario ) || true
exit 0
# v2
