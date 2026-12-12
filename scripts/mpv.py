"""Baja libmpv (el reproductor del programa de Windows) y la deja donde la empaqueta :escritorio.

La compilación es la oficial para Windows que enlaza mpv.io (shinchiro/mpv-winbuild-cmake en GitHub), fijada a la
versión de `escritorio/mpv.properties` y comprobada con su SHA-256: si no coincide, no se usa. Se descomprime con el
`tar` de Windows (lee 7z). Deja `escritorio/recursos-app/windows/libmpv-2.dll`. Licencia: ver NOTICE.md.

Uso: python -I scripts/mpv.py
"""
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CONFIG = os.path.join(ROOT, "escritorio", "mpv.properties")
DESTINO = os.path.join(ROOT, "escritorio", "recursos-app", "windows")
CACHE = os.path.join(ROOT, "build", "mpv")
TAR = os.path.join(os.environ.get("SystemRoot", r"C:\Windows"), "System32", "tar.exe")


def leer_config():
    valores = {}
    with open(CONFIG, encoding="utf-8") as f:
        for linea in f:
            linea = linea.strip()
            if linea and not linea.startswith("#") and "=" in linea:
                k, v = linea.split("=", 1)
                valores[k.strip()] = v.strip()
    return valores


def suma(ruta):
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        for trozo in iter(lambda: f.read(1 << 20), b""):
            h.update(trozo)
    return h.hexdigest()


def main():
    c = leer_config()
    nombre, esperada = c["archivo"], c["sha256"].lower()
    url = f"https://github.com/shinchiro/mpv-winbuild-cmake/releases/download/{c['version']}/{nombre}"
    dll = os.path.join(DESTINO, "libmpv-2.dll")
    marca = os.path.join(DESTINO, "mpv-version.txt")
    if os.path.exists(dll) and os.path.exists(marca):
        with open(marca, encoding="utf-8") as f:
            if f.read().strip() == nombre:
                print(f"libmpv ya está ({nombre}).")
                return 0
    os.makedirs(CACHE, exist_ok=True)
    archivo = os.path.join(CACHE, nombre)
    if not os.path.exists(archivo) or suma(archivo) != esperada:
        print(f"Bajando {nombre}…")
        with urllib.request.urlopen(url) as r, open(archivo + ".part", "wb") as f:
            shutil.copyfileobj(r, f)
        os.replace(archivo + ".part", archivo)
    if suma(archivo) != esperada:
        os.remove(archivo)
        sys.exit("La suma SHA-256 no coincide: no se usa.")
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([TAR, "-xf", archivo, "-C", tmp], check=True)
        origen = os.path.join(tmp, "libmpv-2.dll")
        if not os.path.exists(origen):
            sys.exit("El archivo no trae libmpv-2.dll.")
        os.makedirs(DESTINO, exist_ok=True)
        shutil.copyfile(origen, dll)
    with open(marca, "w", encoding="utf-8", newline="\n") as f:
        f.write(nombre + "\n")
    print(f"libmpv lista en escritorio/recursos-app/windows ({os.path.getsize(dll) // 1_000_000} MB).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
