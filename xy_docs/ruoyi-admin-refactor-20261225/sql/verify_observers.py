"""Check the 1,861-round 083 profile, including complete JVM CPU sampling, using CSV only."""
import csv
import math
import statistics
import sys
from pathlib import Path


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def verify_placement(result, records):
    """Check readbacks from the same three local JVMs, including the idle-worker handoff."""
    phases = ["LOGIN", "FIELD", "COMBAT", "END"]
    if "authDrainMs" in result:
        require(0 < float(result["authDrainMs"]) < math.inf, "authentication drain time")
        phases.insert(1, "DRAIN")
    require([r["phase"] for r in records] == phases, "CPU phases")
    pids = {int(result[k]) for k in ("server", "client", "authPid")}
    require(len(pids) == 3 and min(pids) > 0 and result["localAuth"] == "false", "separate JVMs")
    require(int(result["authStarts"]) == 1 and int(result["authReplies"]) == int(result["approved"]),
            "authentication process continuity")
    require(0 < float(result["workerReadyMs"]) < math.inf, "worker startup sample")
    plans = []
    for row in records:
        require(row["workerPid"] == result["authPid"], "worker changed")
        selection = [int(row[k]) for k in ("gameMask", "authMask", "clientMask")]
        require(all(-(1 << 63) <= mask < 1 << 63 and mask for mask in selection), "CPU mask width")
        game, auth, client = [mask % (1 << 64) for mask in selection]
        require(not ((game & auth) | (game & client) | (auth & client)), "overlapping CPU masks")
        plans.append((game, auth, client))
    first, battle, last = plans[0], plans[-2], plans[-1]
    require(battle == last, "unexpected placement change")
    if "authDrainMs" in result:
        require(plans[1] == (battle[0], first[1] & ~battle[0], first[2]), "early CPU handoff")
        require(first[0] != battle[0] and plans[2] == battle, "field CPU handoff")
    else:
        require(plans[1] == first, "login CPU handoff")
    require((first[0] | first[1] | first[2]) == (battle[0] | battle[1] | battle[2]), "CPU set changed")
    require(not ((first[0] & ~battle[0]) | (first[2] & ~battle[2])), "invalid handoff")
    require(0 < int(result["peakWorkers"]) <= int(result["limit"]) <= first[1].bit_count(),
            "worker allocation")


def verify(prefix, *, require_placement=False):
    """prefix is the path before -result.csv, -broadcast.csv, etc."""
    def rows(kind):
        with Path(f"{prefix}-{kind}.csv").open(encoding="utf-8-sig", newline="") as source:
            return list(csv.DictReader(source))

    def ordered(kind, key, count):
        items = rows(kind)
        require([int(r[key]) for r in items] == list(range(1, count + 1)), f"{kind} {key}")
        return items

    result, = rows("result")
    if require_placement or "workerReadyMs" in result or Path(f"{prefix}-placement.csv").exists():
        verify_placement(result, rows("placement"))
    players, rounds = 1000, 1861
    casts = players * rounds
    broadcasts = casts * (players - 1)
    require(result["outcome"] == "pass" and result["precise"] == "true", "run failed or unexpected profile")
    require(int(result["client"]) != int(result["server"]), "same process")
    require(1_800_000 <= float(result["battleMs"]) < math.inf, "invalid or short battle")
    for name in ("plannedRemainingMs", "remainingMs"):
        require(0 <= float(result[name]) < math.inf, f"save deadline {name}")
    for key in ("participants", "requests", "approved", "guarded", "completed", "cpuSamples",
                "selected", "entered", "fieldLoaded", "fieldPlayers", "fieldSetField",
                "fieldBarriers", "players", "broadcastObservers"):
        require(int(result[key]) == players, key)
    expected = {
        "observers": 1, "quota": 16, "refillNs": 500000,
        "rounds": rounds, "rateDivisor": 1, "sent": casts, "casts": casts,
        "hpReplySamples": casts, "sendLagSamples": casts, "frames": broadcasts + 4 * casts,
        "broadcastSamples": broadcasts, "broadcasts": broadcasts, "fieldMap": 100000000,
        "fieldUniqueSpawns": players * (players - 1), "fieldSpawnFrames": players * (players - 1),
        "timedOut": 0, "rejected": 0, "cancelled": 0, "failed": 0, "slow": 5, "slowClosed": 5,
        "full": 4000, "delta": 27000, "total": 31000, "overlap": 31000, "savesDuringBattle": 31000,
    }
    for key, value in expected.items():
        require(int(result[key]) == value, key)
    saves = ordered("rounds", "round", 31)
    require(all(s["run"] == result["run"] for s in saves), "mixed save runs")
    for save in saves:
        start, end, duration = (float(save[k]) for k in ("firstStartMs", "lastEndMs", "durationMs"))
        require(0 <= start <= end < math.inf and abs(end - start - duration) <= 0.002, "save duration")
    completed = float(result["completedMs"])
    require(max(float(s["lastEndMs"]) for s in saves) == completed, "last save")
    require(abs(completed + float(result["plannedRemainingMs"]) - rounds * 1000) <= 0.002,
            "planned save deadline")
    count = math.ceil(rounds / 30)
    slices = ordered("slices", "bucket", count)
    windows = ordered("broadcast", "bucket", count)
    observers = ordered("receivers", "id", players)
    for i, (combat, window) in enumerate(zip(slices, windows)):
        commands = min(30, rounds - 30 * i) * players
        planned = float(combat["planned99"])
        require(0 <= float(combat["lag99"]) <= planned < math.inf and 0 <= float(combat["reply99"]) <= planned,
                f"planned reply P99 in window {i + 1}")
        require(int(combat["samples"]) == commands, f"casts in window {i + 1}")
        require(int(window["samples"]) == commands * (players - 1), f"broadcasts in window {i + 1}")
    for row in observers:
        require(int(row["samples"]) == (players - 1) * rounds, f"observer {row['id']}")

    summary = {field: result["broadcast" + field[0].upper() + field[1:]]
               for field in ("samples", "over100", "over200", "p50ms", "p95ms", "p99ms",
                             "maxMs", "planned99ms", "plannedMaxMs")}
    for kind, records in (("combined", [summary]), ("observer", observers), ("window", windows)):
        for i, row in enumerate(records, 1):
            actual = [float(row[k]) for k in ("p50ms", "p95ms", "p99ms", "maxMs")]
            require(0 <= actual[0] <= actual[1] <= actual[2] <= actual[3] < math.inf, f"{kind} {i} P99")
            require(actual[2] <= float(row["planned99ms"]) <= float(row["plannedMaxMs"]) < math.inf,
                    f"{kind} {i} planned P99")
            require(actual[3] <= float(row["plannedMaxMs"]), f"{kind} {i} maximum")
            require(0 <= int(row["over200"]) <= int(row["over100"]) <= int(row["samples"]),
                    f"{kind} {i} thresholds")
            # Nearest rank and exact threshold counts. The reported P99 is rounded to 3 decimals.
            for threshold in (100, 200):
                over = int(row[f"over{threshold}"]) > int(row["samples"]) // 100
                require(actual[2] == threshold or (actual[2] > threshold) == over,
                        f"{kind} {i} inconsistent P99 at {threshold} ms")
        for key in ("samples", "over100", "over200"):
            total = int(result["broadcast" + key.capitalize()])
            require(sum(int(r[key]) for r in records) == total, f"{kind} total {key}")
        for key in ("maxMs", "plannedMaxMs"):
            maximum = float(result["broadcast" + key[0].upper() + key[1:]])
            require(max(float(r[key]) for r in records) == maximum, f"{kind} {key}")

    # Per-observer percentiles here describe the distribution of the 1,000 P99s.
    # The combined P99 comes from merged histograms, never from those percentiles.
    values = [float(r["p99ms"]) for r in observers]
    above = sum(int(r["over100"]) > int(r["samples"]) // 100 for r in observers)
    print(f"{result['revision'][:10]} {players} observers x {(players - 1) * rounds} = {broadcasts} "
          f"broadcasts, {len(saves)} save rounds, combined P99 {result['broadcastP99ms']} ms, "
          f"observer P99 median {statistics.median(values)} ms, max {max(values)} ms, "
          f"above 100 ms {above}")


if __name__ == "__main__":
    strict = "--require-placement" in sys.argv[1:]
    prefixes = [value for value in sys.argv[1:] if value != "--require-placement"]
    require(not strict or prefixes, "Specify a CPU run prefix")
    for path in prefixes or [Path(__file__).with_name("observer")]:
        verify(path, require_placement=strict)
