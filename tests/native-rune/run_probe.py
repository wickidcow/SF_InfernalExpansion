#!/usr/bin/env python3
"""Run the real production rune transaction on an isolated Paper JVM."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import time

def require(condition, message):
    if not condition:
        raise RuntimeError(message)

def main():
    server, core, addon, root = [Path(p).resolve() for p in sys.argv[1:]]
    root.mkdir(parents=True, exist_ok=False)
    (root / "SHA256SUMS").write_text("".join(hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name + "\n"
        for p in (server, core, addon)))
    shutil.copyfile(server, root / "paper.jar")
    with (root / "bootstrap.log").open("w") as log:
        subprocess.run(["java", "-jar", "paper.jar", "--version"], cwd=root,
                       stdout=log, stderr=subprocess.STDOUT, check=True, timeout=240)
    libs = list((root / "libraries").rglob("*.jar"))
    require(bool(libs), "runtime API unavailable")
    classes = root / "classes"
    classes.mkdir()
    here = Path(__file__).resolve().parent
    subprocess.run(["javac", "--release", "21", "-cp", ":".join(map(str, [core, addon, *libs])),
                    "-d", str(classes), str(here / "InfernalRuneProbe.java")], check=True, timeout=120)
    shutil.copyfile(here / "plugin.yml", classes / "plugin.yml")
    plugins = root / "plugins"
    plugins.mkdir()
    shutil.copyfile(core, plugins / "Slimefun.jar")
    shutil.copyfile(addon, plugins / "InfernalExpansion.jar")
    subprocess.run(["jar", "cf", str(plugins / "InfernalRuneProbe.jar"), "-C", str(classes), "."], check=True)
    (plugins / "bStats").mkdir()
    (plugins / "bStats/config.yml").write_text("enabled: false\n")
    (root / "eula.txt").write_text("eula=true\n")
    (root / "server.properties").write_text("online-mode=false\nserver-ip=127.0.0.1\nserver-port=0\n"
        "level-name=infernal-rune-probe\nlevel-type=minecraft:flat\ngenerate-structures=false\n"
        "view-distance=2\nsimulation-distance=2\npause-when-empty-seconds=-1\n")
    proof = plugins / "InfernalRuneProbe"
    logfile = root / "native.log"
    with logfile.open("w") as log:
        process = subprocess.Popen(["java", "-Xms256M", "-Xmx1536M", "-Dterminal.jline=false",
            "-Dterminal.ansi=false", "-jar", "paper.jar", "--nogui"], cwd=root,
            stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, text=True)
        try:
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                require(process.poll() is None, "server exited before startup")
                if "Done (" in logfile.read_text(errors="replace"):
                    break
                time.sleep(1)
            else:
                raise TimeoutError("startup")
            time.sleep(3)
            process.stdin.write("infernalruneprobe\n")
            process.stdin.flush()
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                require(process.poll() is None, "server exited during probe")
                if (proof / "FAIL.txt").exists():
                    raise RuntimeError((proof / "FAIL.txt").read_text())
                if (proof / "PASS.txt").exists():
                    break
                time.sleep(1)
            else:
                raise TimeoutError("missing native receipt")
            process.stdin.write("stop\n")
            process.stdin.flush()
            require(process.wait(timeout=100) == 0, "unclean shutdown")
        except Exception:
            print(logfile.read_text(errors="replace")[-18000:], file=sys.stderr, flush=True)
            raise
        finally:
            if process.poll() is None:
                process.kill()
                process.wait(timeout=15)
    output = logfile.read_text(errors="replace")
    require(output.count("INFERNAL_RUNE_PASS") == 1 and "INFERNAL_RUNE_FAIL" not in output, "invalid proof")
    (root / "PASS.txt").write_text((proof / "PASS.txt").read_text())

if __name__ == "__main__":
    main()
