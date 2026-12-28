"""Does anything the band sends separate double-taps from no taps?

    python tools/compare_taps.py run1.txt run2.txt ...     logcat dumps with AirTap lines, in any order
    python tools/compare_taps.py --signal lift *.txt       compare another gesture's runs with control
    python tools/compare_taps.py --self-test

Exit code: 0 a channel separates, 1 none does, 2 not enough data.

The rule, fixed before any recording was made. The time after each beep is a
window. A channel separates only if it is hit in at least TAP_RATE of the
usable tap windows and at most CONTROL_RATE of the control ones, with at least
MIN_WINDOWS of each, and shows up at least LOCK times as often inside the tap
windows as in the same runs outside them. With 8 and 8 windows, chance alone
does this about once in 1,400 for one channel.
"""
import random
import re
import statistics
import sys
from collections import Counter

WINDOW_MS = 3500      # a double-tap within a second of the beep, and time for the band to report it
MIN_WINDOWS = 8
TAP_RATE = 0.8
CONTROL_RATE = 0.1
LOCK = 3
MIN_REPLIES = 3       # fewer in a window means the band was not being buzzed
UNUSUAL = 0.02        # a tracker packet size is unusual below this share of all packets, both groups pooled
LINE = re.compile(r"AirTap\s*(?:\(\s*\d+\))?:\s+(r\w+) (\d+) (-?\d+) (\w+) (.*)")


class Run:
    def __init__(self, name, lines):
        self.name = name
        self.events = [(t, kind, detail) for t, kind, detail in (lines[i] for i in sorted(lines))]
        first = self.of("start")
        self.head = dict(p.split("=", 1) for p in first[0][1].split()) if first else {}
        self.mode = self.head.get("mode", "?")
        self.cues = [t for t, _ in self.of("cue")]
        buzz, stop = self.of("buzz"), self.of("stop")
        self.problem = None
        if 0 not in lines or not self.of("end"):
            self.problem = "start or end missing"
        elif len(lines) != max(lines) + 1:
            self.problem = "log lines missing"
        elif not buzz or not stop or not self.cues:
            self.problem = "the band never buzzed or no beep was reached"
        elif not any(d == "ready" for _, d in self.of("listen")):
            self.problem = "the listener never connected"
        if self.problem:
            return
        self.begin, self.stop = buzz[0][0], stop[0][0]
        self.drops, self.deaf = self._coverage()
        # Events happen in time order, but lines may be written slightly out of it.
        self.events.sort(key=lambda e: e[0])
        self.windows = [(c, c + WINDOW_MS) for c in self.cues if c + WINDOW_MS <= self.stop]
        self.usable = [w for w in self.windows if self._clear(w) and len(self.within("rep", w)) >= MIN_REPLIES]
        self.outside = self._outside()

    def of(self, kind):
        return [(t, d) for t, k, d in self.events if k == kind]

    def within(self, kind, w):
        return [d for t, d in self.of(kind) if w[0] <= t < w[1]]

    def _coverage(self):
        """When the link dropped, and the spans in which we could not hear the band."""
        drops, deaf, since = [], [], None
        for t, kind, d in sorted(self.events, key=lambda e: e[0]):
            lost = (kind == "link" and d.startswith("down")) or \
                   (kind == "ring" and not d.endswith(("error=null", "error=BUSY")) and t < self.stop)
            if lost and since is None:
                drops.append(t)
                since = t
            elif since is not None and kind == "listen" and d == "ready":
                deaf.append((since, t))
                since = None
        if since is not None:
            deaf.append((since, float("inf")))
        return drops, deaf

    def _clear(self, w):
        return all(b <= w[0] or a >= w[1] for a, b in self.deaf)

    def _outside(self):
        """Buzzing time that is in no window, as spans in which the band was heard."""
        spans, at = [], self.begin
        for w in self.windows + [(self.stop, self.stop)]:
            if w[0] - at > 200 and self._clear((at, w[0])):
                spans.append((at, w[0]))
            at = w[1]
        return spans


def parse(texts):
    runs = {}
    for text in texts:
        for m in LINE.finditer(text):
            runs.setdefault(m[1], {})[int(m[2])] = (int(m[3]), m[4], m[5].strip())
    return [Run(name, lines) for name, lines in runs.items()]


def labels(run, w, unusual):
    """Everything that happened in a span, as channel names."""
    out = []
    for d in run.within("req", w):
        f = dict(p.split("=", 1) for p in d.split())
        out += ["request " + f["path"]] + [f"request {f['path']} {i}" for i in f.get("ids", "").split(",") if i]
    out += ["notification " + d.split()[0][2:] for d in run.within("ntf", w)]
    out += ["tracker packet of unusual size" for d in run.within("trk", w) if d in unusual]
    for d in run.within("rep", w):
        f = dict(p.split("=", 1) for p in d.split())
        out += ["write answered " + f["code"]] + (["write answer size " + f["n"]] if "n" in f else [])
    out += ["stack event " + d for d in run.within("stack", w)] + ["dtls " + d.split()[0] for d in run.within("dtls", w)]
    out += ["link " + re.split("[ =]", d)[0] for d in run.within("link", w) if not d.startswith("down")]
    return out


def measures(run, w):
    ms = [int(re.search(r"ms=(\d+)", d)[1]) for d in run.within("rep", w)]
    sizes = [int(d[2:]) for d in run.within("trk", w)]
    secs = (w[1] - w[0]) / 1000
    return {"answers per second": len(ms) / secs, "median answer time": statistics.median(ms) if ms else 0,
            "slowest answer": max(ms, default=0), "tracker packets per second": len(sizes) / secs,
            "tracker bytes per second": sum(sizes) / secs}


def relative(run, w):
    """A window's measures against the same run outside its windows, so a slow run is not mistaken for a tap."""
    base = [measures(run, s) for s in run.outside if s[1] - s[0] >= 1000]
    if not base:
        return {}
    return {k: v / max(statistics.median(b[k] for b in base), 0.01) for k, v in measures(run, w).items()}


def compare(control, tap):
    """Rows of (channel, control hits, control windows, tap hits, tap windows, locked to the beeps)."""
    sizes = Counter(d for r in control + tap for _, d in r.of("trk"))
    unusual = {d for d, n in sizes.items() if n < UNUSUAL * sum(sizes.values())}
    inside = {id(g): [(r, w, set(labels(r, w, unusual))) for r in g for w in r.usable] for g in (control, tap)}
    con, tp = inside[id(control)], inside[id(tap)]
    in_secs = len(tp) * WINDOW_MS / 1000
    out_spans = [(r, s) for r in tap for s in r.outside]
    out_secs = sum(s[1] - s[0] for _, s in out_spans) / 1000
    in_count = Counter(x for r, w, _ in tp for x in labels(r, w, unusual))
    out_count = Counter(x for r, s in out_spans for x in labels(r, s, unusual))
    rows = []
    for name in sorted({x for _, _, found in con + tp for x in found}):
        locked = in_count[name] / max(in_secs, 1) >= LOCK * out_count[name] / max(out_secs, 1)
        rows.append((name, sum(name in f for *_, f in con), len(con), sum(name in f for *_, f in tp), len(tp), locked))
    cv, tv = [relative(r, w) for r, w, _ in con], [relative(r, w) for r, w, _ in tp]
    cv, tv = [v for v in cv if v], [v for v in tv if v]
    for name in (cv[0] if cv and tv else {}):
        for word, sign in (("higher", 1), ("lower", -1)):
            limit = max(sign * v[name] for v in cv)
            rows.append((f"{name} {word} than any control", 0, len(cv), sum(sign * v[name] > limit for v in tv), len(tv), True))
    # Windows that began on a live link, whether or not it survived them.
    def drops(group):
        ws = [(r, w) for r in group for w in r.windows if not any(a < w[0] < b for a, b in r.deaf)]
        return sum(any(w[0] <= t < w[1] for t in r.drops) for r, w in ws), len(ws)
    rows.append(("link dropped", *drops(control), *drops(tap), True))
    return rows


def judge(rows):
    fits = [r for r in rows if r[4] and r[3] / r[4] >= TAP_RATE and r[1] <= CONTROL_RATE * r[2] and r[5]]
    enough = [r for r in fits if r[2] >= MIN_WINDOWS and r[4] >= MIN_WINDOWS]
    return fits, enough


def report(runs, signal="tap"):
    say = print
    good = []
    for r in runs:
        if r.problem or r.mode not in ("control", signal):
            say(f"{r.name} {r.mode}: left out, {r.problem or 'other mode'}")
            continue
        good.append(r)
        say(f"{r.name} {r.mode}: style {r.head.get('style')}, {len(r.usable)} of {len(r.cues)} windows usable, "
            f"{len(r.drops)} link drops, {len(r.of('rep'))} writes answered")
        if r.head.get("beep") != "true":
            say("  no beep could be heard in this run; the windows mean nothing unless the wearer was cued another way")
    if len({r.head.get("style") for r in good}) > 1:
        say("NOT ENOUGH DATA: the runs used different styles")
        return 2
    control, tap = [r for r in good if r.mode == "control"], [r for r in good if r.mode == signal]
    rows = compare(control, tap)
    say(f"\n{'channel':52} {'control':>9} {signal:>9}")
    for name, ch, cn, th, tn, locked in rows:
        say(f"{name:52} {f'{ch}/{cn}':>9} {f'{th}/{tn}':>9}{'' if locked else '  not tied to the beeps'}")
    fits, enough = judge(rows)
    say(f"\n{len(rows)} channels compared.")
    if enough:
        say("SEPARATES: " + "; ".join(r[0] for r in enough) + "\nRepeat with fresh runs before building on it.")
        return 0
    if min(sum(len(r.usable) for r in g) for g in (control, tap)) < MIN_WINDOWS:
        say(f"NOT ENOUGH DATA: at least {MIN_WINDOWS} usable windows of each kind are needed."
            + (" So far these fit: " + "; ".join(r[0] for r in fits) if fits else ""))
        return 2
    say("NO CHANNEL SEPARATES. This counts against taps only if the band registered them (its light flashed).")
    return 1


# --- self-test on made-up recordings ---

def fake(name, mode, rng, tap=None, drop=None, polling=False, slow=1.0):
    ev = [(0, "start", f"mode={mode} style=HARD beat=120 beep=true"), (900, "listen", "ready"),
          (5000, "session", "open"), (5200, "buzz", "started")]
    cues = [5200 + c for c in (3000, 8000, 13000, 18000)]
    stop = 27200
    ev += [(c, "cue", str(i + 1)) for i, c in enumerate(cues)] + [(stop, "stop", "complete")]
    down = (drop, drop + 2500) if drop else (0, 0)
    if drop:
        ev += [(drop, "link", "down status=8"), (drop + 5, "ring", "pulses=9 error=GATT_CONNECT"),
               (drop + 1700, "session", "open"), (drop + 2500, "listen", "ready")]
    t = 5200
    while t < stop:
        if not down[0] <= t < down[1]:
            ms = int(rng.gauss(60, 15) * slow + (400 if rng.random() < .03 else 0))
            if tap == "slow" and any(c + 400 < t < c + 900 for c in cues):
                ms += 3000
            ev += [(t + 1, "trk", "n=57"), (t + 2, "trk", "n=1"), (t + 3, "rep", f"code=2.4 n=0 ms={max(ms, 5)}")]
        t += 125
    for _ in range(3):
        ev.append((rng.randrange(5200, stop), "trk", f"n={rng.randrange(60, 244)}"))
    if polling:
        ev += [(t, "trk", "n=106") for t in range(5300, stop, 1000)] + [(t, "req", "path=sync/request m=POST n=35") for t in range(5400, stop, 1000)]
    if tap == "request":
        ev += [(c + rng.randrange(500, 1500), "req", "path=events ids=1952542820 m=POST n=6") for c in cues]
    ev.sort(key=lambda e: e[0])
    ev.append((stop + 7000, "end", "outcome=complete"))
    return [f"12-28 11:00:00.000  1  1 I AirTap  : {name} {i} {t} {k} {d}" for i, (t, k, d) in enumerate(ev)]


def self_test():
    def verdict(make, n=3, seed=1, cut=False):
        rng = random.Random(seed)
        texts = ["\n".join(fake(f"rc{i}", "control", rng, drop=rng.choice([None, 11000]))) for i in range(n)]
        texts += ["\n".join(fake(f"rt{i}", "tap", rng, **make(rng))) for i in range(n)]
        if cut:
            texts = ["\n".join(t.split("\n")[:40] + t.split("\n")[41:]) for t in texts]
        rows = parse(texts + texts[:1])  # a dump may repeat a run
        good = [r for r in rows if not r.problem]
        c, t = [r for r in good if r.mode == "control"], [r for r in good if r.mode == "tap"]
        fits, enough = judge(compare(c, t))
        return [r[0] for r in enough], [r[0] for r in fits], len(good)
    none = lambda rng: {"drop": rng.choice([None, 9000, 16000])}
    false_alarms = sum(bool(verdict(none, seed=s)[0]) for s in range(300))
    assert false_alarms <= 9, false_alarms
    assert "request events 1952542820" in verdict(lambda r: {"tap": "request"})[0]
    assert "slowest answer higher than any control" in verdict(lambda r: {"tap": "slow"})[0]
    assert not verdict(lambda r: {"polling": True})[0], "Google Health traffic in every tap run is not a tap"
    assert not verdict(lambda r: {"slow": 3.0})[0], "a slow link in every tap run is not a tap"
    few = verdict(lambda r: {"tap": "request"}, n=1)
    assert not few[0] and "request events 1952542820" in few[1]
    assert verdict(none, cut=True)[2] == 0, "a run with missing lines is left out"
    print(f"ok; {false_alarms} false alarms in 300 made-up comparisons without a tap signal")


if __name__ == "__main__":
    args = sys.argv[1:]
    if args == ["--self-test"]:
        self_test()
        sys.exit(0)
    signal = "tap"
    if args[:1] == ["--signal"]:
        signal, args = args[1], args[2:]
    if not args:
        sys.exit(__doc__)

    def read(path):
        raw = open(path, "rb").read()
        return raw.decode("utf-16" if raw[:2] in (b"\xff\xfe", b"\xfe\xff") else "utf-8", "replace")

    sys.exit(report(parse(read(p) for p in args), signal))
