"""Два клиента и выделенный сервер NeoForge. Запуск на JDK 21, macOS или Linux."""
from contextlib import suppress
import fcntl
import json
import os
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "backrooms/build"
ROLES = {"Server": "server", "First": "First", "Second": "Second"}


def prepare(run):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
        subprocess.run(["./gradlew", f"-Pcoop={run.name}", f"-PcoopPort={port}", ":backrooms:coopClasses",
                        *(f":backrooms:createCoop{role}LaunchScript" for role in ROLES)], cwd=ROOT, check=True)
    scripts = {}
    for role, name in ROLES.items():
        folder = run / name
        script = (BUILD / f"moddev/runCoop{role}.sh").read_text(encoding="utf-8")
        if folder.resolve() != folder or not script.startswith(f"(cd '{folder}'; exec "):
            sys.exit(f"Неожиданный рабочий каталог в сценарии {role}")
        # Gradle может пропустить подготовку каталога при повторном запуске.
        folder.mkdir(exist_ok=True)
        # В одноразовой установке конфигурация не меняется во время игры.
        config = folder / "config"
        config.mkdir()
        (config / "fml.toml").write_text("disableConfigWatcher = true\n", encoding="ascii")
        scripts[role] = script
    layers = [{"block": "minecraft:" + block, "height": height}
              for block, height in (("bedrock", 1), ("dirt", 2), ("grass_block", 1))]
    flat = json.dumps({"biome": "minecraft:plains", "structure_overrides": [], "layers": layers})
    # NeoForge по умолчанию объявляет даже локальный сервер в списке сетевых игр.
    settings = run / "server/config"
    (settings / "neoforge-server.toml").write_text("advertiseDedicatedServerToLan = false\n", encoding="ascii")
    with (run / "server/server.properties").open("x", encoding="ascii") as config:
        config.write(f"""server-ip=127.0.0.1
server-port={port}
level-name=swai-coop-test
level-seed=1847
level-type=minecraft:flat
generator-settings={flat}
generate-structures=false
difficulty=peaceful
gamemode=survival
max-players=2
spawn-protection=0
op-permission-level=2
view-distance=4
simulation-distance=4
""")
    return scripts


def stop(processes):
    # Каждая оболочка и запущенная ею JVM образуют отдельную группу.
    active = [p for p in processes if p.poll() is None]
    for process in active:
        with suppress(ProcessLookupError):
            os.killpg(process.pid, signal.SIGTERM)
    deadline = time.monotonic() + 8
    while active and time.monotonic() < deadline:
        time.sleep(0.2)
        for process in active.copy():
            process.poll()
            try:
                os.killpg(process.pid, 0)
            except ProcessLookupError:
                active.remove(process)
    for process in active:
        with suppress(ProcessLookupError):
            os.killpg(process.pid, signal.SIGKILL)
        process.wait()


def test(run, scripts):
    processes = {}
    logs = {role: run / f"{role}.log" for role in ROLES}
    printed = {role: 0 for role in ROLES}

    def launch(role):
        with logs[role].open("xb") as output:
            processes[role] = subprocess.Popen(
                ["bash", "-e", "-c", scripts[role]], cwd=run / ROLES[role], start_new_session=True,
                stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.STDOUT)

    deadline = time.monotonic() + 150
    try:
        launch("Server")
        while time.monotonic() < deadline:
            for role, process in list(processes.items()):
                status = process.poll()
                text = logs[role].read_text(encoding="utf-8", errors="replace")
                for line in text[printed[role]:].splitlines(keepends=True):
                    if not line.endswith("\n") and status is None:
                        break
                    if "SWAI COOP" in line:
                        print(role, line.rstrip(), flush=True)
                    printed[role] += len(line)
                if role == "Server" and len(processes) == 1 and "SWAI COOP SERVER READY" in text:
                    launch("First")
                    launch("Second")
                marker = "SWAI COOP SERVER PASS" if role == "Server" else "SWAI COOP CLIENT PASS"
                if status is not None and (status != 0 or marker not in text):
                    sys.exit(f"{role} завершился с кодом {status}. Проверь {logs[role]}")
            if len(processes) == 3 and all(p.returncode == 0 for p in processes.values()):
                return
            time.sleep(0.25)
        sys.exit("Тайм-аут проверки вдвоём")
    finally:
        stop(processes.values())


if __name__ == "__main__":
    base = BUILD / "coop"
    base.mkdir(parents=True, exist_ok=True)
    if base.resolve() != base:
        sys.exit("Каталог испытаний не должен быть ссылкой")
    signal.signal(signal.SIGTERM, lambda *_: sys.exit("Прогон прерван"))
    # ModDevGradle пишет сценарии в один и тот же каталог для всех прогонов.
    with (base / "run.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        run = Path(tempfile.mkdtemp(prefix="swai-coop-", dir=base))
        print(f"Журналы прогона в {run}", flush=True)
        test(run, prepare(run))
        for name in ROLES.values():
            shutil.rmtree(run / name)
