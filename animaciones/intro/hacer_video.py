"""Hace los videos de la intro: dibuja los cuadros con Edge, crea el sonido (propio) y une todo con ffmpeg."""
import base64, os, re, shutil, subprocess, sys, tempfile, wave
from pathlib import Path
import numpy as np

AQUI = Path(__file__).resolve().parent
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
DUR, FPS, SR = 5.0, 30, 44100


def sonido(destino):
    """Campanitas y burbujas sintetizadas aquí mismo (no es música de ninguna consola)."""
    pista = np.zeros(int(SR * DUR))

    def poner(cuando, onda):
        i = int(cuando * SR)
        j = min(len(pista), i + len(onda))
        pista[i:j] += onda[: j - i]

    def campana(f, dur, vol):
        t = np.arange(int(SR * dur)) / SR
        o = np.sin(2 * np.pi * f * t) + .28 * np.sin(2 * np.pi * f * 2 * t) * np.exp(-t * 6) + .10 * np.sin(2 * np.pi * f * 3.01 * t) * np.exp(-t * 11)
        return vol * o * np.minimum(1, t / .008) * np.exp(-t * 3.6 / dur * 1.3) * np.minimum(1, (dur - t) / .05)

    def burbuja(f0, f1, dur, vol):
        t = np.arange(int(SR * dur)) / SR
        f = f0 + (f1 - f0) * (t / dur)
        return vol * np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * np.minimum(1, t / dur)) ** 1.5

    # las tres piezas de la N: tres notas que suben
    for cuando, f in ((.34, 392.0), (.50, 493.9), (.70, 587.3)):
        poner(cuando, burbuja(f * .75, f, .20, .22))
    # la N queda armada: acorde brillante, tocado en abanico
    for k, f in enumerate((523.3, 659.3, 784.0, 987.8, 1174.7)):
        poner(1.15 + k * .045, campana(f, 1.7, .15))
    poner(1.15, campana(130.8, 1.9, .16))
    # una gotita por cada letra
    for i in range(7):
        poner(1.84 + i * .085 + (.08 if i > 4 else 0), burbuja(700 + i * 70, 1000 + i * 90, .09, .10))
    # el toque de la manito
    poner(3.45, burbuja(900, 1500, .08, .26))
    poner(3.49, campana(1568.0, .6, .12))
    # los cuadros del menú que aparecen
    for k, f in enumerate((523.3, 587.3, 659.3, 784.0, 880.0, 1046.5)):
        poner(3.84 + k * .075, campana(f, .55, .09))
    # un eco suave para que suene amplio
    for retardo, g in ((.11, .22), (.23, .11)):
        n = int(SR * retardo)
        pista[n:] += g * pista[:-n].copy()
    pista *= .80 / max(1e-9, np.abs(pista).max())
    pista[-int(SR * .25):] *= np.linspace(1, 0, int(SR * .25))
    with wave.open(str(destino), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((pista * 32767).astype(np.int16).tobytes())


def video(nombre, oscuro, tmp):
    cuadros = tmp / nombre
    cuadros.mkdir()
    url = (AQUI / "intro.html").as_uri() + "?cuadros=1" + ("&oscuro=1" if oscuro else "")
    salida = subprocess.run([EDGE, "--headless=new", "--hide-scrollbars", f"--user-data-dir={tmp / ('edge_' + nombre)}",                # un perfil por video: si no, se estorban
                             "--virtual-time-budget=120000", "--dump-dom", url],
                            capture_output=True, timeout=500).stdout.decode("utf-8", "replace")
    m = re.search(r'<pre id="salida"[^>]*>(.*?)</pre>', salida, re.S)
    if not m:
        sys.exit("Edge no devolvio los cuadros (%d letras)" % len(salida))
    partes = m.group(1).split()
    if len(partes) != int(DUR * FPS):
        sys.exit("faltan cuadros: %d" % len(partes))
    for i, p in enumerate(partes):
        (cuadros / f"{i:04d}.jpg").write_bytes(base64.b64decode(p))
    destino = AQUI / f"{nombre}.mp4"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", str(FPS), "-i", str(cuadros / "%04d.jpg"), "-i", str(tmp / "sonido.wav"),
                    "-c:v", "libx264", "-profile:v", "high", "-pix_fmt", "yuv420p", "-crf", "19", "-preset", "slow",
                    "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", "-t", str(DUR), str(destino)], check=True)
    print("LISTO", destino, f"{destino.stat().st_size / 1024:.0f} KB")


tmp = Path(tempfile.mkdtemp(prefix="intro_novax_"))
try:
    sonido(tmp / "sonido.wav")
    video("intro_novax_clara", False, tmp)
    video("intro_novax_oscura", True, tmp)
finally:
    shutil.rmtree(tmp, ignore_errors=True)
