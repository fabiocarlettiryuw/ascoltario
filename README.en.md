# <img src="docs/icona.svg" width="40" alt=""> Ascoltario

**The Android app that takes you to the sentence, not just the video.** Type a word and Ascoltario finds where it is spoken, highlights it and starts the video from there.

*Leggi questa pagina in [italiano](README.md).*

![Design mockups of the four screens, in Italian](docs/schermate.png)

The app's menus and buttons are in Italian only for now. Search works on the subtitles of the video, whatever their language.

## Download

**[Download the Ascoltario 0.2.3 APK](https://github.com/fabiocarlettiryuw/ascoltario/releases/download/v0.2.3/ascoltario-0.2.3.apk)** (14 MB, Android 6 or later)

Open the file on your phone and allow the browser to install apps. This is a test version: the notes and the SHA-256 checksum are on the [release page](https://github.com/fabiocarlettiryuw/ascoltario/releases/tag/v0.2.3), in Italian.

### With automatic updates

- **F-Droid:** open [the catalogue](https://fabiocarlettiryuw.github.io/fdroid/) on your phone and tap "Aggiungi a F-Droid" (Add to F-Droid). It is my own catalogue, not the official one.
- **Obtainium:** tap "Add App" and paste `https://github.com/fabiocarlettiryuw/ascoltario`.

## Why it is different

Video players help you watch. Ascoltario helps you learn from what you watch.

- **Search inside speech.** In an hour-long lecture you go straight to the part about "open ports". It also finds phrases split across two subtitles, and ignores accents and capital letters.
- **The text follows the voice.** The transcript scrolls along with the video. Tap a line and the video jumps there.
- **Notes remember the minute.** Each note reopens the video at the right point. You can export them to Markdown, with links to the exact time.
- **Videos become a course.** A learning path puts lessons from different channels and sites in order, and keeps track of the ones you have finished.
- **Teachers can share it with a class.** A path is a small file: it holds titles and links, never the sender's notes or progress.
- **Live radio too.** Thousands of stations to explore by country and genre, with favourites, a sleep timer and notes that keep date and time.
- **Study offline.** Videos from PeerTube and media.ccc.de can be kept on the phone, in full or audio only, with searchable speech when they have subtitles. PeerTube publishers can turn this off, and YouTube is left out on purpose.
- **Nothing to drag you elsewhere.** No Shorts, no endless feed, no recommended videos.

It works with YouTube, PeerTube and media.ccc.de, without an account. It keeps playing in the background, has an audio-only mode and runs on Android 6 and later, so it also suits phones that others have stopped using.

Searching speech needs a video with subtitles. Without them you can still watch and take notes.

### Ascoltario or NewPipe?

They do different jobs. Ascoltario uses NewPipeExtractor, the library that grew out of NewPipe, and owes a lot to that project.

| | Ascoltario 0.2 | NewPipe 0.29 |
|---|---|---|
| Search inside speech | Yes | No |
| Transcript that follows the video | Yes | No |
| Notes tied to the minute | Yes, with export | No |
| Video collections | Learning paths with completed lessons | Playlists |
| Channel subscriptions | No | Yes |
| Video downloads | No | Yes |

If you want a full-featured player, NewPipe is the right choice. If you want to study, try Ascoltario.

## Privacy

There is no account and the app collects no statistics. Notes, learning paths and progress stay on your phone and are left out of Android backups. The only connections are to the sites and radio stations you choose, which see your IP address just as they would with a browser. If you search for a station, the words you type and the country and genre you pick go to [Radio Browser](https://www.radio-browser.info), a free directory with no account.

## Building

On Ubuntu LTS:

```
./scripts/1-prepara-ubuntu.sh
./scripts/2-crea-apk.sh
```

Details are in [docs/ubuntu.md](docs/ubuntu.md), in Italian.

## If YouTube stops working

Videos come through [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). When a new version is out, update `extractor` in `gradle/libs.versions.toml` and rebuild. YouTube offers each video in several formats and blocks some of them after the first minute: Ascoltario starts with the one that plays to the end (HLS) and, if that is refused, tries the other. It does not use YouTube's verification tokens, so some videos may still fail to play.

## Good to know

Watching YouTube with an unofficial app goes against its terms of service, and creators earn nothing from these views. Ascoltario is not affiliated with YouTube, Google, PeerTube, the CCC, NewPipe or the listed radio stations.

## Licence

GPL-3.0-or-later. The full text is in [LICENSE](LICENSE).
