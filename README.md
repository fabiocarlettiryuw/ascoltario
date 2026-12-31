# <img src="docs/icona.svg" width="40" alt=""> Ascoltario

**L'app Android che ti porta alla frase, non solo al video.** Scrivi una parola e Ascoltario trova il punto in cui viene detta, la evidenzia e fa partire il video da lì.

*Read this page in [English](README.en.md).*

![Bozze grafiche delle quattro schermate](docs/schermate.png)

## Scarica

**[Scarica l'APK di Ascoltario 0.2.3](https://github.com/fabiocarlettiryuw/ascoltario/releases/download/v0.2.3/ascoltario-0.2.3.apk)** (14 MB, Android 6 o successivo)

Apri il file sul telefono e autorizza il browser a installare app. È una versione di prova: note e impronta SHA-256 sono nella [pagina della release](https://github.com/fabiocarlettiryuw/ascoltario/releases/tag/v0.2.3).

### Con gli aggiornamenti automatici

- **F-Droid:** apri [il catalogo](https://fabiocarlettiryuw.github.io/fdroid/) dal telefono e tocca "Aggiungi a F-Droid". È un catalogo mio, non quello ufficiale.
- **Obtainium:** tocca "Aggiungi app" e incolla `https://github.com/fabiocarlettiryuw/ascoltario`.

## Perché è diversa

I lettori video aiutano a guardare. Ascoltario aiuta a imparare da ciò che guardi.

- **Cerchi dentro il parlato.** In una lezione di un'ora trovi subito dove si parla di "porte aperte". Riconosce anche le frasi divise tra due sottotitoli e ignora accenti e maiuscole.
- **Il testo segue la voce.** La trascrizione scorre con il video. Tocca una riga e il video salta lì.
- **Gli appunti ricordano il minuto.** Ogni nota riapre il video nel punto giusto. Li esporti in Markdown, con i link al minuto.
- **I video diventano un corso.** Un percorso mette in ordine lezioni di canali e siti diversi e tiene il conto di quelle completate.
- **Un insegnante lo condivide con la classe.** Il percorso è un piccolo file: contiene titoli e link, mai appunti o avanzamento di chi lo manda.
- **C'è anche la radio.** Migliaia di emittenti in diretta, da esplorare per Paese e genere, con le preferite, lo spegnimento a tempo e gli appunti con data e ora.
- **Studi anche senza rete.** I video di PeerTube e media.ccc.de si salvano nel telefono, interi o solo audio, con il parlato in cui cercare quando ci sono i sottotitoli.
- **Niente che ti trascini altrove.** Nessuno Short, nessun flusso infinito, nessun video consigliato.

Funziona con YouTube, PeerTube e media.ccc.de, senza account. Continua in secondo piano, ha la modalità solo audio e gira da Android 6 in poi, quindi anche su telefoni che altri hanno smesso di usare.

### Ascoltario o NewPipe?

Fanno mestieri diversi. Ascoltario usa NewPipeExtractor, la libreria nata con NewPipe, e deve molto a quel progetto.

| | Ascoltario 0.2 | NewPipe 0.29 |
|---|---|---|
| Ricerca nel parlato | Sì | No |
| Trascrizione che segue il video | Sì | No |
| Appunti legati al minuto | Sì, con esportazione | No |
| Raccolte di video | Percorsi con lezioni completate | Playlist |
| Radio in diretta | Sì | No |
| Iscrizioni ai canali | No | Sì |
| Scaricare video | No | Sì |

Se cerchi un lettore completo, NewPipe è la scelta giusta. Se vuoi studiare, prova Ascoltario.

## Riservatezza

Non c'è un account e l'app non raccoglie statistiche. Appunti, percorsi e avanzamento restano nel telefono e non entrano nel backup di Android. Le uniche connessioni sono verso i siti e le radio che scegli, che vedono il tuo indirizzo IP come con un browser. Se cerchi una radio, le parole che scrivi e il Paese e il genere che scegli vanno a [Radio Browser](https://www.radio-browser.info), un elenco libero e senza account.

## Compilare

Su Ubuntu LTS:

```
./scripts/1-prepara-ubuntu.sh
./scripts/2-crea-apk.sh
```

I dettagli sono in [docs/ubuntu.md](docs/ubuntu.md).

## Se YouTube smette di funzionare

I video arrivano tramite [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). Quando esce una versione nuova, aggiorna `extractor` in `gradle/libs.versions.toml` e ricompila. YouTube offre ogni video in più formati e ne blocca alcuni dopo il primo minuto: Ascoltario parte da quello che arriva fino in fondo (HLS) e, se viene rifiutato, prova l'altro. Non usa i token di verifica di YouTube, quindi certi video possono comunque non partire.

## I video offline

"Tieni offline" compare solo per PeerTube e media.ccc.de, che prevedono lo scaricamento. Su PeerTube si rispetta la scelta di chi pubblica. Per YouTube la funzione non c'è, di proposito. I file restano in una cartella privata di Ascoltario: se disinstalli l'app vengono eliminati. Anche se puoi scaricarlo, un video resta del suo autore: prima di ridistribuirlo controlla la licenza.

## Le radio

"Esplora" usa Radio Browser, compilato dagli utenti: l'app mostra solo le radio che risultano attive e in `https`. Le radio consigliate, provate una per una, sono in `app/src/main/assets/radio.json`. Le emittenti cambiano indirizzo senza avvisare: `./scripts/verifica-radio.py` controlla che rispondano ancora. Ascoltario apre solo flussi `https` e non registra nulla.

## Da sapere

Guardare YouTube con un'app non ufficiale va contro i suoi termini di servizio, e i creatori non guadagnano da queste visualizzazioni. Ascoltario non è collegato a YouTube, Google, PeerTube, al CCC, a NewPipe o alle radio in elenco. Nomi e programmi appartengono alle rispettive emittenti.

## Licenza

GPL-3.0-or-later. Il testo completo è in [LICENSE](LICENSE).
