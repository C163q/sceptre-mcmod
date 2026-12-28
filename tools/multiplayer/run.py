"""Run a private Fabric server and two real Minecraft clients. Python 3.11+."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shlex
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time
import uuid
import zipfile

sys.dont_write_bytecode = True
from latency import JITTER, Network, client_port
from scenarios import exercise
from report import report

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
WORK = ROOT / ".tmp/multiplayer"
JAVA = ["java", "-Xmx2G", "-XX:ActiveProcessorCount=4", "--enable-native-access=ALL-UNNAMED",
        "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED"]
LOOPBACK = "127.0.0.1"


def player_id(name):
    raw = hashlib.md5(f"OfflinePlayer:{name}".encode(), usedforsecurity=False).digest()
    return uuid.UUID(bytes=raw, version=3)


def classpath(profile, metadata):
    jars = []
    for lib in metadata["libraries"]:
        group, name, version, *extra = lib["name"].split(":")
        default = Path(*group.split("."), name, version, "-".join([name, version, *extra]) + ".jar")
        path = lib.get("downloads", {}).get("artifact", {}).get("path", default)
        jar = profile.parents[2] / "libraries" / path
        if jar.is_file():
            jars.append(str(jar))
    if not any(p.endswith("/fabric-loader-0.20.1.jar") for p in jars):
        raise ValueError("Expected a resolved Fabric Loader 0.20.1 profile")
    return os.pathsep.join(jars)


def prepare(run, profile, server, mod, api):
    with zipfile.ZipFile(api) as archive:
        deps = [archive.extract(n, run) for n in archive.namelist()
                if n.startswith(("META-INF/jars/fabric-api-base-", "META-INF/jars/fabric-rendering-v1-"))]
    for jar in (server, profile.with_suffix(".jar")):
        with zipfile.ZipFile(jar) as archive:
            if json.loads(archive.read("version.json"))["id"] != "26.3":
                raise ValueError(f"Expected Minecraft 26.3 in {jar}")
    metadata = json.loads(profile.read_text())
    libs = classpath(profile, metadata)
    client_cp = str(profile.with_suffix(".jar")) + os.pathsep + libs
    classes = run / "classes"
    subprocess.run(["javac", "--release", "25", "-proc:none", "-cp",
                    os.pathsep.join([client_cp, str(mod), *deps]), "-d", classes,
                    *sorted((HERE / "java").glob("*.java"))], check=True)
    probe = run / "probe.jar"
    subprocess.run(["jar", "cf", probe, "-C", classes, ".", "-C", HERE / "resources", "."], check=True)
    for role in ("server", "Caster", "Viewer"):
        dest = run / role / "mods"
        dest.mkdir(parents=True)
        shutil.copy(mod, dest)
        shutil.copy(api, dest)
        if role != "server":
            shutil.copy(probe, dest)
    return str(server) + os.pathsep + libs, client_cp, metadata["assetIndex"]["id"]


def launch(directory, command, env=None):
    with (directory / "console.log").open("wb") as log:
        return subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=log,
                                stderr=subprocess.STDOUT, env=env, start_new_session=True)


def client(directory, cp, assets, index, port, runtime, virtual):
    (directory / "options.txt").write_text("""onboardAccessibility:false
pauseOnLostFocus:false
renderDistance:5
simulationDistance:5
tutorialStep:none
guiScale:2
maxFps:60
enableVsync:false
bobView:false
""")
    cmd = [*JAVA, f"-Dprobe.port={port}", "-cp", cp, "net.fabricmc.loader.impl.launch.knot.KnotClient",
           "--username", directory.name, "--version", "26.3", "--gameDir", str(directory),
           "--assetsDir", str(assets), "--assetIndex", index, "--uuid", player_id(directory.name).hex,
           "--accessToken", "0", "--versionType", "release", "--width", "1280", "--height", "720"]
    env = os.environ.copy()
    if virtual:
        path = runtime / directory.name
        path.mkdir(mode=0o700)
        for key in ("DISPLAY", "WAYLAND_DISPLAY", "WAYLAND_SOCKET", "DBUS_SESSION_BUS_ADDRESS", "SESSION_MANAGER"):
            env.pop(key, None)
        env.update(XDG_RUNTIME_DIR=str(path), XDG_CONFIG_HOME=str(directory / "config"),
                   XDG_CACHE_HOME=str(directory / "cache"), XDG_DATA_HOME=str(directory / "data"),
                   XDG_SESSION_TYPE="wayland", SDL_VIDEODRIVER="wayland", SDL_AUDIODRIVER="dummy")
        cmd = ["dbus-run-session", "--", "kwin_wayland", "--virtual", "--width", "1280", "--height",
               "720", "--scale", "1", "--no-lockscreen", "--no-global-shortcuts", "--no-kactivities",
               "--socket", "wayland-probe", "--exit-with-session", shlex.join(cmd)]
    return launch(directory, cmd, env)


class Session:
    def __init__(self, run):
        self.run = run
        self.processes = {}

    def wait(self, label, condition, timeout=12):
        until = time.monotonic() + timeout
        while time.monotonic() < until:
            for name, process in self.processes.items():
                if process.poll() is not None:
                    raise RuntimeError(f"{name} stopped during {label}. See {self.run / name / 'console.log'}")
            if result := condition():
                return result
            time.sleep(0.025)
        raise TimeoutError(f"{label} in {self.run}")

    def console(self, *commands):
        pipe = self.processes["server"].stdin
        pipe.write(("\n".join(commands) + "\n").encode())
        pipe.flush()

    def action(self, role, *actions):
        directory = self.run / role
        pending = directory / "input"
        self.wait("previous input " + role, lambda: not pending.exists())
        tmp = directory / "next"
        tmp.write_text("\n".join(actions) + "\n")
        tmp.replace(pending)

    def close(self):
        for role in ("Caster", "Viewer"):
            if role in self.processes:
                (self.run / role / "input").write_text("stop\n")
        if "server" in self.processes and self.processes["server"].poll() is None:
            try:
                self.console("stop")
            except BrokenPipeError:
                pass
        deadline = time.monotonic() + 15
        for process in self.processes.values():
            try:
                process.wait(timeout=max(0, deadline - time.monotonic()))
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGTERM)
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profile", type=Path, help="Resolved versions/<id>/<id>.json with a matching client JAR")
    gradle = Path(os.getenv("GRADLE_USER_HOME", Path.home() / ".gradle"))
    parser.add_argument("--server", type=Path, default=gradle / "caches/fabric-loom/26.3/minecraft-extracted_server.jar")
    parser.add_argument("--mod", type=Path, default=ROOT / "build/libs/sceptre-0.1.0.jar")
    parser.add_argument("--api", type=Path, help="Defaults to Fabric API from the profile's mods directory")
    parser.add_argument("--virtual", action="store_true", help="Launch each client on a private KWin virtual desktop")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--network", choices=[*JITTER, "stall"], help="Jitter or scenario-triggered pauses")
    parser.add_argument("--seed", type=int, default=26, help="Seed for local network timing")
    mode.add_argument("--delay-ms", type=int, default=0, help="Added one-way latency for both clients")
    args = parser.parse_args()
    if args.delay_ms < 0:
        parser.error("Delay must be nonnegative")
    eula = WORK / "eula.txt"
    if not eula.exists() or eula.read_text().strip() != "eula=true":
        parser.error(f"Review https://aka.ms/MinecraftEULA and, if you agree, write eula=true in {eula}")
    profile = args.profile.resolve()
    api = args.api or profile.parent / "mods/fabric-api-0.167.0+26.3.jar"
    run = Path(tempfile.mkdtemp(dir=WORK, prefix="run-"))
    print(run, flush=True)
    server_cp, client_cp, index = prepare(run, profile, args.server.resolve(), args.mod.resolve(), api)
    with socket.socket() as s:
        s.bind((LOOPBACK, 0))
        port = s.getsockname()[1]
    server = run / "server"
    shutil.copy(eula, server)
    (server / "whitelist.json").write_text(json.dumps([
        {"name": name, "uuid": str(player_id(name))} for name in ("Caster", "Viewer")
    ]))
    (server / "server.properties").write_text(f"""server-ip={LOOPBACK}
server-port={port}
online-mode=false
enforce-secure-profile=false
white-list=true
max-players=2
level-type=minecraft:flat
generator-settings={{"layers":[{{"block":"minecraft:bedrock","height":1}},{{"block":"minecraft:grass_block","height":3}}],"biome":"minecraft:plains"}}
level-seed=152
generate-structures=false
difficulty=peaceful
spawn-protection=0
view-distance=5
simulation-distance=5
""")
    session = Session(run)
    network = Network(args.network, args.delay_ms, args.seed)
    print(f"Network: {network.summary()}", flush=True)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as runtime, client_port(port, network) as target:
        try:
            session.processes["server"] = launch(server, [*JAVA, "-cp", server_cp,
                    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"])
            session.wait("server startup", lambda: "Done (" in (server / "console.log").read_text(errors="replace"), 120)
            print("Server ready", flush=True)
            for role in ("Caster", "Viewer"):
                session.processes[role] = client(run / role, client_cp, profile.parents[2] / "assets",
                                                 index, target, Path(runtime), args.virtual)
                session.action(role, "join")
            exercise(session, network)
        finally:
            session.close()
            (run / "network.json").write_text(json.dumps(network.summary(), indent=2))
    report(run)
    (run / "passed").write_text("ok")
    print("PASS", flush=True)


if __name__ == "__main__":
    main()
