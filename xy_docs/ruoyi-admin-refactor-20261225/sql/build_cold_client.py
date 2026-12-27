"""Build the isolated 083 load client from compiled Maven outputs (Python 3.10+)."""
import argparse
import hashlib
import io
import re
import zipfile
from pathlib import Path

# Explicit allowlist. No application configuration, database drivers, login server or asset trees.
PRODUCTION = """
client.Skill client.Stat net.encryption.ClientCyphers net.encryption.InitializationVector
net.encryption.MapleAESOFB net.encryption.MapleCustomEncryption net.opcodes.Opcode
net.opcodes.RecvOpcode net.opcodes.SendOpcode net.packet.ByteBufOutPacket net.packet.OutPacket
net.packet.Packet server.life.AbstractLoadedLife server.life.Monster server.maps.AbstractAnimatedMapObject
server.maps.AbstractMapObject server.maps.AnimatedMapObject server.maps.MapObject
""".split()
CLIENT = """
Encrypted083Peer EncryptedLoadClient EncryptedLoadClient$Receiver EncryptedSkillScene LoadDispatch BroadcastTiming
LoadDecode LoadDecode$Reader
MapleMapSustainedCombatTest$Metrics ScratchLoginPeer ScratchLoginPeer$Field SplitTiming SplitPulse
""".split()
NETTY = ["netty-buffer", "netty-codec", "netty-common", "netty-transport", "netty-resolver"]
TEST = ["slf4j-api", "junit-jupiter-api", "junit-platform-commons", "apiguardian-api", "opentest4j"]


def manifest(files):
    header = "Class-Path: " + " ".join(files)
    lines = ["Manifest-Version: 1.0", "Main-Class: org.gms.server.maps.EncryptedLoadClient"]
    while header:
        lines.append(header[:68])
        header = " " + header[68:] if len(header) > 68 else ""
    return ("\r\n".join(lines) + "\r\n\r\n").encode("ascii")


def library(name, paths):
    matches = [p for p in paths if re.fullmatch(re.escape(name) + r"-[0-9][A-Za-z0-9_.-]*\.jar", p.name)]
    if len(matches) != 1:
        raise ValueError(f"Expected one {name} on the Maven test classpath")
    return matches[0]


def write_zip(entries):
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as dest:
        for name, value in entries.items():
            info = zipfile.ZipInfo(name)
            info.external_attr = 0o100644 << 16
            dest.writestr(info, value, compress_type=zipfile.ZIP_DEFLATED)
    return data.getvalue()


def build(target, output):
    import xml.etree.ElementTree as ET
    import os
    report = target / "surefire-reports" / "TEST-org.gms.server.maps.SplitLoadProcessTest.xml"
    if not report.is_file():
        raise ValueError("Run SplitLoadProcessTest first to generate a Maven test classpath")
    suite = ET.parse(report).getroot()
    properties = suite.findall(".//property[@name='java.class.path']")
    if any(int(suite.get(key, "0")) for key in ("failures", "errors", "skipped")) or not int(suite.get("tests", "0")):
        raise ValueError("SplitLoadProcessTest did not pass")
    if len(properties) != 1 or not properties[0].get("value"):
        raise ValueError("Missing or ambiguous Maven test classpath")
    classpath = properties[0].get("value")
    paths = [Path(item) for item in classpath.split(os.pathsep) if item.endswith(".jar")]
    libs = {}
    for name in NETTY + TEST:
        file = library(name, paths)
        libs["lib/" + file.name] = file.read_bytes()
    classes = {"META-INF/MANIFEST.MF": manifest(libs)}
    for directory, prefix, names in [("classes", "", PRODUCTION), ("test-classes", "server.maps.", CLIENT)]:
        for name in names:
            path = ("org.gms." + prefix + name).replace(".", "/") + ".class"
            classes[path] = (target / directory / path).read_bytes()
    files = {"cold083-client.jar": write_zip(classes), **libs}
    files["README.txt"] = ("Java 21. Extract into the test user's SSH working directory. Keep lib/ alongside the jar.\n"
                           "Only use with the matching SplitCombatScratchTest and a dedicated trusted SSH alias.\n"
                           "Loopback forwarding only. Require GatewayPorts no. No server configuration is needed here.\n"
                           "The parent supplies transient test accounts by stdin. Do not launch standalone.\n").encode()
    files["SHA256SUMS"] = "".join(f"{hashlib.sha256(data).hexdigest()}  {name}\n"
                                   for name, data in files.items()).encode()
    output.mkdir(parents=True, exist_ok=True)
    for name, data in {**files, "cold083-client.zip": write_zip(files)}.items():
        dest = output / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
    print(hashlib.sha256((output / "cold083-client.zip").read_bytes()).hexdigest(), "cold083-client.zip")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("target", type=Path, help="gms-server/target after Maven tests")
    parser.add_argument("output", type=Path, help="dedicated output directory")
    args = parser.parse_args()
    build(args.target.resolve(), args.output.resolve())
