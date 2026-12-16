#!/usr/bin/env python3
"""Cross-platform one-click PFOS developer environment bootstrapper.

Compose manifests in this repository:
  - deploy/compose/compose.yaml       (core infrastructure & application services)
  - deploy/compose/compose.dev.yaml   (optional local host-port overrides for IDE debugging)
  - deploy/compose/compose.sonar.yaml (local SonarQube server on 127.0.0.1:9000)

Commands (default: `up`):
  up       Preflight, pre-commit hook, secrets/.env, finance-common install,
           Maven verify, Docker image build, port-policy check, start ALL containers
  down     Stop & remove all Compose containers and networks (preserves volumes & secrets)
  destroy  Stop & remove all containers, networks, and data volumes (optional --purge-secrets)
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import platform
import re
import secrets
import shutil
import site
import socket
import string
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

COMPOSE_MAIN = Path("deploy/compose/compose.yaml")
COMPOSE_DEV = Path("deploy/compose/compose.dev.yaml")
COMPOSE_SONAR = Path("deploy/compose/compose.sonar.yaml")


class BootstrapError(RuntimeError):
    """Raised when a setup step or prerequisite check fails."""


def os_name() -> str:
    return platform.system()


def print_step(index: int, total: int, title: str) -> None:
    print(f"\n==> [{index}/{total}] {title}")


def run_cmd(
    cmd: list[str],
    cwd: Path,
    env: dict[str, str] | None = None,
    capture: bool = False,
) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(
        cmd,
        cwd=str(cwd),
        env=env,
        text=True,
        capture_output=capture,
        check=False,
    )
    if result.returncode != 0:
        detail = ""
        if capture:
            output = ((result.stdout or "") + "\n" + (result.stderr or "")).strip()
            if output:
                detail = f"\n{output}"
        raise BootstrapError(
            f"Command failed ({result.returncode}): {' '.join(cmd)}{detail}"
        )
    return result


def mvnw_cmd(root: Path, *args: str) -> list[str]:
    if os_name() == "Windows":
        return ["cmd", "/c", str(root / "mvnw.cmd"), "-B", *args]
    return [str(root / "mvnw"), "-B", *args]


def compose_base_cmd(
    root: Path, include_dev: bool = False, include_sonar: bool = False
) -> list[str]:
    """Build base `docker compose` command targeting all profiles and selected Compose files."""
    cmd = ["docker", "compose", "--profile", "*"]
    env_file = root / ".env"
    if env_file.is_file():
        cmd.extend(["--env-file", str(env_file)])
    cmd.extend(["-f", str(COMPOSE_MAIN)])
    if include_dev and (root / COMPOSE_DEV).is_file():
        cmd.extend(["-f", str(COMPOSE_DEV)])
    if include_sonar and (root / COMPOSE_SONAR).is_file():
        cmd.extend(["-f", str(COMPOSE_SONAR)])
    return cmd


def check_docker_daemon() -> tuple[str | None, list[str]]:
    """Return (server_version, error_messages) for Docker CLI, Compose v2, and daemon."""
    if not shutil.which("docker"):
        return None, ["docker is missing. Install Docker Desktop / Docker Engine + Compose v2."]

    docker_errors: list[str] = []
    compose = subprocess.run(
        ["docker", "compose", "version"],
        text=True,
        capture_output=True,
        check=False,
    )
    if compose.returncode != 0:
        docker_errors.append("Docker Compose v2 (`docker compose version`) is required.")

    daemon = subprocess.run(
        ["docker", "info", "--format", "{{.ServerVersion}}"],
        text=True,
        capture_output=True,
        check=False,
    )
    if daemon.returncode != 0:
        docker_errors.append(
            "Docker daemon is not running or inaccessible. Start Docker Desktop / Docker service "
            "(on Linux ensure your user is in the `docker` group: `sudo usermod -aG docker $USER`) and retry."
        )
        return None, docker_errors

    return daemon.stdout.strip(), docker_errors


def find_bash() -> str | None:
    """Locate bash, preferring Git for Windows bash.exe over the WSL System32 stub."""
    if os_name() != "Windows":
        return shutil.which("bash")

    git_bin = shutil.which("git")
    candidates: list[Path] = []
    if git_bin:
        git_root = Path(git_bin).resolve().parent.parent
        candidates.extend([
            git_root / "bin" / "bash.exe",
            git_root / "usr" / "bin" / "bash.exe",
        ])
    for base in (
        os.environ.get("ProgramFiles", r"C:\Program Files"),
        os.environ.get("ProgramFiles(x86)", r"C:\Program Files (x86)"),
        os.environ.get("LOCALAPPDATA", ""),
    ):
        if base:
            candidates.append(Path(base) / "Git" / "bin" / "bash.exe")
            candidates.append(Path(base) / "Git" / "usr" / "bin" / "bash.exe")

    for candidate in candidates:
        if candidate.is_file():
            return str(candidate)

    which_bash = shutil.which("bash")
    if which_bash and "system32" not in which_bash.lower():
        return which_bash
    return which_bash


def probe_java_25(java_bin: Path) -> str | None:
    if not java_bin.is_file():
        return None
    proc = subprocess.run(
        [str(java_bin), "-version"],
        text=True,
        capture_output=True,
        check=False,
    )
    output = (proc.stderr or proc.stdout or "").strip()
    if proc.returncode == 0 and '"25.' in output:
        return output.splitlines()[0]
    return None


def _java_search_patterns(current_os: str) -> list[str]:
    home = Path.home()
    if current_os == "Darwin":
        return [
            str(home / "Library/Java/JavaVirtualMachines/*25*/Contents/Home"),
            "/Library/Java/JavaVirtualMachines/*25*/Contents/Home",
            "/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home",
            "/usr/local/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home",
            str(home / ".sdkman/candidates/java/25*"),
            str(home / ".jdks/*25*"),
        ]
    if current_os == "Windows":
        pf = os.environ.get("ProgramFiles", r"C:\Program Files")
        local_app = os.environ.get("LOCALAPPDATA", str(home / "AppData/Local"))
        return [
            rf"{pf}\Eclipse Adoptium\*25*",
            rf"{pf}\Amazon Corretto\*25*",
            rf"{pf}\Java\*25*",
            rf"{pf}\Microsoft\*25*",
            rf"{pf}\Zulu\*25*",
            rf"{pf}\BellSoft\*25*",
            rf"{local_app}\Programs\Eclipse Adoptium\*25*",
            str(home / ".jdks" / "*25*"),
            str(home / "scoop" / "apps" / "temurin25-jdk" / "current"),
            str(home / "scoop" / "apps" / "openjdk25" / "current"),
        ]
    return [
        "/usr/lib/jvm/*25*",
        "/usr/java/*25*",
        "/opt/java/*25*",
        str(home / ".sdkman/candidates/java/25*"),
        str(home / ".jdks/*25*"),
    ]


def find_java_25() -> tuple[Path, str] | None:
    """Locate JDK 25 from JAVA_HOME, OS standard paths, or PATH."""
    current_os = os_name()
    java_exe = "java.exe" if current_os == "Windows" else "java"
    candidates: list[Path] = []

    env_home = os.environ.get("JAVA_HOME", "").strip()
    if env_home:
        candidates.append(Path(env_home))

    if current_os == "Darwin":
        proc = subprocess.run(
            ["/usr/libexec/java_home", "-v", "25"],
            text=True,
            capture_output=True,
            check=False,
        )
        if proc.returncode == 0 and proc.stdout.strip():
            candidates.append(Path(proc.stdout.strip()))

    for pattern in _java_search_patterns(current_os):
        candidates.extend(Path(p) for p in sorted(glob.glob(pattern)))

    seen: set[Path] = set()
    for home in candidates:
        resolved = home.resolve()
        if resolved in seen:
            continue
        seen.add(resolved)
        version_line = probe_java_25(resolved / "bin" / java_exe)
        if version_line:
            return resolved, version_line

    which_java = shutil.which("java")
    if which_java:
        resolved_bin = Path(which_java).resolve()
        version_line = probe_java_25(resolved_bin)
        if version_line:
            return resolved_bin.parent.parent, version_line

    return None


def _prepend_user_scripts_to_path(env: dict[str, str]) -> None:
    """Include Python --user bin/Scripts in env['PATH'] so freshly pip-installed tools run immediately."""
    sub = "Scripts" if os_name() == "Windows" else "bin"
    candidates = [Path(site.getuserbase()) / sub]
    if os_name() == "Linux":
        candidates.append(Path.home() / ".local" / "bin")
    for bin_dir in candidates:
        if bin_dir.is_dir():
            s = str(bin_dir)
            if s not in env.get("PATH", "").split(os.pathsep):
                env["PATH"] = f"{s}{os.pathsep}{env.get('PATH', '')}"


def _run_linux_pkg_install(packages_by_mgr: dict[str, list[str]], root: Path) -> bool:
    """Best-effort Linux package install using apt-get, dnf, or pacman."""
    prefix = [] if getattr(os, "geteuid", lambda: 1)() == 0 else (["sudo"] if shutil.which("sudo") else [])
    if shutil.which("apt-get") and "apt" in packages_by_mgr:
        pkgs = packages_by_mgr["apt"]
        proc = subprocess.run([*prefix, "apt-get", "update"], cwd=str(root), check=False)
        if proc.returncode == 0:
            res = subprocess.run([*prefix, "apt-get", "install", "-y", *pkgs], cwd=str(root), check=False)
            return res.returncode == 0
    elif shutil.which("dnf") and "dnf" in packages_by_mgr:
        res = subprocess.run([*prefix, "dnf", "install", "-y", *packages_by_mgr["dnf"]], cwd=str(root), check=False)
        return res.returncode == 0
    elif shutil.which("pacman") and "pacman" in packages_by_mgr:
        res = subprocess.run([*prefix, "pacman", "-S", "--noconfirm", *packages_by_mgr["pacman"]], cwd=str(root), check=False)
        return res.returncode == 0
    return False


def _try_start_docker(root: Path, timeout_s: int = 90) -> bool:
    """Launch Docker Desktop / docker service if installed and wait briefly for readiness."""
    current_os = os_name()
    launched = False
    if current_os == "Darwin" and Path("/Applications/Docker.app").exists():
        print("  Starting Docker Desktop...")
        subprocess.run(["open", "-a", "Docker"], check=False)
        launched = True
    elif current_os == "Windows":
        for exe in (
            Path(os.environ.get("ProgramFiles", r"C:\Program Files")) / "Docker" / "Docker" / "Docker Desktop.exe",
            Path(os.environ.get("LOCALAPPDATA", "")) / "Docker" / "Docker Desktop.exe",
        ):
            if exe.is_file():
                print("  Starting Docker Desktop...")
                subprocess.Popen([str(exe)], cwd=str(root))
                launched = True
                break
    elif current_os == "Linux" and shutil.which("systemctl"):
        prefix = [] if getattr(os, "geteuid", lambda: 1)() == 0 else (["sudo"] if shutil.which("sudo") else [])
        print("  Starting docker systemd service...")
        subprocess.run([*prefix, "systemctl", "start", "docker"], cwd=str(root), check=False)
        launched = True

    if not launched:
        return False

    deadline = time.monotonic() + timeout_s
    while time.monotonic() < deadline:
        probe = subprocess.run(
            ["docker", "info", "--format", "{{.ServerVersion}}"],
            capture_output=True,
            text=True,
            check=False,
        )
        if probe.returncode == 0:
            return True
        time.sleep(3)
    return False


def _install_git(root: Path) -> None:
    current_os = os_name()
    if current_os == "Darwin" and shutil.which("brew"):
        print("  Installing git via Homebrew...")
        run_cmd(["brew", "install", "git"], cwd=root)
    elif current_os == "Windows" and shutil.which("winget"):
        print("  Installing Git for Windows via winget...")
        run_cmd(["winget", "install", "--exact", "--id", "Git.Git"], cwd=root)
    elif current_os == "Windows" and shutil.which("scoop"):
        run_cmd(["scoop", "install", "git"], cwd=root)
    elif current_os == "Linux":
        _run_linux_pkg_install({"apt": ["git"], "dnf": ["git"], "pacman": ["git"]}, root)


def _install_docker(root: Path) -> None:
    current_os = os_name()
    if current_os == "Darwin" and shutil.which("brew"):
        print("  Installing Docker Desktop via Homebrew...")
        run_cmd(["brew", "install", "--cask", "docker"], cwd=root)
    elif current_os == "Windows" and shutil.which("winget"):
        print("  Installing Docker Desktop via winget...")
        run_cmd(["winget", "install", "--exact", "--id", "Docker.DockerDesktop"], cwd=root)
    elif current_os == "Linux":
        _run_linux_pkg_install(
            {
                "apt": ["docker.io", "docker-compose-v2"],
                "dnf": ["docker", "docker-compose-plugin"],
                "pacman": ["docker", "docker-compose"],
            },
            root,
        )


def _install_temurin_25_linux_tarball() -> None:
    machine = platform.machine().lower()
    arch = "aarch64" if machine in ("aarch64", "arm64") else "x64"
    url = f"https://api.adoptium.net/v3/binary/latest/25/ga/linux/{arch}/jdk/hotspot/normal/eclipse"
    jdks_dir = Path.home() / ".jdks"
    target_dir = jdks_dir / "temurin-25"
    if target_dir.exists():
        return
    jdks_dir.mkdir(parents=True, exist_ok=True)
    print(f"  Downloading Eclipse Temurin JDK 25 ({arch}) to {target_dir}...")
    with tempfile.TemporaryDirectory() as tmp:
        archive = Path(tmp) / "temurin25.tar.gz"
        req = urllib.request.Request(url, headers={"User-Agent": "pfos-bootstrap/1.0"})
        with urllib.request.urlopen(req, timeout=120) as resp, archive.open("wb") as out:
            shutil.copyfileobj(resp, out)
        extract_dir = Path(tmp) / "extracted"
        extract_dir.mkdir()
        with tarfile.open(archive, "r:gz") as tf:
            tf.extractall(extract_dir, filter="data")
        roots = [p for p in extract_dir.iterdir() if p.is_dir()]
        if not roots:
            raise BootstrapError("Downloaded Temurin archive had no top-level JDK directory.")
        shutil.move(str(roots[0]), str(target_dir))


def _install_jdk_25(root: Path) -> None:
    current_os = os_name()
    if current_os == "Darwin" and shutil.which("brew"):
        print("  Installing Temurin JDK 25 via Homebrew...")
        run_cmd(["brew", "install", "--cask", "temurin@25"], cwd=root)
    elif current_os == "Windows" and shutil.which("winget"):
        print("  Installing Temurin JDK 25 via winget...")
        run_cmd(
            ["winget", "install", "--exact", "--id", "EclipseAdoptium.Temurin.25.JDK"],
            cwd=root,
        )
    elif current_os == "Windows" and shutil.which("scoop"):
        print("  Installing Temurin JDK 25 via scoop...")
        run_cmd(["scoop", "install", "temurin25-jdk"], cwd=root)
    elif current_os == "Linux":
        installed = _run_linux_pkg_install(
            {"apt": ["openjdk-25-jdk"], "dnf": ["java-25-openjdk-devel"], "pacman": ["jdk25-openjdk"]},
            root,
        )
        if not installed or find_java_25() is None:
            _install_temurin_25_linux_tarball()


def _install_pre_commit(root: Path, env: dict[str, str]) -> None:
    current_os = os_name()
    if current_os == "Darwin" and shutil.which("brew"):
        print("  Installing pre-commit via Homebrew...")
        run_cmd(["brew", "install", "pre-commit"], cwd=root)
    elif shutil.which("pipx"):
        print("  Installing pre-commit via pipx...")
        run_cmd(["pipx", "install", "pre-commit"], cwd=root)
    elif current_os == "Linux" and _run_linux_pkg_install(
        {"apt": ["pre-commit"], "dnf": ["pre-commit"], "pacman": ["pre-commit"]}, root
    ):
        pass
    else:
        print("  Installing pre-commit via Python pip --user...")
        proc = subprocess.run(
            [sys.executable, "-m", "pip", "install", "--user", "pre-commit"],
            cwd=str(root),
            check=False,
        )
        if proc.returncode != 0:
            subprocess.run(
                [sys.executable, "-m", "pip", "install", "--user", "--break-system-packages", "pre-commit"],
                cwd=str(root),
                check=False,
            )
    _prepend_user_scripts_to_path(env)


def _jdk_install_hint() -> str:
    current_os = os_name()
    if current_os == "Darwin":
        return "brew install --cask temurin@25"
    if current_os == "Windows":
        return "winget install --exact --id EclipseAdoptium.Temurin.25.JDK (or set JAVA_HOME)"
    return "sdk install java 25-tem (or install OpenJDK 25 package)"


def _pre_commit_install_hint() -> str:
    current_os = os_name()
    if current_os == "Darwin":
        return "brew install pre-commit"
    if current_os == "Windows":
        return "pipx install pre-commit (or python -m pip install --user pre-commit)"
    return "pipx install pre-commit (or python3 -m pip install --user pre-commit)"


def check_prerequisites(
    root: Path, install_tools: bool
) -> tuple[dict[str, str], bool, str | None]:
    """Validate (and optionally auto-install) required tools across macOS/Linux/Windows."""
    errors: list[str] = []
    env = os.environ.copy()
    _prepend_user_scripts_to_path(env)

    if not shutil.which("git", path=env.get("PATH")) and install_tools:
        _install_git(root)
    if not shutil.which("git", path=env.get("PATH")):
        errors.append("git is missing. Install Git before continuing.")
    else:
        print("  OK  git available")

    bash_bin = find_bash()
    if not bash_bin:
        hint = (
            "Install Git for Windows (includes bash.exe) or run from WSL2."
            if os_name() == "Windows"
            else "Install bash before continuing."
        )
        errors.append(f"bash is required to run tools/setup.sh. {hint}")
    else:
        print(f"  OK  bash: {bash_bin}")

    if not shutil.which("docker", path=env.get("PATH")) and install_tools:
        _install_docker(root)
    docker_ver, docker_errors = check_docker_daemon()
    if docker_errors and shutil.which("docker", path=env.get("PATH")) and install_tools:
        _try_start_docker(root)
        docker_ver, docker_errors = check_docker_daemon()

    if docker_errors:
        errors.extend(docker_errors)
    elif docker_ver:
        print(f"  OK  docker engine {docker_ver}")

    java_25 = find_java_25()
    if java_25 is None and install_tools:
        _install_jdk_25(root)
        java_25 = find_java_25()

    if java_25 is None:
        errors.append(f"JDK 25 is required (pom.xml enforces [25,26)). Install with: {_jdk_install_hint()}")
    else:
        java_home, version_line = java_25
        env["JAVA_HOME"] = str(java_home)
        env["PATH"] = f"{java_home / 'bin'}{os.pathsep}{env.get('PATH', '')}"
        print(f"  OK  JDK 25: {java_home} ({version_line})")

    has_pre_commit = shutil.which("pre-commit", path=env.get("PATH")) is not None
    if not has_pre_commit and install_tools:
        _install_pre_commit(root, env)
        has_pre_commit = shutil.which("pre-commit", path=env.get("PATH")) is not None

    if has_pre_commit:
        print("  OK  pre-commit available")
    else:
        print(
            "  WARN pre-commit not found (recommended for gitleaks secret checks). "
            f"Install via: {_pre_commit_install_hint()}"
        )

    if errors:
        raise BootstrapError("\n".join(f"- {err}" for err in errors))

    return env, has_pre_commit, bash_bin


def load_dotenv(env_path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not env_path.is_file():
        return values
    for raw in env_path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        values[key.strip()] = val.strip().strip('"').strip("'")
    return values


def read_common_release_version(root: Path) -> str:
    parent_pom = root / "build" / "pfos-parent" / "pom.xml"
    tree = ET.parse(parent_pom)
    for elem in tree.getroot().iter():
        if elem.tag.endswith("finance-common.release.version") and elem.text:
            return elem.text.strip()
    raise BootstrapError(f"Could not find <finance-common.release.version> in {parent_pom}")


def run_setup_script(root: Path, bash_bin: str, env: dict[str, str], ci_mode: bool) -> None:
    """Execute tools/setup.sh across macOS, Linux, and Windows Git Bash."""
    script_env = env.copy()
    with tempfile.TemporaryDirectory() as shim_dir:
        if not shutil.which("python3", path=script_env.get("PATH")):
            shim = Path(shim_dir) / "python3"
            py_posix = Path(sys.executable).as_posix()
            shim.write_text(f'#!/usr/bin/env sh\nexec "{py_posix}" "$@"\n', encoding="utf-8")
            shim.chmod(0o755)
            script_env["PATH"] = f"{shim_dir}{os.pathsep}{script_env.get('PATH', '')}"

        cmd = [bash_bin, "tools/setup.sh"] + (["--ci"] if ci_mode else [])
        run_cmd(cmd, cwd=root, env=script_env)


def install_released_common(root: Path, version: str, env: dict[str, str]) -> None:
    """Install released finance-common tag into ~/.m2 if missing or marker-mismatched."""
    if "SNAPSHOT" in version:
        raise BootstrapError(
            f"Refusing to install SNAPSHOT version '{version}'; services require a released tag."
        )

    tag = f"finance-common-v{version}"
    ref_check = subprocess.run(
        ["git", "-C", str(root), "rev-parse", "--verify", f"refs/tags/{tag}^{{commit}}"],
        capture_output=True,
        text=True,
        check=False,
    )
    if ref_check.returncode != 0:
        subprocess.run(
            ["git", "-C", str(root), "fetch", "--no-tags", "origin", f"refs/tags/{tag}:refs/tags/{tag}"],
            capture_output=True,
            text=True,
            check=False,
        )
        ref_check = subprocess.run(
            ["git", "-C", str(root), "rev-parse", "--verify", f"refs/tags/{tag}^{{commit}}"],
            capture_output=True,
            text=True,
            check=False,
        )
    if ref_check.returncode != 0:
        raise BootstrapError(f"Git release tag '{tag}' not found locally or on origin.")

    tag_sha = ref_check.stdout.strip()
    repo_local = Path(env.get("MAVEN_REPO_LOCAL") or (Path.home() / ".m2" / "repository"))
    pfos_dir = repo_local / "com" / "pfos"
    jars = (
        pfos_dir / "finance-common-core" / version / f"finance-common-core-{version}.jar",
        pfos_dir / "finance-common-spring-boot-starter" / version / f"finance-common-spring-boot-starter-{version}.jar",
        pfos_dir / "finance-common-test" / version / f"finance-common-test-{version}.jar",
    )
    marker_file = pfos_dir / f".finance-common-{version}.tag-sha"
    marker_sha = marker_file.read_text(encoding="utf-8").strip() if marker_file.is_file() else ""

    if all(j.is_file() for j in jars) and marker_sha == tag_sha:
        print(f"  OK  finance-common {version} ({tag_sha[:12]}) already installed in {repo_local}")
        return

    print(f"  Installing com.pfos:finance-common:{version} from tag {tag} ({tag_sha[:12]})...")
    with tempfile.TemporaryDirectory() as worktree_dir:
        wt_path = Path(worktree_dir)
        run_cmd(["git", "-C", str(root), "worktree", "add", "--detach", str(wt_path), f"refs/tags/{tag}"], cwd=root)
        try:
            repo_arg = f"-Dmaven.repo.local={repo_local}"
            run_cmd(mvnw_cmd(wt_path, "-N", "-f", "build/pfos-parent/pom.xml", "install", repo_arg), cwd=wt_path, env=env)
            run_cmd(mvnw_cmd(wt_path, "-f", "shared/finance-common/pom.xml", "install", "-DskipTests", repo_arg), cwd=wt_path, env=env)
        finally:
            subprocess.run(
                ["git", "-C", str(root), "worktree", "remove", "--force", str(wt_path)],
                capture_output=True,
                check=False,
            )

    pfos_dir.mkdir(parents=True, exist_ok=True)
    marker_file.write_text(f"{tag_sha}\n", encoding="utf-8")


def find_service_jar(service_dir: Path) -> Path | None:
    target_dir = service_dir / "target"
    if not target_dir.is_dir():
        return None
    excluded = ("-sources.jar", "-javadoc.jar", "-tests.jar", "plain.jar")
    jars = sorted(
        p for p in target_dir.glob("*.jar") if p.is_file() and not p.name.endswith(excluded)
    )
    return jars[0] if jars else None


def discover_maven_services(root: Path) -> list[Path]:
    services_root = root / "services"
    if not services_root.is_dir():
        return []
    return [
        d for d in sorted(services_root.iterdir())
        if d.is_dir() and (d / "pom.xml").is_file()
    ]


def compose_service_name(svc_dir: Path) -> str:
    """Map Maven module directory (e.g. identity-service) to Compose service name (identity)."""
    return svc_dir.name.removesuffix("-service")


def resolve_requested_services(root: Path, raw_names: list[str]) -> tuple[list[Path], list[str]]:
    """Split requested names into discovered Maven service dirs and Compose targets (deduped)."""
    svc_dirs = discover_maven_services(root)
    by_dir = {d.name: d for d in svc_dirs}
    by_compose = {compose_service_name(d): d for d in svc_dirs}

    maven_dirs: list[Path] = []
    compose_targets: list[str] = []
    seen_dirs: set[Path] = set()
    seen_targets: set[str] = set()

    for name in raw_names:
        matched = by_dir.get(name) or by_compose.get(name)
        if matched is not None:
            if matched not in seen_dirs:
                seen_dirs.add(matched)
                maven_dirs.append(matched)
            c_name = compose_service_name(matched)
        else:
            c_name = name
        if c_name not in seen_targets:
            seen_targets.add(c_name)
            compose_targets.append(c_name)

    return maven_dirs, compose_targets


def build_service_images(
    root: Path,
    tag: str,
    env: dict[str, str],
    only_services: set[str] | None = None,
) -> None:
    """Build Docker images for services/* modules cleanly across OSes."""
    dockerfile = root / "deploy" / "docker" / "java-service.Dockerfile"
    if not dockerfile.is_file():
        raise BootstrapError(f"Missing shared Dockerfile: {dockerfile}")

    rev = subprocess.run(
        ["git", "rev-parse", "--short=12", "HEAD"],
        cwd=str(root),
        text=True,
        capture_output=True,
        check=False,
    )
    vcs_ref = rev.stdout.strip() if rev.returncode == 0 and rev.stdout.strip() else "unknown"

    svc_dirs = discover_maven_services(root)
    if not svc_dirs:
        print("  No services/ modules found — skipping image build.")
        return

    built = 0
    for svc_dir in svc_dirs:
        if only_services is not None and svc_dir.name not in only_services:
            continue
        jar_path = find_service_jar(svc_dir)
        if jar_path is None:
            print(f"  Skipping {svc_dir.relative_to(root)} (no runnable jar in target/)")
            continue

        svc = svc_dir.name.lower()
        version = jar_path.stem.removeprefix(f"{svc}-")
        image = f"pfos-{svc}:{tag}"
        jar_rel = jar_path.relative_to(root).as_posix()

        print(f"  Building {image} from {jar_rel}...")
        run_cmd(
            [
                "docker", "buildx", "build", "--load",
                "-f", "deploy/docker/java-service.Dockerfile",
                "--build-arg", f"JAR_PATH={jar_rel}",
                "--build-arg", f"SERVICE_NAME={svc}",
                "--build-arg", f"VERSION={version}",
                "--build-arg", f"VCS_REF={vcs_ref}",
                "-t", image,
                ".",
            ],
            cwd=root,
            env=env,
        )
        built += 1

    if built == 0:
        print("  No matching Java service jars found under services/*/target — nothing built.")


def check_ports(root: Path, expected_bind: str, expected_port: str, env: dict[str, str]) -> None:
    """Enforce that only `edge` publishes a host port on the base compose.yaml."""
    result = run_cmd(
        [*compose_base_cmd(root, include_dev=False), "config", "--format", "json"],
        cwd=root,
        env=env,
        capture=True,
    )
    cfg = json.loads(result.stdout)
    services = cfg.get("services", {})
    bad: list[str] = []
    published_edge = False

    for svc_name, svc_cfg in services.items():
        for port in svc_cfg.get("ports") or []:
            if isinstance(port, dict):
                host_ip = port.get("host_ip") or ""
                host_port = str(port.get("published", ""))
                target = str(port.get("target", ""))
            else:
                host_ip, host_port, target = "", str(port), str(port)
            if svc_name == "edge":
                published_edge = True
                if host_ip != expected_bind or host_port != str(expected_port):
                    bad.append(f"edge: expected {expected_bind}:{expected_port} but found {host_ip}:{host_port}->{target}")
            else:
                bad.append(f"{svc_name}: unexpected published port {host_ip}:{host_port}->{target}")

    if not published_edge:
        bad.append(f"edge: missing required published port {expected_bind}:{expected_port}")

    if bad:
        raise BootstrapError("Port exposure policy failed:\n" + "\n".join(f"  - {item}" for item in bad))

    print(f"  Port check passed: only edge publishes {expected_bind}:{expected_port} -> 8080")


def wait_for_edge_health(bind: str, port: str, timeout_s: int = 30) -> str:
    url = f"http://{bind}:{port}/healthz"
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    deadline = time.monotonic() + timeout_s
    last_err = ""

    while time.monotonic() < deadline:
        try:
            with opener.open(url, timeout=3) as resp:
                body = resp.read().decode("utf-8", errors="replace").strip()
                if resp.status == 200:
                    return f"{url} -> HTTP {resp.status} ({body})"
                last_err = f"HTTP {resp.status}: {body}"
        except (urllib.error.URLError, TimeoutError) as exc:
            last_err = str(exc)
        time.sleep(1)

    raise BootstrapError(f"Edge health check timed out at {url}: {last_err}")


def require_docker_daemon() -> None:
    _, docker_errors = check_docker_daemon()
    if docker_errors:
        raise BootstrapError("\n".join(f"- {err}" for err in docker_errors))


def handle_pass(root: Path, targets: list[str], length: int) -> int:
    if len(targets) != 2 or targets[0] != "generate" or not targets[1]:
        raise BootstrapError(
            'Usage: python3 tools/bootstrap.py pass generate "<ENV_KEY>" --length 12'
        )
    key = targets[1]
    if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", key):
        raise BootstrapError(
            f"Invalid env variable name '{key}'. Use letters, digits, and underscores (starting with a letter or '_')."
        )
    if length < 1:
        raise BootstrapError("--length must be >= 1.")

    alphabet = string.ascii_letters + string.digits + "_-"
    password = "".join(secrets.choice(alphabet) for _ in range(length))

    env_path = root / ".env"
    if not env_path.is_file():
        example = root / ".env.example"
        if example.is_file():
            env_path.write_text(example.read_text(encoding="utf-8"), encoding="utf-8")
        else:
            env_path.write_text("", encoding="utf-8")

    lines = env_path.read_text(encoding="utf-8").splitlines()
    new_entry = f"{key}={password}"
    updated = False
    for idx, line in enumerate(lines):
        if line.strip().startswith(f"{key}="):
            lines[idx] = new_entry
            updated = True
            break
    if not updated:
        lines.append(new_entry)

    env_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f'"{key}": {password}')
    return 0


def handle_down(root: Path) -> int:
    print("\n==> Stopping and removing all PFOS Docker containers and networks (volumes & secrets preserved)")
    require_docker_daemon()
    env = os.environ.copy()
    for key, value in load_dotenv(root / ".env").items():
        env.setdefault(key, value)
    compose = compose_base_cmd(root, include_dev=True, include_sonar=True)
    run_cmd([*compose, "down", "--remove-orphans"], cwd=root, env=env)
    print("\nAll PFOS containers stopped and removed (data volumes and deploy/secrets preserved).")
    return 0


def handle_destroy(root: Path, yes: bool, purge_secrets: bool) -> int:
    print("\n==> Destroying PFOS Docker containers, networks, and persistent data volumes")
    require_docker_daemon()

    if not yes:
        if not sys.stdin.isatty():
            raise BootstrapError(
                "Refusing to destroy volumes non-interactively without `--yes`."
            )
        answer = input(
            "WARNING: This permanently deletes Postgres, Valkey, RabbitMQ, and Caddy volumes.\n"
            + ("It will also delete .env and deploy/secrets/.\n" if purge_secrets else "")
            + "Type 'destroy' to confirm: "
        ).strip()
        if answer != "destroy":
            print("Aborted.")
            return 1

    env = os.environ.copy()
    for key, value in load_dotenv(root / ".env").items():
        env.setdefault(key, value)

    compose = compose_base_cmd(root, include_dev=True, include_sonar=True)
    run_cmd([*compose, "down", "-v", "--remove-orphans"], cwd=root, env=env)

    # Remove locally built pfos-* service images while leaving pinned upstream base images cached.
    images_proc = run_cmd(
        ["docker", "images", "--format", "{{.Repository}}:{{.Tag}}", "--filter", "reference=pfos-*"],
        cwd=root,
        capture=True,
    )
    local_images = [line.strip() for line in images_proc.stdout.splitlines() if line.strip() and "<none>" not in line]
    if local_images:
        run_cmd(["docker", "rmi", *local_images], cwd=root)

    if purge_secrets:
        secrets_dir = root / "deploy" / "secrets"
        env_file = root / ".env"
        if secrets_dir.exists():
            shutil.rmtree(secrets_dir)
            print(f"  Removed {secrets_dir}")
        if env_file.is_file():
            env_file.unlink()
            print(f"  Removed {env_file}")

    run_cmd(["docker", "image", "prune", "-f"], cwd=root)
    print("\nPFOS Docker stack destroyed cleanly.")
    return 0


def prepare_workspace(root: Path, args: argparse.Namespace, total_steps: int) -> dict[str, str]:
    """Run shared prerequisite, git-hook, secret generation, and common-module install steps."""
    auto_install = (not args.no_install) or args.install_tools

    print_step(1, total_steps, f"Checking developer prerequisites ({os_name()})")
    env, has_pre_commit, bash_bin = check_prerequisites(root, install_tools=auto_install)

    print_step(2, total_steps, "Configuring pre-commit secret scanning")
    if args.skip_hooks:
        print("  Skipped (--skip-hooks).")
    elif has_pre_commit:
        run_cmd(["pre-commit", "install"], cwd=root, env=env)
        if args.verify_hooks:
            run_cmd(["pre-commit", "run", "--all-files"], cwd=root, env=env)
    else:
        print("  Skipped (pre-commit binary not installed).")

    print_step(3, total_steps, "Generating local secrets, RabbitMQ definitions, and .env")
    assert bash_bin is not None
    run_setup_script(root, bash_bin, env, ci_mode=args.ci)
    for key, value in load_dotenv(root / ".env").items():
        env.setdefault(key, value)

    print_step(4, total_steps, "Installing released finance-common into ~/.m2")
    common_version = read_common_release_version(root)
    install_released_common(root, common_version, env)
    return env


def next_free_port(preferred: int, reserved: set[int]) -> int:
    """Return `preferred` if unbound on 127.0.0.1 and unreserved, else next free port."""
    port = preferred
    while port < 65535:
        if port not in reserved:
            with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
                if sock.connect_ex(("127.0.0.1", port)) != 0:
                    reserved.add(port)
                    return port
        port += 1
    raise BootstrapError(f"Could not find a free local port starting at {preferred}.")


def run_local_services(
    root: Path,
    svc_dirs: list[Path],
    env: dict[str, str],
    base_port: int,
    offline: bool,
) -> int:
    """Launch one or more services/* Spring Boot apps directly on the host with deploy/secrets/."""
    import threading

    secrets_import = f"optional:configtree:{(root / 'deploy' / 'secrets').as_posix()}/"
    secrets_arg = f"-Dspring-boot.run.arguments=--spring.config.import={secrets_import}"
    base_args = (["-o"] if offline else []) + ["spring-boot:run", secrets_arg]
    reserved: set[int] = set()

    if len(svc_dirs) == 1:
        svc_dir = svc_dirs[0]
        port = next_free_port(base_port, reserved)
        mgmt_port = next_free_port(port + 1, reserved)
        svc_env = env.copy()
        svc_env["SPRING_CONFIG_IMPORT"] = secrets_import
        svc_env["SERVER_PORT"] = str(port)
        svc_env["MANAGEMENT_SERVER_PORT"] = str(mgmt_port)
        print(f"  Starting {svc_dir.name} on http://127.0.0.1:{port} (actuator: {mgmt_port})...")
        run_cmd(mvnw_cmd(root, "-f", f"services/{svc_dir.name}/pom.xml", *base_args), cwd=root, env=svc_env)
        return 0

    procs: list[tuple[Path, subprocess.Popen[str]]] = []
    threads: list[threading.Thread] = []
    print("  Starting multiple local services (Ctrl+C to stop all):")
    try:
        for idx, svc_dir in enumerate(svc_dirs):
            port = next_free_port(base_port + (idx * 10), reserved)
            mgmt_port = next_free_port(port + 1, reserved)
            svc_env = env.copy()
            svc_env["SPRING_CONFIG_IMPORT"] = secrets_import
            svc_env["SERVER_PORT"] = str(port)
            svc_env["MANAGEMENT_SERVER_PORT"] = str(mgmt_port)
            cmd = mvnw_cmd(root, "-f", f"services/{svc_dir.name}/pom.xml", *base_args)
            print(f"    - {svc_dir.name} -> http://127.0.0.1:{port} (actuator: {mgmt_port})")
            proc = subprocess.Popen(
                cmd,
                cwd=str(root),
                env=svc_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
            )
            procs.append((svc_dir, proc))

            def _pump(name: str, stream: object) -> None:
                assert stream is not None
                for line in stream:  # type: ignore[attr-defined]
                    print(f"[{name}] {line}", end="")

            t = threading.Thread(target=_pump, args=(svc_dir.name, proc.stdout), daemon=True)
            t.start()
            threads.append(t)

        exit_code = 0
        while procs:
            for svc_dir, proc in list(procs):
                rc = proc.poll()
                if rc is not None:
                    procs.remove((svc_dir, proc))
                    if rc != 0:
                        print(f"\nService '{svc_dir.name}' exited with code {rc}; stopping remaining services.")
                        exit_code = rc
                        raise KeyboardInterrupt
            time.sleep(0.3)
        return exit_code
    except KeyboardInterrupt:
        print("\nStopping local services...")
        for _, proc in procs:
            if proc.poll() is None:
                proc.terminate()
        for _, proc in procs:
            try:
                proc.wait(timeout=10)
            except subprocess.TimeoutExpired:
                proc.kill()
        return 0
    finally:
        for t in threads:
            t.join(timeout=1)


def handle_dev(root: Path, args: argparse.Namespace) -> int:
    total_steps = 6
    all_svcs = discover_maven_services(root)
    raw_services = [*(args.services or []), *args.targets]
    if raw_services:
        target_dirs, unknown = resolve_requested_services(root, raw_services)
        matched_compose = {compose_service_name(d) for d in target_dirs}
        invalid = [u for u in unknown if u not in matched_compose]
        if invalid:
            available = ", ".join(d.name for d in all_svcs) or "none"
            raise BootstrapError(f"Unknown app service(s): {', '.join(invalid)} (available: {available})")
    else:
        target_dirs = all_svcs

    env = prepare_workspace(root, args, total_steps)

    print_step(5, total_steps, "Exposing Postgres on 127.0.0.1:5432 and freeing host app ports")
    require_docker_daemon()
    compose_dev = compose_base_cmd(root, include_dev=True, include_sonar=False)
    dev_infra = ["postgres", "db-init"] + (["valkey", "rabbitmq"] if args.all_dev_ports else [])
    run_cmd([*compose_dev, "up", "-d", "--wait", *dev_infra], cwd=root, env=env)

    stop_targets = ["edge", *(compose_service_name(d) for d in target_dirs)]
    run_cmd([*compose_dev, "stop", *stop_targets], cwd=root, env=env)
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        if sock.connect_ex(("127.0.0.1", 5432)) != 0:
            raise BootstrapError("Postgres is running but 127.0.0.1:5432 is not reachable from the host.")
    exposed = "Postgres 127.0.0.1:5432" + (" | Valkey 6379 | RabbitMQ 5672/15672" if args.all_dev_ports else "")
    print(f"  OK  {exposed}")

    secrets_import = f"optional:configtree:{(root / 'deploy' / 'secrets').as_posix()}/"
    step_title = "IDE dev configuration ready" if args.ide_only else f"Starting local service(s): {', '.join(d.name for d in target_dirs) or 'none'}"
    print_step(6, total_steps, step_title)
    if args.ide_only or not target_dirs:
        print("  IntelliJ / IDE Run Configuration:")
        print(f"    Program arguments : --spring.config.import={secrets_import}")
        print("    Datasource        : jdbc:postgresql://127.0.0.1:5432/pfos")
        print(f"    JAVA_HOME         : {env['JAVA_HOME']}")
        for svc_dir in target_dirs:
            print(f"    Run {svc_dir.name:<18}: {mvnw_cmd(root, '-f', f'services/{svc_dir.name}/pom.xml', 'spring-boot:run', f'-Dspring-boot.run.arguments=--spring.config.import={secrets_import}')[0]} ...")
        return 0

    return run_local_services(root, target_dirs, env, base_port=args.port, offline=args.offline)


def handle_up(root: Path, args: argparse.Namespace) -> int:
    if args.check_only:
        print_step(1, 1, f"Checking developer prerequisites ({os_name()})")
        check_prerequisites(root, install_tools=args.install_tools)
        env_present = (root / ".env").is_file()
        secrets_present = (root / "deploy" / "secrets").is_dir()
        print(f"  INFO .env present: {env_present}, deploy/secrets present: {secrets_present}")
        print("\nPreflight passed.")
        return 0

    total_steps = 7 if args.no_start else 8
    raw_services = [*(args.services or []), *args.targets]
    maven_dirs, compose_targets = resolve_requested_services(root, raw_services) if raw_services else (discover_maven_services(root), [])

    env = prepare_workspace(root, args, total_steps)
    pfos_version = env.get("PFOS_VERSION", "0.1.0-dev")
    edge_bind = env.get("EDGE_BIND", "127.0.0.1")
    edge_port = env.get("EDGE_PORT", "8080")

    print_step(5, total_steps, "Building and verifying Maven modules")
    mvn_args = (["-o"] if args.offline else []) + (["package", "-DskipTests"] if args.skip_tests else ["verify"])
    if not args.skip_tests:
        common_args = (["-o"] if args.offline else []) + ["-f", "shared/finance-common/pom.xml", "verify"]
        run_cmd(mvnw_cmd(root, *common_args), cwd=root, env=env)
    if raw_services:
        if maven_dirs:
            modules_arg = ",".join(d.relative_to(root).as_posix() for d in maven_dirs)
            run_cmd(mvnw_cmd(root, *mvn_args, "-pl", modules_arg, "-am"), cwd=root, env=env)
        else:
            print("  Skipped Maven app build (selected targets are infra-only).")
    else:
        run_cmd(mvnw_cmd(root, *mvn_args), cwd=root, env=env)

    print_step(6, total_steps, f"Building service Docker images (tag: {pfos_version})")
    if raw_services and not maven_dirs:
        print("  Skipped Docker app image build (selected targets are infra-only).")
    else:
        only = {d.name for d in maven_dirs} if raw_services else None
        build_service_images(root, pfos_version, env, only_services=only)

    print_step(7, total_steps, "Verifying port exposure policy")
    check_ports(root, edge_bind, edge_port, env)

    if not args.no_start:
        include_sonar = not args.skip_sonar and (not raw_services or "sonarqube" in compose_targets)
        files = ["compose.yaml"]
        if args.dev_ports:
            files.append("compose.dev.yaml")
        if include_sonar and (root / COMPOSE_SONAR).is_file():
            files.append("compose.sonar.yaml")
        target_label = ", ".join(compose_targets) if compose_targets else "all containers"
        print_step(8, total_steps, f"Starting Compose ({target_label} via {' + '.join(files)})")
        compose_base = compose_base_cmd(
            root, include_dev=args.dev_ports, include_sonar=include_sonar
        )
        run_cmd([*compose_base, "up", "-d", "--wait", *compose_targets], cwd=root, env=env)
        if not compose_targets or "edge" in compose_targets:
            edge_status = wait_for_edge_health(edge_bind, edge_port)
            print(f"  OK  {edge_status}")
        run_cmd([*compose_base, "ps", "-a"], cwd=root, env=env)

    print("\nPFOS local environment is ready.")
    if not compose_targets or "edge" in compose_targets:
        print(f"  Edge URL   : http://{edge_bind}:{edge_port}/healthz")
    app_names = ", ".join(compose_service_name(d) for d in maven_dirs) or "none"
    print(f"  Services   : {app_names}")
    if not args.no_start and not args.skip_sonar and (root / COMPOSE_SONAR).is_file() and (not compose_targets or "sonarqube" in compose_targets):
        print("  SonarQube  : http://127.0.0.1:9000 (run `./tools/sonar-local.sh` after creating token in .env.sonar)")
    print(f"  JAVA_HOME  : {env['JAVA_HOME']}")
    if args.dev_ports:
        print("  Dev Ports  : Postgres 127.0.0.1:5432 | Valkey 6379 | RabbitMQ 5672 / UI 15672")
    print("  Lifecycle  : python3 tools/bootstrap.py [up | dev | down | destroy --yes]")
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Cross-platform one-click developer setup & Compose lifecycle tool for PFOS (macOS, Linux, Windows)."
    )
    parser.add_argument(
        "command",
        nargs="?",
        default="up",
        choices=("up", "dev", "down", "destroy", "pass"),
        help="Lifecycle command: 'up' (default: full setup + Docker stack), 'dev' (expose Postgres 5432 + run service(s) locally / prepare IDE), 'down' (stop containers, keep volumes), 'destroy' (wipe containers, networks, and data volumes), or 'pass' (generate password into .env).",
    )
    parser.add_argument("targets", nargs="*", help="[up/dev] Optional service names (e.g. identity or identity-service); [pass] 'generate' and ENV_KEY.")
    parser.add_argument("--services", nargs="+", help="[up/dev] Specific service(s) to build and start (e.g. --services identity).")
    parser.add_argument("--ide-only", action="store_true", help="[dev] Start Postgres on 127.0.0.1:5432, stop conflicting Docker edge/app containers, and print IDE Run args without starting Maven.")
    parser.add_argument("--all-dev-ports", action="store_true", help="[dev] Also start Valkey (6379) and RabbitMQ (5672/15672) on localhost.")
    parser.add_argument("--port", type=int, default=8080, help="[dev] Base server port for local service launch (default: 8080).")
    parser.add_argument("--length", type=int, default=24, help="[pass] Length of generated password (default: 24).")
    parser.add_argument("--check-only", action="store_true", help="[up] Run prerequisite checks only without building or starting Docker.")
    parser.add_argument("--install-tools", action="store_true", help="[up/dev] Explicitly enable missing tool installation (enabled by default).")
    parser.add_argument("--no-install", action="store_true", help="[up/dev] Do not auto-install missing system tools; check and fail if absent.")
    parser.add_argument("--skip-hooks", action="store_true", help="[up/dev] Skip installing the pre-commit git hook.")
    parser.add_argument("--verify-hooks", action="store_true", help="[up/dev] Run `pre-commit run --all-files` after installing the hook.")
    parser.add_argument("--skip-tests", action="store_true", help="[up] Package with `-DskipTests` instead of running `mvnw verify`.")
    parser.add_argument("--offline", action="store_true", help="[up/dev] Pass `-o` to Maven Wrapper (for environments with ~/.m2 already populated).")
    parser.add_argument("--no-start", action="store_true", help="[up] Build artifacts and images without starting Docker containers.")
    parser.add_argument("--dev-ports", action="store_true", help="[up] Layer deploy/compose/compose.dev.yaml to expose Postgres/Valkey/RabbitMQ on 127.0.0.1 for local IDE runs.")
    parser.add_argument("--skip-sonar", action="store_true", help="[up] Skip starting local SonarQube from deploy/compose/compose.sonar.yaml.")
    parser.add_argument("--ci", action="store_true", help="[up/dev] Forward `--ci` to tools/setup.sh (suppress host laptop warnings).")
    parser.add_argument("--yes", action="store_true", help="[destroy] Skip interactive confirmation prompt before deleting data volumes.")
    parser.add_argument("--purge-secrets", action="store_true", help="[destroy] Also delete generated deploy/secrets/ and .env.")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    root = Path(__file__).resolve().parent.parent

    for required in (
        root / "build" / "pfos-parent" / "pom.xml",
        root / COMPOSE_MAIN,
        root / "tools" / "setup.sh",
    ):
        if not required.is_file():
            print(f"ERROR: Expected repo file missing: {required}", file=sys.stderr)
            return 1

    try:
        if args.command == "pass":
            return handle_pass(root, args.targets, args.length)
        if args.command == "dev":
            return handle_dev(root, args)
        if args.command == "down":
            return handle_down(root)
        if args.command == "destroy":
            return handle_destroy(root, yes=args.yes, purge_secrets=args.purge_secrets)
        return handle_up(root, args)
    except BootstrapError as exc:
        print(f"\nBOOTSTRAP FAILED:\n{exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
