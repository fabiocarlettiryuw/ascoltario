# Compilare e pubblicare da Ubuntu LTS

Tutto si fa da terminale, anche in SSH. Servono circa 6 GB liberi e un processore x86_64.

## 1. Preparare il computer

```
./scripts/1-prepara-ubuntu.sh
```

Installa il JDK 21 con apt e gli strumenti dell'SDK in `~/Android/Sdk`, dopo averne controllato l'impronta. Poi ti mostra le licenze di Google da accettare.

## 2. Creare l'APK

```
./scripts/2-crea-apk.sh
```

La prima volta scarica le librerie e crea la chiave di firma in `~/.config/ascoltario`. Fai subito una copia di quella cartella: senza la chiave non si possono pubblicare aggiornamenti installabili.

L'APK finisce in `dist/`.

## 3. Provarlo sul telefono

Con il cavo USB: attiva le Opzioni sviluppatore, poi Debug USB.

```
~/Android/Sdk/platform-tools/adb devices
~/Android/Sdk/platform-tools/adb install -r dist/ascoltario-0.1.0.apk
```

Senza cavo, se telefono e computer sono sulla stessa rete: in Opzioni sviluppatore apri Debug wireless, tocca "Accoppia dispositivo con codice" e usa gli indirizzi mostrati dal telefono. Quello per l'accoppiamento ha una porta diversa da quello per la connessione.

```
~/Android/Sdk/platform-tools/adb pair INDIRIZZO:PORTA_ACCOPPIAMENTO
~/Android/Sdk/platform-tools/adb connect INDIRIZZO:PORTA_CONNESSIONE
~/Android/Sdk/platform-tools/adb install -r dist/ascoltario-0.1.0.apk
```

Per vedere gli errori mentre provi:

```
~/Android/Sdk/platform-tools/adb logcat -s Ascoltario SourceBuilder LibraryStore AndroidRuntime
```

### Nell'emulatore

Funziona anche da SSH. La prima volta si crea il telefono virtuale, che scarica circa 2 GB:

```
~/Android/Sdk/cmdline-tools/latest/bin/android --sdk=$HOME/Android/Sdk emulator create
```

Poi, dopo ogni compilazione:

```
./scripts/prova-emulatore.sh
```

La finestra si apre sullo schermo di questo computer. Con `senza-finestra` in fondo al comando non si apre nulla, e il telefono si guarda da un altro computer con scrcpy attraverso SSH.

## 4. Pubblicare su GitHub

```
./scripts/3-pubblica-github.sh
```

Mostra cosa sta per pubblicare e chiede conferma. Se rispondi `si`, crea il commit e il tag `v0.1.0`, il progetto pubblico e la release con l'APK e la sua impronta.

## Versioni successive

In `app/build.gradle.kts` aumenta `versionCode` di 1 e aggiorna `versionName`. Scrivi le novità in `docs/note-VERSIONE.md`, poi ripeti i passi 2, 3 e 4.
