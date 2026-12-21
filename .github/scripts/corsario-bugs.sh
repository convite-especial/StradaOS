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
# ---- 1) caixa de apps pelo botão do dock (texto «Apps»)
dump() { adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; adb pull /data/local/tmp/ui.xml ui.xml >/dev/null 2>&1; }
pos() { python3 - "$1" <<'PY'
import re,sys,os
s=open('ui.xml',encoding='utf-8').read() if os.path.exists('ui.xml') else ''
m=re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%re.escape(sys.argv[1]),s)
print('%d %d'%((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else '')
PY
}
dump; P=$(pos Apps); echo "Apps em: $P"; [ -z "$P" ] && P="1161 680"
adb shell input tap $P; sleep 4
shot a2-caixa-de-apps
dump; cp ui.xml $OUT/ui-caixa.xml
P=$(pos Ajustes); [ -z "$P" ] && P=$(pos Settings); [ -z "$P" ] && P=$(pos Configurações); echo "app Ajustes/Configurações em: $P"
python3 - <<'PY' > $OUT/apps-na-caixa.txt
import re,os
s=open('ui.xml',encoding='utf-8').read() if os.path.exists('ui.xml') else ''
for m in re.finditer(r'text="([^"]+)"[^>]*bounds="([^"]+)"',s): print(m[1],m[2])
PY
head -40 $OUT/apps-na-caixa.txt
# toca no 1º ícone de app que achar (qualquer texto que não seja do inicio)
Q=$(python3 - <<'PY'
import re,os
s=open('ui.xml',encoding='utf-8').read() if os.path.exists('ui.xml') else ''
for m in re.finditer(r'text="([^"]+)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s):
    t=m[1]
    if t in ('Calculator','Calculadora','Calendar','Agenda','Clock','Relógio','Contacts','Contatos','Files','Arquivos','Chrome','Câmera','Camera'):
        print('%d %d %s'%((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2,t)); break
PY
)
echo "toque em: $Q"
if [ -n "$Q" ]; then set -- $Q; adb shell input tap $1 $2; sleep 5; shot a3-depois-do-toque; top; fi
adb shell input keyevent 3; sleep 3
adb shell am start -n $ACT >/dev/null; sleep 5
# ---- 2) temas
for t in "tema-premium:aurora" "tema-premium:cobalto" "lic-prueba:1" "tema-premium:faro" "tema-premium:carbono" "tema-premium:cards" "tema-premium:cockpit" "tema-premium:mirage" "tema-premium:cristal" "tema-premium:" "tema:claro" "tema:oscuro"; do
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
adb shell "run-as $PKG cat shared_prefs/launcher.xml" > $OUT/prefs-final.xml 2>/dev/null
exit 0
