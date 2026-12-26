"""Check the saved fixture by default. Only --execute may create a database."""
from pathlib import Path
import argparse
import json
import os
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent


def checked_directory(path):
    if path is None or not path.is_dir() or path.is_symlink() or path.is_junction():
        raise ValueError("Expected a non-linked directory")
    return path.resolve(strict=True)


def execute(args):
    if sys.platform != 'win32' or sys.version_info < (3, 12):
        raise RuntimeError("Live simulation needs Windows and Python 3.12+")
    if not args.mysql_home or not args.classpath_file:
        raise ValueError("--execute requires --mysql-home and --classpath-file")
    module = args.module or next((p / 'gms-server' for p in HERE.parents
                                  if (p / 'gms-server/src/main/java/org/gms').is_dir()), None)
    module = checked_directory(module)
    mysql = checked_directory(args.mysql_home)
    classes = checked_directory(args.classes or module / 'target/classes')
    scratch = checked_directory(args.scratch_parent or Path(tempfile.gettempdir()))
    for required in [module/'src/main/java/org/gms/server/TradePersistence.java',
                     classes/'org/gms/client/Character.class', mysql/'bin/mysqld.exe']:
        if not required.is_file():
            raise FileNotFoundError(required.name)
    javac = shutil.which("javac.exe")
    if not javac or not Path(javac).with_name("java.exe").is_file():
        raise RuntimeError("Use JDK 21 on PATH")
    raw = args.classpath_file.read_text(encoding="utf-8-sig").strip()
    if any(c in raw for c in ['"', '\n', '\r']):
        raise ValueError("Expected one Maven classpath line")
    jars = []
    for value in raw.split(os.pathsep):
        dep = Path(value).resolve(strict=True)
        if not dep.is_file() or dep.suffix.lower() != '.jar' or ';' in str(dep):
            raise ValueError("Classpath may contain only trusted dependency JARs")
        if not dep.name.lower().startswith('logback-'):
            jars.append(dep.as_posix())
    for fragment in ('/lombok-', '/mysql-connector-j-', '/spring-jdbc-', '/mybatis-'):
        if not any(fragment in name.lower() for name in jars):
            raise ValueError('Missing dependency family ' + fragment)
    work = Path(tempfile.mkdtemp(prefix='s9-trade-power-', dir=scratch)).resolve()
    if work.parent != scratch or work.is_symlink() or work.is_junction() or ';' in str(work):
        raise RuntimeError("Unsafe scratch location")
    if work.is_relative_to(mysql) or work.is_relative_to(classes) or work.is_relative_to(module / 'src'):
        raise RuntimeError("Scratch directory overlaps an input directory")
    for name in ['worker.py', 'lab.py', 'report.py', 'verify.py', 'Power.java', 'Pipe.java',
                 'ItemInformationProvider.java', 'setup.txt', 'original.sha256']:
        shutil.copyfile(HERE / name, work / name)
    config = dict(src=str(module / 'src'), classes=str(classes), mysql=str(mysql),
                  jars=jars, jdk=str(Path(javac).parent), work=str(work))
    (work / 'local.json').write_text(json.dumps(config), encoding='utf-8')
    env = os.environ.copy()
    for key in ('TMP', 'TEMP', 'TMPDIR'):
        env[key] = str(work)
    print('Private run directory', work, flush=True)
    subprocess.run([sys.executable, '-I', '-B', '-c',
                    "import sys,runpy;sys.path.insert(0,'.');runpy.run_path('worker.py',run_name='__main__')"],
                   cwd=work, env=env, check=True)


def main():
    if not __debug__:
        raise RuntimeError("Do not disable assertions")
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--execute', action='store_true')
    p.add_argument('--module', type=Path)
    p.add_argument('--classes', type=Path)
    p.add_argument('--mysql-home', type=Path)
    p.add_argument('--classpath-file', type=Path)
    p.add_argument('--scratch-parent', type=Path)
    args = p.parse_args()
    if args.execute:
        execute(args)
    else:
        from verify import offline
        offline(HERE)


if __name__ == '__main__':
    main()
