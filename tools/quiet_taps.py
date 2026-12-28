"""Counts what the band sent within 3.5 s of each beep in runs without buzzing. Usage: quiet_taps.py run.txt..."""
import re, sys
for path in sys.argv[1:]:
    ev = [(int(m[1]), m[2], m[3]) for m in re.finditer(r"AirTap\s*: \S+ \d+ (\d+) (\S+) (.*)", open(path, encoding="utf-8", errors="replace").read())]
    mode = next(d for _, k, d in ev if k == "start").split()[0]
    cues = [t for t, k, _ in ev if k == "cue"]
    ready = any(k == "listen" and d == "ready" for _, k, d in ev)
    sent = [(t, k, d) for t, k, d in ev if k in ("ntf", "trk", "link") and cues and cues[0] - 3000 <= t <= cues[-1] + 5000]
    print(mode, "listening" if ready else "NOT LISTENING", "| near each beep:", [sum(c <= t < c + 3500 for t, _, _ in sent) for c in cues], "| in between:", sum(not any(c <= t < c + 3500 for c in cues) for t, _, _ in sent))
    for e in sent[:12]: print("   ", *e)
