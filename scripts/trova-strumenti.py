"""Dal catalogo dell'SDK stampa file e impronta dei "Command line tools" per Linux."""
import re
import sys
import xml.etree.ElementTree as ET


def main():
    root = ET.parse(sys.argv[1]).getroot()
    for package in root.iter("remotePackage"):
        if package.get("path") != "cmdline-tools;latest":
            continue
        for archive in package.iter("archive"):
            if archive.findtext("host-os") != "linux":
                continue
            url = archive.findtext("complete/url", "")
            checksum = archive.findtext("complete/checksum", "")
            if re.fullmatch(r"[A-Za-z0-9._-]+\.zip", url) and re.fullmatch(r"[0-9a-f]+", checksum):
                print(url, checksum)
                return
    sys.exit("Strumenti per Linux non trovati nel catalogo.")


main()
