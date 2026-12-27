import os
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
mac = sys.platform == "darwin"
output = root / "target" / "editor"
name = "Desktop Cat Editor" if mac else "desktop-cat-editor"
subprocess.run([
    sys.executable, "-m", "PyInstaller", "--noconfirm", "--windowed",
    "--onedir" if mac else "--onefile", "--name", name,
    "--distpath", str(output), "--workpath", str(output / "work"),
    "--specpath", str(output), "--hidden-import", "_cffi_backend",
    "--add-data", f"{root / 'assets'}{os.pathsep}assets",
    "--add-data", f"{root / 'android/res/values/interface.xml'}{os.pathsep}android/res/values",
    str(root / "editor/editor.py"),
], check=True)
if mac:
    app = output / (name + ".app")
    subprocess.run(["codesign", "--force", "--deep", "--sign", "-", str(app)], check=True)
    subprocess.run(["ditto", "-c", "-k", "--sequesterRsrc", "--keepParent", str(app),
                    str(output / "desktop-cat-editor-macos.zip")], check=True)
