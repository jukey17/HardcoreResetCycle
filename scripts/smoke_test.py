#!/usr/bin/env python3
"""Checks the built plugin on real Paper servers: a run ends, and the next start has a new world.

    EULA=true scripts/smoke_test.py [--jar JAR] [PAPER_VERSION ...]

Build the jar first. Without versions, all supported ones run at the same time. Everything is written below
build/smoke/: the downloads, which are kept, and a new directory with the logs for every server.
Runs on macOS and Linux.
"""
import argparse
import fcntl
import hashlib
import json
import os
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

VERSIONS = ["26.1.2", "26.3", "26.4.1"]
ROOT = Path(__file__).resolve().parent.parent
SMOKE = ROOT / "build" / "smoke"
API = "https://fill.papermc.io/v3/projects/paper/versions/{}/builds/latest"
# For one line of the log. The first start also downloads and patches the game.
TIMEOUT = 180

# Replaced in the config.yml of the jar.
CONFIG = {
    "countdown-seconds: 10\n": "countdown-seconds: 1\n",
    "new-world-commands: []\n": "new-world-commands:\n  - say new-world-command\n",
}
# A flat world, so that the server starts quickly. The empty seed gives every world a new one.
PROPERTIES = """\
hardcore=true
server-ip=127.0.0.1
server-port={port}
level-seed=
level-type=minecraft\\:flat
generator-settings={{"biome"\\:"minecraft\\:plains","layers"\\:[{{"block"\\:"minecraft\\:bedrock","height"\\:1}},{{"block"\\:"minecraft\\:grass_block","height"\\:1}}]}}
generate-structures=false
view-distance=2
simulation-distance=2
"""


class Failure(Exception):
    pass


def check(condition, message):
    if not condition:
        raise Failure(message)


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "paper-plugin-smoke-test"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def paper(version):
    """The jar of the latest build, downloaded and unpacked unless it is there already."""
    build = json.loads(fetch(API.format(version)))
    download = build["downloads"]["server:default"]
    sha256 = download["checksums"]["sha256"]
    jar = SMOKE / "paper" / version / download["name"]
    jar.parent.mkdir(parents=True, exist_ok=True)
    # Another smoke test may use the same files. Once they are complete, the servers only read them.
    with open(jar.parent / "lock", "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if not jar.exists() or hashlib.sha256(jar.read_bytes()).hexdigest() != sha256:
            data = fetch(download["url"])
            check(hashlib.sha256(data).hexdigest() == sha256, "wrong checksum: " + download["url"])
            jar.write_bytes(data)
        subprocess.run(["java", "-Dpaperclip.patchonly=true", "-DbundlerRepoDir=" + str(jar.parent), "-jar", str(jar)],
                       cwd=jar.parent, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, check=True, timeout=TIMEOUT)
    return jar


def config(plugin):
    with zipfile.ZipFile(plugin) as jar:
        text = jar.read("config.yml").decode()
    for old, new in CONFIG.items():
        check(text.count(old) == 1, "config.yml has changed; it needs one line: " + old.strip())
        text = text.replace(old, new)
    return text


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


class Server:
    """One start of the server. Leaving the with block never leaves a process behind."""

    lock = threading.Lock()
    running = set()
    stopping = False

    @classmethod
    def kill_all(cls):
        """Ends the running servers and prevents new ones, so that the threads of the tests finish."""
        with cls.lock:
            cls.stopping = True
            for process in cls.running:
                process.kill()

    def __init__(self, jar, directory, name):
        self.lines = []
        self.ended = False
        self.changed = threading.Condition()
        self.log = directory / (name + ".log")
        with Server.lock:
            check(not Server.stopping, "interrupted")
            self.process = subprocess.Popen(
                ["java", "-Xmx1G", "-Dcom.mojang.eula.agree=true", "-DbundlerRepoDir=" + str(jar.parent),
                 "-Dterminal.jline=false", "-Dterminal.ansi=false", "-jar", str(jar), "--nogui"],
                cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                encoding="utf-8", errors="replace")
            Server.running.add(self.process)
        self.reader = threading.Thread(target=self._read, daemon=True)
        self.reader.start()

    def _read(self):
        try:
            with open(self.log, "w", encoding="utf-8") as log:
                for line in self.process.stdout:
                    log.write(line)
                    log.flush()
                    with self.changed:
                        self.lines.append(line.rstrip("\n"))
                        self.changed.notify_all()
        finally:
            with self.changed:
                self.ended = True
                self.changed.notify_all()

    def __enter__(self):
        return self

    def __exit__(self, *_):
        if self.process.poll() is None:
            self.process.kill()
        self.process.wait()
        self.reader.join()
        with Server.lock:
            Server.running.discard(self.process)

    def find(self, text):
        return next((line for line in self.lines if text in line), None)

    def errors(self):
        return [line for line in self.lines if "ERROR]" in line and "HardcoreResetCycle" in line]

    def wait(self, text):
        with self.changed:
            self.changed.wait_for(lambda: self.find(text) or self.errors() or self.ended, TIMEOUT)
            line = self.find(text)
            errors = self.errors()
            ended = self.ended
        check(not errors, "{}: {}".format(self.log, errors))
        check(line, "{}: {} without the line: {}".format(self.log, "stopped" if ended else "timed out", text))
        return line

    def send(self, command):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def wait_stopped(self, commands):
        """Waits for the end and checks how often new-world-commands ran."""
        with self.changed:
            check(self.changed.wait_for(lambda: self.ended, TIMEOUT), "{}: does not stop".format(self.log))
        code = self.process.wait(TIMEOUT)
        check(code == 0, "{}: exit code {}".format(self.log, code))
        check(not self.errors(), "{}: {}".format(self.log, self.errors()))
        count = sum("new-world-command" in line for line in self.lines)
        check(count == commands, "{}: new-world-commands ran {} times instead of {}".format(self.log, count, commands))


def run_file(world):
    lines = (world / "hardcore_reset_cycle" / "run").read_text().splitlines()
    return dict(line.split("=", 1) for line in lines if "=" in line)


def scenario(jar, plugin, directory):
    world = directory / "world"
    data = directory / "plugins" / "HardcoreResetCycle"
    data.mkdir(parents=True)
    (directory / "plugins" / plugin.name).write_bytes(plugin.read_bytes())
    (data / "config.yml").write_text(config(plugin))
    (directory / "server.properties").write_text(PROPERTIES.format(port=free_port()))

    # The first run starts, and only the confirmed command ends it.
    with Server(jar, directory, "1-first-run") as server:
        first = server.wait("run 1 starts, seed ")
        server.wait("Done (")
        server.wait("new-world-command")
        server.send("hardcore")
        server.wait("Run 1: 0 participants, 0 dead (nobody), End entered: no, reset under way: no")
        server.send("hardcore reset")
        server.wait("This ends run 1 for everyone")
        check("decided" not in run_file(world), "the run ended without a confirmation")
        # One file for the new world, and one that must stay behind with the old one.
        (world / "datapacks").mkdir(exist_ok=True)
        (world / "datapacks" / "kept.txt").write_text("kept")
        (world / "left-behind.txt").write_text("left behind")
        server.send("hardcore reset confirm")
        server.wait("run 1 is over; the world is replaced when the server starts again")
        server.wait_stopped(commands=1)
    old = run_file(world)
    check(old.get("requested") == "true", "the run is not marked as requested")
    check((data / "reset-request.properties").exists(), "there is no reset request")

    # The next start archives the world and begins the second run in a new one.
    with Server(jar, directory, "2-second-run") as server:
        second = server.wait("run 2 starts, seed ")
        server.wait("Done (")
        server.wait("new-world-command")
        server.send("stop")
        server.wait_stopped(commands=1)
    check(first.split("seed ")[1] != second.split("seed ")[1], "the new world has the old seed")
    new = run_file(world)
    check(new["run_id"] != old["run_id"] and new["number"] == "2", "the new world has the old run")
    check("decided" not in new and "requested" not in new, "the new run is over already")
    check(not (data / "reset-request.properties").exists(), "the reset request is still there")
    kept = world / "datapacks" / "kept.txt"
    check(kept.exists() and kept.read_text() == "kept", "datapacks were not carried over")
    check(not (world / "left-behind.txt").exists(), "the new world has a file of the old one")
    archives = list((directory / "hardcore-archives").iterdir())
    check(len(archives) == 1 and archives[0].name.startswith("run-0001-"), "unexpected archives: {}".format(archives))
    check(run_file(archives[0])["run_id"] == old["run_id"], "the archive has another run")
    check((archives[0] / "left-behind.txt").exists(), "the archive is incomplete")

    # An ordinary restart keeps the run and its world.
    with Server(jar, directory, "3-restart") as server:
        server.wait("Done (")
        server.send("hardcore")
        server.wait("Run 2: 0 participants, 0 dead (nobody), End entered: no, reset under way: no")
        server.send("stop")
        server.wait_stopped(commands=0)
    check(run_file(world)["run_id"] == new["run_id"], "an ordinary restart changed the run")
    check(len(list((directory / "hardcore-archives").iterdir())) == 1, "an ordinary restart archived the world")


def test(version, plugin):
    start = time.monotonic()
    directory = None
    try:
        jar = paper(version)
        (SMOKE / "runs").mkdir(parents=True, exist_ok=True)
        directory = Path(tempfile.mkdtemp(prefix=time.strftime("%Y%m%d-%H%M%S-") + version + "-", dir=SMOKE / "runs"))
        scenario(jar, plugin, directory)
        result = "PASS"
    except Exception as e:  # One server must not hide the results of the others.
        result = "FAIL {}: {}".format(type(e).__name__, e)
    print("{} {} ({:.0f} s) {}".format(version, result, time.monotonic() - start, directory or ""), flush=True)
    return result == "PASS"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("versions", nargs="*", default=VERSIONS, metavar="PAPER_VERSION")
    parser.add_argument("--jar", type=Path, help="the plugin; by default the jar in build/libs/")
    args = parser.parse_args()
    if os.environ.get("EULA") != "true":
        sys.exit("Set EULA=true if you agree to the Minecraft EULA: https://aka.ms/MinecraftEULA")
    if args.jar is None:
        properties = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text().splitlines() if "=" in line)
        args.jar = ROOT / "build" / "libs" / "HardcoreResetCycle-{}.jar".format(properties["version"])
    if not args.jar.is_file():
        sys.exit("{} is missing; run ./gradlew build".format(args.jar))
    versions = list(dict.fromkeys(args.versions))
    signal.signal(signal.SIGTERM, signal.default_int_handler)
    with ThreadPoolExecutor(len(versions)) as pool:
        try:
            passed = list(pool.map(lambda v: test(v, args.jar), versions))
        except KeyboardInterrupt:
            Server.kill_all()
            sys.exit("interrupted")
    sys.exit(0 if all(passed) else 1)


if __name__ == "__main__":
    main()
