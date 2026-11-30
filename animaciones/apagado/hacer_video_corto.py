"""Videos del apagado en lineas geometricas: cuadros con Edge y el sonido del apagado de la caja."""
import base64, re, shutil, subprocess, sys, tempfile
from pathlib import Path

AQUI = Path(__file__).resolve().parent
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
DUR, FPS = 4.2, 30
CAJA = AQUI / "sonido_caja.m4a"          # el sonido del apagado de NOVA X (caja)


def sonido(destino):
    """El sonido de la caja, completo, apretado por tramos sin cambiarle el tono (los golpes caen donde en el video)."""
    tramos = [(0.0, 3.05, 2.2), (3.05, 4.76, 1.2), (4.76, 5.6, 0.8)]          # desde, hasta, cuanto dura ahora
    partes, nombres = [], ""
    for n, (a, b, nuevo) in enumerate(tramos):
        partes.append(f"[0:a]atrim={a}:{b},asetpts=PTS-STARTPTS,atempo={(b - a) / nuevo:.5f},apad,atrim=0:{nuevo},"
                      f"afade=t=in:d=0.008,afade=t=out:st={nuevo - 0.008:.3f}:d=0.008[p{n}]")
        nombres += f"[p{n}]"
    filtro = ";".join(partes) + f";{nombres}concat=n={len(tramos)}:v=0:a=1[s]"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(CAJA), "-filter_complex", filtro, "-map", "[s]",
                    "-c:a", "pcm_s16le", str(destino)], check=True)


def video(nombre, oscuro, tmp):
    cuadros = tmp / nombre
    cuadros.mkdir()
    url = (AQUI / "linea_corto.html").as_uri() + "?cuadros=1&oscuro=" + ("1" if oscuro else "0")
    salida = subprocess.run([EDGE, "--headless=new", "--hide-scrollbars", f"--user-data-dir={tmp / ('edge_' + nombre)}",
                             "--virtual-time-budget=180000", "--dump-dom", url],
                            capture_output=True, timeout=400).stdout.decode("utf-8", "replace")
    m = re.search(r'<pre id="salida"[^>]*>(.*?)</pre>', salida, re.S)
    if not m:
        sys.exit("Edge no devolvio los cuadros (%d letras)" % len(salida))
    partes = m.group(1).split()
    if len(partes) != round(DUR * FPS):
        sys.exit("faltan cuadros: %d" % len(partes))
    for i, p in enumerate(partes):
        (cuadros / f"{i:04d}.jpg").write_bytes(base64.b64decode(p))
    destino = AQUI / f"{nombre}.mp4"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", str(FPS), "-i", str(cuadros / "%04d.jpg"), "-i", str(tmp / "sonido.wav"),
                    "-c:v", "libx264", "-profile:v", "high", "-pix_fmt", "yuv420p", "-crf", "20", "-preset", "slow",
                    "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", "-t", str(DUR), str(destino)], check=True)
    print("LISTO", destino, f"{destino.stat().st_size / 1024:.0f} KB")


tmp = Path(tempfile.mkdtemp(prefix="corto_novax_"))
try:
    sonido(tmp / "sonido.wav")
    video("apagado_corto_oscuro", True, tmp)
    video("apagado_corto_claro", False, tmp)
finally:
    shutil.rmtree(tmp, ignore_errors=True)
