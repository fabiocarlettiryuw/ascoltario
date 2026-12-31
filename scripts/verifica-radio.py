#!/usr/bin/env python3
"""Controlla che le radio comprese nell'app rispondano davvero.

  ./scripts/verifica-radio.py           prova tutte le radio
  ./scripts/verifica-radio.py --togli   toglie dall'elenco quelle che non funzionano
"""
import json
import pathlib
import re
import sys
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

LIST = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/radio.json"
AGENT = "Ascoltario (+https://github.com/fabiocarlettiryuw/ascoltario)"
ENOUGH = 32 * 1024


class SecureOnly(urllib.request.HTTPRedirectHandler):
    """L'app non segue i rinvii da https a http: qui vale la stessa regola."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.startswith("https://"):
            raise OSError("rinvia a un indirizzo http, non cifrato")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


opener = urllib.request.build_opener(SecureOnly)


def get(url, size):
    request = urllib.request.Request(url, headers={"User-Agent": AGENT})
    with opener.open(request, timeout=15) as answer:
        data = b""
        while len(data) < size:
            piece = answer.read(min(4096, size - len(data)))
            if not piece:
                break
            data += piece
        return answer.headers.get_content_type(), data, answer.url


def check(station):
    url = station["url"]
    try:
        if re.search(r"\.(pls|m3u)$", urllib.parse.urlsplit(url).path, re.I):
            text = get(url, 65536)[1].decode("utf-8", "replace")
            found = re.search(r"^(?:File\d+\s*=\s*)?(https://\S+)", text, re.I | re.M)
            if not found:
                return "la playlist non contiene un flusso https"
            url = found[1]
        kind, data, url = get(url, ENOUGH)
        depth = 0
        while data.startswith(b"#EXTM3U"):
            lines = [l.strip() for l in data.decode("utf-8", "replace").splitlines()]
            parts = [l for l in lines if l and not l.startswith("#")]
            if not parts or depth == 3:
                return "la diretta HLS è vuota"
            kind, data, url = get(urllib.parse.urljoin(url, parts[-1]), ENOUGH)
            depth += 1
        if kind.startswith("text/"):
            return f"risponde con una pagina ({kind}), non con audio"
        if len(data) < 1024:
            return "si collega ma non manda audio"
        return None
    except Exception as error:  # qualunque motivo, la radio non è ascoltabile
        return str(error) or type(error).__name__


def main():
    stations = json.loads(LIST.read_text("utf-8"))
    with ThreadPoolExecutor(8) as pool:
        problems = list(pool.map(check, stations))
    for station, problem in zip(stations, problems):
        print(f"{'NO' if problem else 'OK'}  {station['name']}" + (f": {problem}" if problem else ""))
    good = [s for s, p in zip(stations, problems) if not p]
    print(f"\nFunzionano {len(good)} radio su {len(stations)}.")
    if len(good) == len(stations):
        return 0
    if "--togli" not in sys.argv:
        print("Per togliere le altre dall'elenco: ./scripts/verifica-radio.py --togli")
        return 1
    if not good:
        print("Non risponde nessuna radio: controlla la rete. L'elenco resta com'è.")
        return 1
    rows = ",\n".join("  " + json.dumps(s, ensure_ascii=False) for s in good)
    LIST.write_text(f"[\n{rows}\n]\n", "utf-8")
    print("Ho tolto le altre dall'elenco.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
