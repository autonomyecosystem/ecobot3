from pathlib import Path
import subprocess
import sys

Import("env")

project_dir = Path(env.subst("$PROJECT_DIR"))
generator = project_dir / "tools" / "generate_web_assets.py"
assets = project_dir / "assets"
out = project_dir / "src" / "web_assets.h"

cmd = [sys.executable, str(generator), "--src", str(assets), "--out", str(out)]
print("[prebuild] generating WebUI assets")
subprocess.check_call(cmd, cwd=str(project_dir))
