#!/usr/bin/env python3
"""Build CeBotania and run in-game checks on a disposable Leaves server."""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import tempfile
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ANSI = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")


def prepare(template, server, plugin, probe, engine=None, pack=None, *, auto_pack=False):
    if not (template / "eula.txt").is_file() or "eula=true" not in (
        template / "eula.txt"
    ).read_text().splitlines():
        raise ValueError("Choose an initialized Leaves server with an accepted EULA.")
    server.mkdir()
    for name in ("server.jar", "eula.txt"):
        shutil.copy2(template / name, server / name)
    for name in ("libraries", "versions", "cache"):
        shutil.copytree(template / name, server / name)
    plugins = server / "plugins"
    plugins.mkdir()
    if engine is None:
        engines = (template / "plugins").glob("*.jar")
        engine, = [p for p in engines if p.name.lower().startswith(("craftengine", "craft-engine-paper-plugin-"))
                   and "bridge" not in p.name.lower()]
    print(f"CraftEngine JAR {engine.name}", flush=True)
    shutil.copy2(engine, plugins)
    shutil.copy2(plugin, plugins)
    shutil.copy2(probe, plugins)
    ce = plugins / "CraftEngine"
    original = template / "plugins/CraftEngine"
    shutil.copytree(original / "libs", ce / "libs")
    shutil.copy2(original / "config.yml", ce)
    shutil.copytree(original / "resources", ce / "resources",
                    ignore=lambda path, names: ["botania", "botania_floating"]
                    if Path(path) == original / "resources" else [])
    if not auto_pack:
        if pack is None:
            shutil.copytree(ROOT / "pack", ce / "resources/botania")
        else:
            install_pack(server, pack)
    terrain = {"biome": "minecraft:plains", "layers": [
        {"block": "minecraft:bedrock", "height": 1},
        {"block": "minecraft:dirt", "height": 2},
        {"block": "minecraft:grass_block", "height": 1},
    ]}
    (server / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=0\nenable-rcon=false\nenable-query=false\n"
        "online-mode=false\nlevel-name=acceptance\nlevel-seed=261127\n"
        f"generator-settings={json.dumps(terrain)}\n"
        "level-type=minecraft:flat\ngenerate-structures=false\nspawn-protection=0\n"
        "pause-when-empty-seconds=-1\nview-distance=3\nsimulation-distance=3\n"
    )


def install_pack(server, pack, directory="botania"):
    target = server / "plugins/CraftEngine/resources" / directory
    if target.is_dir():
        shutil.rmtree(target)
    with zipfile.ZipFile(pack) as archive:
        if "pack.yml" not in archive.namelist():
            raise ValueError(f"Missing pack.yml in {pack}")
        archive.extractall(target)


def enable_local_pack_check(server):
    """Generate and validate the client ZIP in the disposable copy, without uploading it."""
    import yaml
    path = server / "plugins/CraftEngine/config.yml"
    config = yaml.safe_load(path.read_text())
    config["resource-pack"]["workflows"]["default"]["steps"] = [
        {"type": "generate"}, {"type": "validate"},
        {"type": "zip", "path": "./generated/resource_pack.zip", "store-png": False},
    ]
    path.write_text(yaml.safe_dump(config, allow_unicode=True, sort_keys=False))


def exercise(server, java, log, command="ceaccept"):
    with log.open("w") as writer, log.open(errors="replace") as reader:
        proc = subprocess.Popen([java, "-Xms512m", "-Xmx2G", "-jar", "server.jar", "nogui"],
                                cwd=server, stdin=subprocess.PIPE, stdout=writer,
                                stderr=subprocess.STDOUT, text=True)
        try:
            deadline = time.monotonic() + 300
            started = False
            while time.monotonic() < deadline:
                line = ANSI.sub("", reader.readline())
                if not line:
                    if proc.poll() is not None:
                        raise RuntimeError(f"server exited ({proc.returncode})")
                    time.sleep(0.05)
                    continue
                if "Failed to run canSurvive" in line:
                    raise RuntimeError(line.strip())
                if not started and re.search(r'\bDone \([\d.]+s\)!', line):
                    proc.stdin.write(command + "\n")
                    proc.stdin.flush()
                    started = True
                if started and "CE_ACCEPT" in line:
                    print(line.strip(), flush=True)
                    if "CE_ACCEPT FAIL" in line:
                        raise RuntimeError("probe failed")
                    if line.rstrip().endswith("CE_ACCEPT PASS"):
                        break
            else:
                raise TimeoutError("server startup or acceptance checks timed out")
        finally:
            if proc.poll() is None:
                try:
                    proc.stdin.write("stop\n")
                    proc.stdin.flush()
                    proc.wait(timeout=40)
                except (BrokenPipeError, subprocess.TimeoutExpired):
                    proc.kill()
                    proc.wait()
            proc.stdin.close()
    if proc.returncode != 0:
        raise RuntimeError(f"Unclean shutdown ({proc.returncode}): {log}")
    for line in log.read_text(errors="replace").splitlines():
        if "Failed to run canSurvive" in line or re.search(
            r"java\.lang\.(?:AbstractMethod|NoSuchMethod|NoSuchField|NoClassDefFound|IncompatibleClassChange)Error:"
            r"|Could not pass event .* to (?:CeBotania|CraftEngine)"
            r"|Task .* for (?:CeBotania|CraftEngine).*generated an exception"
            r"|\[CeBotania\] (?:Could not migrate |方块实体 tick 失败|发射器家具 tick 失败)", line
        ):
            raise RuntimeError(f"{log}: {line.strip()}")


def check_upgrade(template, server, previous, plugin, probe, engine, pack, java, run):
    if previous.is_dir():
        baseline = previous
    else:
        baseline = server.parent / "previous"
        with zipfile.ZipFile(previous) as old:
            old.extractall(baseline)
    old_plugin, = baseline.glob("CE-Botania-*.jar")
    prepare(template, server, old_plugin, probe, engine, baseline / "CE-Botania-pack.zip")
    exercise(server, java, run / "legacy.log", "ceaccept seed")
    (server / "plugins" / old_plugin.name).unlink()
    shutil.copy2(plugin, server / "plugins")
    install_pack(server, pack)
    exercise(server, java, run / "upgrade.log", "ceaccept verify")
    exercise(server, java, run / "restart.log", "ceaccept verify")


def verify_pack(server, pack, auto_pack, run):
    directory = server / "plugins/CraftEngine/resources/botania"
    with zipfile.ZipFile(pack) as archive:
        files = {item.filename for item in archive.infolist() if not item.is_dir()}
        installed = {p.relative_to(directory).as_posix() for p in directory.rglob("*") if p.is_file()}
        if files != installed:
            raise RuntimeError(f"CE directory mismatch: {files ^ installed}")
        for path in files:
            if archive.read(path) != (directory / path).read_bytes():
                raise RuntimeError(f"CE file mismatch: {path}")
    marker = server / "plugins/CeBotania/autopack.sha256"
    if marker.exists() != auto_pack:
        raise RuntimeError("Unexpected AutoPack marker state")
    if auto_pack:
        if marker.read_text().splitlines()[0] != hashlib.sha256(pack.read_bytes()).hexdigest():
            raise RuntimeError("AutoPack embedded ZIP differs from the manual distribution")
    result = f"AutoPack={auto_pack} verified {len(files)} installed CE files"
    print(result, flush=True)
    (run / "pack-check.txt").write_text(result + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server-template", type=Path, default=ROOT / "Server")
    parser.add_argument("--craftengine", type=Path, help="use this CraftEngine Paper JAR in the disposable server")
    parser.add_argument("--offline", action="store_true", help="use cached Gradle dependencies")
    parser.add_argument("--wild-reload", action="store_true", help="在普通地形验证野花重载")
    parser.add_argument("--upgrade-from", type=Path, help="test a previous distribution ZIP or directory before the full suite")
    parser.add_argument("--floating", type=Path, help="test an optional floating flower furniture ZIP on a second cold start")
    parser.add_argument("--auto-pack", action="store_true", help="start with only the AutoPack JAR and no botania directory")
    parser.add_argument("--client-pack", action="store_true", help="generate and retain a local client ZIP and carrier map")
    args = parser.parse_args()
    if args.auto_pack and args.upgrade_from:
        parser.error("Use the manual distribution for --upgrade-from and --auto-pack for a fresh install")
    project = ROOT / "plugin"
    subprocess.run([str(project / "gradlew"), *(["--offline"] if args.offline else []),
                    "build", "acceptanceProbe", "craftEnginePack"], cwd=project, check=True)
    version, = re.findall(r'^version = "([^"]+)"$', (project / "build.gradle.kts").read_text(), re.M)
    suffix = "-AutoPack" if args.auto_pack else ""
    plugin = project / "build/libs" / f"CE-Botania-{version}{suffix}.jar"
    pack = project / "build/libs/CE-Botania-pack.zip"
    output = project / "build/acceptance"
    run = Path(tempfile.mkdtemp(prefix="run-", dir=output))
    log = run / "server.log"
    digest = hashlib.sha256(plugin.read_bytes()).hexdigest()
    (run / "plugin.sha256").write_text(f"{digest}  {plugin.name}\n")
    (run / "pack.sha256").write_text(f"{hashlib.sha256(pack.read_bytes()).hexdigest()}  {pack.name}\n")
    print(f"Plugin SHA-256 {digest}\nServer log {log}", flush=True)
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"
    if args.upgrade_from:
        with tempfile.TemporaryDirectory(prefix="ce-upgrade-") as tmp:
            check_upgrade(args.server_template.resolve(), Path(tmp) / "server", args.upgrade_from.resolve(),
                          plugin, output / "CeBotaniaAcceptance.jar", args.craftengine, pack, java, run)
    with tempfile.TemporaryDirectory(prefix="ce-acceptance-") as tmp:
        server = Path(tmp) / "server"
        prepare(args.server_template.resolve(), server, plugin, output / "CeBotaniaAcceptance.jar", args.craftengine, pack,
                auto_pack=args.auto_pack)
        if args.wild_reload:
            props = server / "server.properties"
            props.write_text(re.sub(r"generator-settings=.*\nlevel-type=minecraft:flat", "level-type=minecraft:normal", props.read_text()))
            enable_local_pack_check(server)
            exercise(server, java, run / "wild-new.log", "ceaccept wild")
            exercise(server, java, log, "ceaccept wild")
            return
        if args.floating:
            install_pack(server, args.floating, "botania_floating")
            (run / "floating.sha256").write_text(f"{hashlib.sha256(args.floating.read_bytes()).hexdigest()}  {args.floating.name}\n")
            exercise(server, java, run / "float-place.log", "ceaccept float-place")
            exercise(server, java, run / "float-remove.log", "ceaccept float-remove")
        if args.client_pack:
            enable_local_pack_check(server)
        exercise(server, java, log, "ce workflow default\nceaccept" if args.client_pack else "ceaccept")
        verify_pack(server, pack, args.auto_pack, run)
        shutil.copy2(server / "cebotania-blocks.json", run / "cebotania-blocks.json")
        if args.client_pack:
            ce = server / "plugins/CraftEngine"
            shutil.copy2(ce / "generated/resource_pack.zip", run / "resource_pack.zip")
            shutil.copy2(ce / "cache/visual_block_states.json", run / "visual_block_states.json")


if __name__ == "__main__":
    main()
