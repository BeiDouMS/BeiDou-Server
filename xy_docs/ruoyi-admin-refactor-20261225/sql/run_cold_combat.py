"""Run the isolated 083 joint test from a prebuilt Windows Maven project. Python 3.10+."""
import argparse
import os
import re
import secrets
import shutil
import socket
import stat
import subprocess as sp
import sys
import time
import uuid
import xml.etree.ElementTree as ET
from contextlib import contextmanager
from pathlib import Path


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


SCRATCH = Path(r"D:\Maple083\scratch\_xy_test_temp")


def check_directory(path):
    require(path.is_dir() and not path.lstat().st_file_attributes & stat.FILE_ATTRIBUTE_REPARSE_POINT
            and path.resolve(strict=True) == path, f"Expected a local non-linked test directory: {path}")


@contextmanager
def run_directory():
    """Own one fresh directory per invocation, never an inherited workspace or a sibling."""
    require(os.name == "nt", "Windows D: test storage required")
    for directory in (SCRATCH.parent.parent, SCRATCH.parent, SCRATCH):
        directory.mkdir(exist_ok=True)
        check_directory(directory)
    parent = SCRATCH
    managed = "MAPLE083_TEST_ROOT" in os.environ
    if managed:
        parent = Path(os.environ["MAPLE083_TEST_ROOT"])
        require(parent.parent == SCRATCH and re.fullmatch("[a-f0-9]{32}", parent.name),
                "Invalid MAPLE083_TEST_ROOT")
        check_directory(parent)
    root = parent / uuid.uuid4().hex
    root.mkdir()
    check_directory(root)
    identity = root.stat()
    children = []
    try:
        yield root, children
    finally:
        if any(proc.poll() is None for proc in children):
            print(f"Active child process, retained {root}", file=sys.stderr)
            if managed:
                check_directory(parent)
                try:
                    (parent / ".maple083-retain").touch(exist_ok=False)
                except FileExistsError:
                    pass  # A concurrent test in the same outer workspace already requested retention.
        else:
            check_directory(parent)
            check_directory(root)
            require(os.path.samestat(identity, root.stat()), "Test directory was replaced")
            shutil.rmtree(root)


@contextmanager
def scratch(home):
    """Create a fresh MySQL instance. No caller-supplied DB endpoint or existing data directory."""
    home = home.resolve(strict=True)
    mysql, mysqld = [home / "bin" / f"{command}.exe" for command in ("mysql", "mysqld")]
    require(mysql.is_file() and mysqld.is_file(), "Expected a MySQL 8 installation")
    with run_directory() as (root, children):
        data = root / "data"
        require(not data.exists(), "Unexpected temporary path")
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        require(port > 1023 and port not in (3306, 33060), "Retry with a fresh ephemeral port")
        params = [str(mysqld), "--no-defaults", f"--basedir={home}", f"--datadir={data}", f"--tmpdir={root}", "--console",
                  "--secure-file-priv=NULL", "--mysqlx=OFF", "--bind-address=127.0.0.1", f"--port={port}",
                  "--innodb-buffer-pool-size=64M", "--skip-log-bin", "--no-monitor"]
        cli = [str(mysql), "--no-defaults", "--protocol=TCP", "--host=127.0.0.1",
               f"--port={port}", "--user=root", "--connect-timeout=3", "--batch", "--skip-column-names"]
        base = {k: v for k, v in os.environ.items() if "MYSQL" not in k.upper() and not k.upper().startswith("BD_")}
        base.update(TEMP=str(root), TMP=str(root), TMPDIR=str(root))
        base.setdefault("MAPLE083_TEST_ROOT", str(root))
        init = sp.run([*params, "--initialize"], capture_output=True, env=base, timeout=150)
        token = re.search(rb"generated for root@localhost: ([^\r\n]+)", init.stdout + init.stderr)
        require(init.returncode == 0 and token, "Isolated MySQL initialization failed")
        db = sp.Popen(params, env=base, stdout=sp.DEVNULL, stderr=sp.DEVNULL, creationflags=sp.CREATE_NO_WINDOW)
        children.append(db)
        verified = False
        password = secrets.token_hex(28) + "Pc!2"

        def query(statement, initial=False):
            require(db.poll() is None, "Temporary database exited")
            args = [*cli, "--connect-expired-password"] if initial else cli
            env = dict(base, MYSQL_TEST_LOGIN_FILE=str(root / "no-login.cnf"), MYSQL_PWD=token[1].decode() if initial else password)
            return sp.run(args, env=env, input=statement.encode(), capture_output=True, timeout=20)

        try:
            for _ in range(100):
                require(db.poll() is None, "MySQL could not start")
                with socket.socket() as probe:
                    probe.settimeout(.5)
                    if probe.connect_ex(("127.0.0.1", port)) == 0:
                        break
                time.sleep(.4)
            listeners = sp.check_output(["netstat.exe", "-ano"]).decode(errors="ignore")
            require(re.search(rf"127\.0\.0\.1:{port}\s+\S+\s+LISTENING\s+{db.pid}\s", listeners),
                    "Database listener is not owned by this test")
            changed = query(f"ALTER USER USER() IDENTIFIED BY '{password}';\n", initial=True)
            require(changed.returncode == 0, "Temporary MySQL initialization failed")
            location = query("SELECT @@datadir;\n")
            require(location.returncode == 0 and
                    Path(location.stdout.decode().strip().replace("\\\\", "\\")).resolve() == data,
                    "Unexpected database directory")
            verified = True
            yield dict(base, BD_SCRATCH_MYSQL_PORT=str(port), BD_SCRATCH_MYSQL_PASSWORD=password,
                       BD_SCRATCH_MYSQL_DATADIR=str(data),
                       MAVEN_OPTS=f"-Xmx480m -XX:ActiveProcessorCount=3 -Djava.io.tmpdir={root}"), children
        finally:
            if db.poll() is None:
                try:
                    if verified:
                        query("SHUTDOWN;\n")
                    db.wait(25 if verified else 1)
                except (sp.TimeoutExpired, OSError):
                    db.terminate()
                    db.wait(20)


def server_budget(available, local):
    # Leave part of the host to the independent load process. This is a JVM sizing hint, not CPU affinity.
    cpus = max(1, available or 1)
    reserve = min(6, max(1, cpus // 4)) if local else 0
    return max(1, min(18, cpus - reserve))


def run_surefire(cmd, module, env, children, budget):
    # Surefire exposes reportNameSuffix, but reportsDirectory is only configurable in the POM.
    suffix = Path(env["TEMP"]).name
    require(re.fullmatch("[a-f0-9]{32}", suffix), "Expected a unique run ID")
    reports = module / "target/surefire-reports"
    reports.mkdir(exist_ok=True)
    check_directory(reports)
    identity = reports.stat()
    stem = f"org.gms.server.maps.SplitCombatScratchTest-{suffix}"
    report = reports / f"TEST-{stem}.xml"
    owned = (report, reports / f"{stem}.txt", reports / f"{stem}-output.txt")
    require(not any(os.path.lexists(path) for path in owned), "Surefire report name collision")
    args = [*cmd, f"-Dsurefire.reportNameSuffix={suffix}",
            f"-DargLine=-Xms220m -Xmx1500m -XX:ActiveProcessorCount={budget} "
            f"-Djava.io.tmpdir={env['TEMP']}", "surefire:test"]
    maven = sp.Popen(args, cwd=module, env=env)
    children.append(maven)
    try:
        require(maven.wait() == 0, "SplitCombatScratchTest failed")
        require(report.is_file() and report.resolve() == report, "No fresh Surefire result")
        return ET.parse(report).getroot()
    finally:
        if maven.poll() is not None:
            check_directory(reports)
            require(os.path.samestat(identity, reports.stat()), "Surefire report directory was replaced")
            for path in owned:
                path.unlink(missing_ok=True)


def verify_placement(suite, masks, lend=False):
    """Reject stale compiled fixtures, a missing phase or an unverified handoff."""
    text = "\n".join(node.text or "" for node in suite.iter("system-out"))
    records = re.findall(r"CPU_PLACEMENT phase=(\w+) gameMask=(-?\d+) authMask=(-?\d+) clientMask=(-?\d+) workerPid=(\d+)", text)
    phases = ["LOGIN", "FIELD", "COMBAT", "END"]
    expected = [masks[:3], masks[:3], masks[3:], masks[3:]]
    if lend:
        phases.insert(1, "DRAIN")
        waiting = int(masks[1], 16) & ~int(masks[3], 16)
        expected[1:2] = [[masks[3], format(waiting, "x"), masks[2]], masks[3:]]
        require("CPU_HANDOFF authDrainMs=" in text, "Missing authentication handoff")
    require([r[0] for r in records] == phases, "Missing CPU placement")
    require(len({r[4] for r in records}) == 1 and int(records[0][4]) > 0, "Unexpected authentication PID")
    for row, bits in zip(records, expected):
        require([int(v) % (1 << 64) for v in row[1:4]] == [int(v, 16) for v in bits], "Unexpected CPU mask")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mysql-home", type=Path, required=True)
    parser.add_argument("--project", type=Path, default=Path.cwd(), help="root containing gms-server")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--bundle", type=Path, help="local cold083-client.jar")
    mode.add_argument("--ssh-alias", help="dedicated trusted SSH config alias with GatewayPorts no on test host")
    workload = parser.add_mutually_exclusive_group()
    workload.add_argument("--smoke", action="store_true", help="8 users, 8 rounds, 2 saves before the full run")
    workload.add_argument("--compare", action="store_true", help="local only, 31 rounds, paired startup comparison")
    workload.add_argument("--compare-login", action="store_true",
                          help="local only, real login and field entry, compare in-process and isolated CPU budgets")
    parser.add_argument("--server-cpus", type=int, help="server JVM processor budget (use 10 to repeat the previous budget)")
    parser.add_argument("--precise-dispatch", action="store_true",
                        help="dedicate up to one load-client CPU to 1 ms dispatch slots")
    parser.add_argument("--cpu-masks", nargs=6, metavar=("GAME", "AUTH", "CLIENT", "GAME2", "AUTH2", "CLIENT2"),
                        help="Windows x64 hex affinity masks for login then battle, without 0x")
    parser.add_argument("--io-loops", type=int, nargs=2, metavar=("GAME", "LOAD"),
                        help="local test only, event loop counts for the game and load JVMs")
    parser.add_argument("--decode-loops", type=int, help="local precise profile, ordered decoder threads (1-32)")
    parser.add_argument("--performance-auth", action="store_true",
                        help="opt the dedicated Windows verification JVM into the performance policy")
    parser.add_argument("--performance-processes", action="store_true",
                        help="dedicated Windows test JVMs only, above-normal scheduling without execution throttling")
    parser.add_argument("--lend-after-auth", action="store_true", help="release idle authentication CPUs before field completion")
    workload.add_argument("--trial", action="store_true", help="one short full-login profile, 31 rounds")
    args = parser.parse_args()
    placement = []
    require(not args.performance_processes or args.cpu_masks, "CPU masks required for performance mode")
    require(not args.performance_auth or args.cpu_masks, "Dedicated CPU masks required for authentication scheduling")
    require(not args.lend_after_auth or args.cpu_masks, "CPU masks required for lending")
    if args.cpu_masks:
        require(args.bundle and not args.compare and not args.compare_login, "Use local standalone login runs")
        require(all(re.fullmatch("[0-9a-fA-F]{1,16}", mask) and int(mask, 16) for mask in args.cpu_masks),
                "Expected six nonzero hexadecimal processor masks")
        names = ("gameCpuMask", "loginCpuMask", "clientCpuMask", "battleGameMask", "battleAuthMask", "battleClientMask")
        placement = [f"-Dmaple.{name}={mask}" for name, mask in zip(names, args.cpu_masks)]
        placement.append("-Dmaple.splitPerformance=" + str(args.performance_processes).lower())
        placement.append("-Dmaple.loginPerformance=" + str(args.performance_auth).lower())
        if args.lend_after_auth:
            lend = int(args.cpu_masks[3], 16) ^ int(args.cpu_masks[0], 16)
            require(lend != 0, "Missing CPUs for the game server to borrow")
            placement.append(f"-Dmaple.loginLendMask={lend:x}")
    if args.decode_loops is not None:
        require(args.bundle and args.precise_dispatch and not args.smoke and 1 <= args.decode_loops <= 32,
                "Expected a local precise thousand-player run and 1 to 32 decoders")
        placement.append(f"-Dmaple.decodeLoops={args.decode_loops}")
    if args.io_loops:
        require(args.bundle and all(1 <= v <= 32 for v in args.io_loops), "Expected local loop counts from 1 to 32")
        placement.extend([f"-Dmaple.loops={args.io_loops[0]}", f"-Dmaple.readers={args.io_loops[1]}"])
    available = getattr(os, "process_cpu_count", os.cpu_count)() or 1
    budget = args.server_cpus if args.server_cpus is not None else server_budget(available, bool(args.bundle))
    require(1 <= budget <= available, "server-cpus must fit the available logical processors")
    # The independent verifier has its own bounded CPU workers during the login burst.
    auth_budget = max(1, min(20, available - min(4, max(1, available // 4))))
    if args.cpu_masks:
        auth_budget = min(20, int(args.cpu_masks[1], 16).bit_count())
    require(not args.compare_login or args.bundle is not None, "Login comparison requires a local load client")
    require(os.name == "nt", "This launcher checks process ownership on Windows")
    mvn = shutil.which("mvn.cmd")
    require(mvn, "Maven is missing")
    module = args.project.resolve(strict=True) / "gms-server"
    require((module / "target/test-classes/org/gms/server/maps/SplitCombatScratchTest.class").exists(),
            "Compile test classes first")
    if args.bundle:
        jar = str(args.bundle.resolve(strict=True))
        require(not re.search(r'[%!&|<>\r\n^"]', jar), "Use a simple local bundle path")
        client = "-Dmaple.clientBundle=" + jar
    else:
        require(not args.compare and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,60}", args.ssh_alias),
                "Expected a trusted SSH alias for an authenticated run")
        client = "-Dmaple.clientSsh=" + args.ssh_alias
    active, rounds, passes, slow = (8, 8, 2, 0) if args.smoke else (
        (1000, 31, 3, 5) if args.trial or args.compare or args.compare_login else (1000, 1861, 31, 5))
    profiles = [(skip, False, auth_budget) for skip in ([True, False] if args.compare else [False])]
    if args.compare_login:
        # Compare the same worker count first, then measure the extra CPU budget separately.
        # Each pass starts a fresh test JVM and scratch database, keeping all authentication work.
        shared = max(1, min(16, auth_budget, budget - (2 if budget >= 12 else 1)))
        profiles = [(False, True, shared), (False, False, shared)]
        if auth_budget != shared:
            profiles.append((False, False, auth_budget))
    for skip, local_auth, cpus in profiles:
        print(f"CPU_BUDGET available={available} server={budget} authCPUs={cpus} "
              f"localAuth={str(local_auth).lower()}", flush=True)
        cmd = [mvn, "-B", "-ntp", "-o", "-Dtest=SplitCombatScratchTest", "-DreuseForks=false",
               "-Dmaple.split=true", "-Dmaple.diagnose=true", client,
               f"-Dmaple.loginWorkerCpus={cpus}", "-Dmaple.loginInProcess=" + str(local_auth).lower(),
               "-Dmaple.preciseDispatch=" + str(args.precise_dispatch).lower(),
               "-Dmaple.skipPreparation=" + str(skip).lower(), "-Dmaple.login=" + str(not args.compare).lower(),
               f"-Dmaple.active={active}", f"-Dmaple.rounds={rounds}", f"-Dmaple.passes={passes}",
               f"-Dmaple.slow={slow}", *placement]
        if args.compare_login:
            cmd.append(f"-Dmaple.loginVerificationThreads={cpus}")
        with scratch(args.mysql_home) as (env, children):
            suite = run_surefire(cmd, module, env, children, budget)
            props = {node.get("name"): node.get("value") for node in suite.findall("./properties/property")}
            for option in cmd:
                if option in placement or option.startswith(("-Dmaple.active=", "-Dmaple.rounds=", "-Dmaple.passes=", "-Dmaple.login=",
                                      "-Dmaple.skipPreparation=", "-Dmaple.slow=", "-Dmaple.preciseDispatch=",
                                      "-Dmaple.loginWorkerCpus=", "-Dmaple.loginInProcess=", "-Dmaple.loginVerificationThreads=")):
                    key, value = option[2:].split("=", 1)
                    require(props.get(key) == value, f"Unexpected test configuration for {key}")
            if args.decode_loops is not None:
                output = "\n".join(node.text or "" for node in suite.iter("system-out"))
                decoders = re.findall(r"LOAD_READY [^\n]*?decodeThreads=(\d+)", output)
                require(decoders == [str(args.decode_loops)], "Unexpected load-client decoder count")
                done = re.findall(r"DECODE_DONE decodeBlocks=(\d+) decodedBlocks=(\d+) decodePending=(\d+) decodePeak=(\d+)", output)
                require(len(done) == 1 and done[0][0] == done[0][1] and int(done[0][0]) > 0
                        and done[0][2] == "0" and 0 < int(done[0][3]) <= 4, "Incomplete decoder drain")
            if args.io_loops:
                output = "\n".join(node.text or "" for node in suite.iter("system-out"))
                game = re.findall(r"SPLIT_IO workers=(\d+)", output)
                load = re.findall(r"LOAD_READY [^\n]*?readerThreads=(\d+)", output)
                require(game == [str(args.io_loops[0])] and load == [str(args.io_loops[1])],
                        "Unexpected I/O loop counts")
            if args.cpu_masks:
                policy = "CPU_POLICY gameAboveNormal=1 clientAboveNormal=1 executionThrottle=0"
                actual = any(policy in (node.text or "") for node in suite.iter("system-out"))
                require(actual == args.performance_processes, "Unexpected CPU performance mode")
                verify_placement(suite, args.cpu_masks, args.lend_after_auth)
            require(suite.get("tests") == "1" and all(suite.get(k) == "0" for k in ("failures", "errors", "skipped")),
                    "Missing successful joint test")


if __name__ == "__main__":
    main()
