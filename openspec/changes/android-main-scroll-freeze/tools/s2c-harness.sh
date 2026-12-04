#!/bin/bash
# s2c repro harness.
# usage: harness.sh <variant: install|forcestop|clear> <delay_ms> <iters> <tag>
# Writes a TSV line per iteration to /tmp/opencode/s2c/results-<tag>.tsv and exits 2 on a freeze.
set -u
export ANDROID_HOME=/home/coh/Android/Sdk
S=emulator-5580
PKG=org.duzgun.eksiengelplus
ACT=$PKG/.BrowserActivity
variant=${1:-install}
delay=${2:-1000}
iters=${3:-40}
tag=${4:-$variant-$delay}
APK=${APK:-/home/coh/Projects/EksiEngelPlus/android/app/build/outputs/apk/github/debug/app-github-debug.apk}
OUT=/tmp/opencode/s2c
mkdir -p $OUT
RES=$OUT/results-$tag.tsv
: > $RES

fwd() {
  local pid
  pid=$(adb -s $S shell cat /proc/net/unix 2>/dev/null | grep -o 'webview_devtools_remote_[0-9]*' | head -1 | sed 's/.*_//')
  [ -z "$pid" ] && return 1
  adb -s $S forward --remove tcp:9222 >/dev/null 2>&1
  adb -s $S forward tcp:9222 localabstract:webview_devtools_remote_$pid >/dev/null || return 1
  return 0
}

state() { # prints scrollTop max readyState url
  node -e '
    (async () => {
      const list = await (await fetch("http://127.0.0.1:9222/json")).json();
      const p = list.find(x => x.type === "page"); if (!p) { console.log("NA NA NA NA"); return; }
      const ws = new WebSocket(p.webSocketDebuggerUrl);
      await new Promise(r => ws.addEventListener("open", r));
      const v = await new Promise((res) => {
        ws.addEventListener("message", e => { const m = JSON.parse(e.data); if (m.id === 1) res(m.result?.result?.value); });
        ws.send(JSON.stringify({ id: 1, method: "Runtime.evaluate", params: { returnByValue: true,
          expression: "JSON.stringify({y:Math.round((document.scrollingElement||document.documentElement).scrollTop),m:Math.round((document.scrollingElement||document.documentElement).scrollHeight-innerHeight),r:document.readyState,u:location.pathname})" } }));
        setTimeout(() => res("NA NA NA NA"), 8000);
      });
      ws.close();
      const o = JSON.parse(v || "{}");
      console.log(`${o.y ?? "NA"} ${o.m ?? "NA"} ${o.r ?? "NA"} ${o.u ?? "NA"}`);
    })().catch(() => console.log("NA NA NA NA"));
  ' 2>/dev/null
}

swipe() { adb -s $S shell input swipe 540 1850 540 550 "$1"; sleep 0.35; }

seed_clear() {
  adb -s $S shell pm clear $PKG >/dev/null
  adb -s $S shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
  # Generated here, never committed: an empty device token only costs a fresh
  # pairing request inside this throwaway install.
  cat > "$OUT/identity.json" <<'JSON'
{"clientUid":"","firstRunAtMillis":0,"consentVersion":0,"eksiNick":"","eksiUserId":0,"lastNotesVersion":"0.6.5","historyDeviceToken":"","historyPairRequest":0}
JSON
  adb -s $S push $OUT/identity.json /data/local/tmp/identity.json >/dev/null 2>&1
  adb -s $S shell "run-as $PKG mkdir -p files/datastore" >/dev/null 2>&1
  adb -s $S shell "run-as $PKG cp /data/local/tmp/identity.json files/datastore/identity.json" >/dev/null 2>&1
}

echo "harness tag=$tag variant=$variant delay=${delay}ms iters=$iters apk=$APK"
for i in $(seq 1 $iters); do
  case $variant in
    install) adb -s $S install -r "$APK" >/dev/null 2>&1 ;;
    forcestop) adb -s $S shell am force-stop $PKG ;;
    clear) seed_clear ;;
  esac
  adb -s $S logcat -c >/dev/null 2>&1
  adb -s $S shell am start -n $ACT >/dev/null 2>&1
  # a permission dialog would swallow the swipes: answer it, then relaunch
  sleep 1
  if adb -s $S shell dumpsys activity activities 2>/dev/null | grep -q "topResumedActivity.*permissioncontroller"; then
    adb -s $S shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
    adb -s $S shell input tap 540 1312 >/dev/null 2>&1
    sleep 0.5
    adb -s $S shell am start -n $ACT >/dev/null 2>&1
    sleep 1
  fi
  # wait for the devtools socket (the renderer takes a moment in a fresh process)
  for w in $(seq 1 20); do
    adb -s $S shell cat /proc/net/unix 2>/dev/null | grep -q webview_devtools_remote && break
    sleep 0.3
  done
  # delay in ms -> seconds for sleep
  sleep $(awk "BEGIN{printf \"%.2f\", $delay/1000}")
  # owner-like burst: 3 fast flings + 2 slow drags
  for k in 1 2 3; do swipe 130; done
  for k in 1 2; do swipe 900; done
  sleep 1.0
  if ! fwd; then
    printf "%s\t%s\tNO_DEVTOOLS\t\t\t\n" "$i" "$variant" >> $RES
    continue
  fi
  read -r y m r u <<< "$(state)"
  verdict=ok
  y2=$y; m2=$m
  if [ "$r" = "complete" ] && [ "$m" != "NA" ] && [ "$m" -gt 200 ] 2>/dev/null && [ "$y" != "NA" ] && [ "$y" -lt $((m - 200)) ] 2>/dev/null; then
    # three probe swipes, one state read after each: a live page moves on at least one
    stable=1
    for k in 1 2 3; do
      swipe 900
      sleep 0.5
      read -r yy mm rr uu <<< "$(state)"
      [ "$uu" != "$u" ] && { stable=0; break; }
      [ "$yy" != "$y" ] && stable=0
      y2=$yy; m2=$mm
    done
    if [ "$stable" = "1" ] && [ "$u" = "$uu" ]; then
      # two idle frames 1.2 s apart must also be identical before calling it frozen
      h1=$(adb -s $S exec-out screencap -p | sha256sum | cut -c1-16)
      sleep 1.2
      h2=$(adb -s $S exec-out screencap -p | sha256sum | cut -c1-16)
      if [ "$h1" = "$h2" ]; then verdict=FROZEN; else verdict=stable-animating; fi
    else
      verdict=moved
    fi
  else
    verdict=short
  fi
  printf "%s\t%s\ty=%s\tmax=%s\trs=%s\t%s\tafter=%s/%s\t%s\n" "$i" "$variant" "$y" "$m" "$r" "$u" "$y2" "$m2" "$verdict" >> $RES
  printf "iter %s/%s y=%s max=%s %s %s\n" "$i" "$iters" "$y" "$m" "$verdict" "$u"
  if [ "$verdict" = "FROZEN" ]; then
    adb -s $S exec-out screencap -p > $OUT/s2c-frozen-$tag.png
    adb -s $S logcat -d -s SwipeRefreshGate:* > $OUT/s2c-frozen-$tag-logcat.txt 2>&1
    adb -s $S shell dumpsys activity top > $OUT/s2c-frozen-$tag-dumpsys.txt 2>&1
    adb -s $S shell top -n 1 -b > $OUT/s2c-frozen-$tag-top.txt 2>&1
    node $OUT/capture.mjs "$tag" > $OUT/s2c-frozen-$tag-cdp.json 2>&1
    echo "*** FROZEN iter $i ($tag) — evidence in $OUT/s2c-frozen-$tag*"
    exit 2
  fi
done
echo "no freeze in $iters iterations ($tag)"
