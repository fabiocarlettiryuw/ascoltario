// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val cues = listOf(
        Cue(1000, 3000, "Adesso guardiamo le porte"),
        Cue(3000, 5000, "aperte, perché è utile."),
        Cue(5000, 7000, "Le PORTE APERTE non sono un problema"),
    )

    @Test fun readsWebVtt() {
        val vtt = "WEBVTT\r\nKind: captions\r\n\r\n1\r\n00:01.500 --> 00:03.000 align:start\r\n<c>Ciao</c> a\r\ntutti &amp; tutte\r\n\r\n01:02:03.004 --> 01:02:05.000\r\nFine\r\n"
        assertEquals(
            listOf(Cue(1500, 3000, "Ciao a tutti & tutte"), Cue(3723004, 3725000, "Fine")),
            SubtitleParser.parse(vtt),
        )
    }

    @Test fun readsSubRip() {
        val srt = "1\n00:00:01,040 --> 00:00:02,290\nPrima riga\n\n2\n00:00:03,000 --> 00:00:04,000\nSeconda\n"
        assertEquals(listOf(Cue(1040, 2290, "Prima riga"), Cue(3000, 4000, "Seconda")), SubtitleParser.parse(srt))
    }

    @Test fun readsTtml() {
        val ttml = """<?xml version="1.0"?><tt><body><div>
            <p begin="00:00:00.080" end="00:00:02.500" style="s2">l&#39;host<br />remoto</p>
            <p begin="3.5s" dur="1s"><span>&#x00E8; attivo</span></p></div></body></tt>"""
        assertEquals(listOf(Cue(80, 2500, "l'host remoto"), Cue(3500, 4500, "è attivo")), SubtitleParser.parse(ttml))
    }

    @Test fun removesRollingRepeats() {
        val vtt = "WEBVTT\n\n00:01.000 --> 00:02.000\nuno due\n\n00:02.000 --> 00:02.010\nuno due\n\n00:02.010 --> 00:03.000\nuno due\ntre quattro\n"
        assertEquals(listOf("uno due", "tre quattro"), SubtitleParser.parse(vtt).map { it.text })
    }

    @Test fun garbageGivesNoCues() {
        assertTrue(SubtitleParser.parse("").isEmpty())
        assertTrue(SubtitleParser.parse("<html>errore</html>").isEmpty())
        assertTrue(SubtitleParser.parse("WEBVTT\n\n00:xx --> yy\nciao").isEmpty())
    }

    @Test fun findsPhraseAcrossLines() {
        val result = TranscriptIndex(cues).search("porte aperte")
        assertEquals(listOf(Hit(0, 1000), Hit(2, 5000)), result.hits)
        assertEquals("porte", cues[0].text.substring(result.highlights.getValue(0).single()))
        assertEquals("aperte", cues[1].text.substring(result.highlights.getValue(1).single()))
        assertEquals("PORTE APERTE", cues[2].text.substring(result.highlights.getValue(2).single()))
    }

    @Test fun ignoresAccentsAndAcceptsPrefixes() {
        val index = TranscriptIndex(cues)
        assertEquals(1, index.search("perche").hits.single().cueIndex)
        assertEquals(2, index.search("PORT").hits.size)
        assertTrue(index.search("port aperte").hits.isEmpty())
        assertTrue(index.search("a").hits.isEmpty())
        assertTrue(index.search("  ").hits.isEmpty())
    }

    @Test fun findsCurrentLine() {
        val index = TranscriptIndex(cues)
        assertEquals(-1, index.cueAt(0))
        assertEquals(0, index.cueAt(1000))
        assertEquals(1, index.cueAt(4999))
        assertEquals(2, index.cueAt(99_999))
        assertEquals(-1, TranscriptIndex(emptyList()).cueAt(10))
    }

    @Test fun formatsTimesAndLinks() {
        assertEquals("12:47", formatTime(767_900))
        assertEquals("1:02:03", formatTime(3_723_000))
        assertEquals("https://www.youtube.com/watch?v=abc&t=767s", linkAt("https://www.youtube.com/watch?v=abc", 767_900))
        assertEquals("https://tube.example/w/x?start=5s", linkAt("https://tube.example/w/x", 5000))
        assertEquals("https://media.ccc.de/v/x#t=5", linkAt("https://media.ccc.de/v/x", 5000))
        assertEquals("https://notyoutube.com/x", linkAt("https://notyoutube.com/x", 5000))
    }

    @Test fun exportsMarkdown() {
        val url = "https://www.youtube.com/watch?v=abc"
        val text = MarkdownExport.notes(
            listOf(
                Note("2", url, "Reti [1]", "Canale", 60_000, "dopo"),
                Note("1", url, "Reti [1]", "Canale", 5_000, "prima *riga*\nseconda"),
            )
        )
        assertEquals(
            "# Appunti\n\n## Reti \\[1\\]\n\nCanale\n\n- [00:05](<$url&t=5s>) prima \\*riga\\*\n  seconda\n- [01:00](<$url&t=60s>) dopo\n",
            text,
        )
    }

    @Test fun libraryRoundTrip() {
        val url = "https://media.ccc.de/v/x"
        val library = Library(
            listOf(Note("n", url, "Titolo \"è\"", "", 1, "a\nb")),
            listOf(StudyPath("p", "Reti", listOf(Lesson(url, "L", "C", 10)))),
            mapOf(url to Progress(5000, true)),
        )
        assertEquals(library, LibraryJson.decode(LibraryJson.encode(library)))
    }

    @Test fun sharedPathIsCheckedOnImport() {
        val lesson = Lesson("https://media.ccc.de/v/x", "L", "C", 10)
        val path = StudyPath("old", "Reti", listOf(lesson, lesson))
        assertEquals(StudyPath("new", "Reti", listOf(lesson)), LibraryJson.decodePath(LibraryJson.encodePath(path), "new"))
        fun rejected(json: String) {
            assertThrows(InvalidFileException::class.java) { LibraryJson.decodePath(json, "x") }
        }
        rejected("non json")
        rejected("{}")
        rejected(LibraryJson.encodePath(path.copy(lessons = emptyList())))
        for (bad in listOf("file:///data/x", "http://a.example/x", "intent://x", "https://u:p@a.example/", "https:///x")) {
            rejected(LibraryJson.encodePath(path.copy(lessons = listOf(lesson.copy(url = bad)))))
            assertFalse(LibraryJson.isSafeUrl(bad))
        }
    }

    @Test fun oldLibraryStillOpensAndStationsAreKept() {
        val old = """{"version":1,"notes":[{"id":"n","url":"https://a.example/v","videoTitle":"T","channel":"C","timeMs":7,"text":"x"}],"paths":[],"progress":{}}"""
        val library = LibraryJson.decode(old)
        assertTrue(library.stations.isEmpty())
        assertFalse(library.notes.single().radio)
        val next = library.copy(stations = listOf(Station("https://r.example/live", "R", "Italia", hls = true)))
        assertEquals(next, LibraryJson.decode(LibraryJson.encode(next)))
    }

    @Test fun radioNotesShowTheDate() {
        assertEquals("30/12/2026 09:15", formatDate(1_798_622_100_000, java.util.TimeZone.getTimeZone("UTC")))
        val note = Note("1", "https://r.example/live", "R", "Radio", 1_798_622_100_000, "x", radio = true)
        assertTrue(MarkdownExport.notes(listOf(note)).contains("/2026 "))
        assertTrue(MarkdownExport.notes(listOf(note)).contains("](<https://r.example/live>) x"))
    }

    @Test fun radioSearchIsChecked() {
        val json = """[
            {"name":"  Radio \n Uno ","url_resolved":"https://r.example/1","country":"Italy","countrycode":"it","bitrate":128,"hls":0,"clickcount":7},
            {"name":"Doppia","url_resolved":"https://r.example/1"},
            {"name":"In chiaro","url_resolved":"http://r.example/2"},
            {"name":"","url_resolved":"https://r.example/3"},
            {"name":"HLS","url_resolved":"https://r.example/4","hls":1}]"""
        assertEquals(
            listOf(
                Station("https://r.example/1", "Radio Uno", "Italia, 128 kbps"),
                Station("https://r.example/4", "HLS", hls = true),
            ),
            RadioJson.search(json).items.map { it.station },
        )
        assertEquals(5, RadioJson.search(json).received)
        assertEquals(7, RadioJson.search(json).items.first().clicks)
        assertThrows(InvalidFileException::class.java) { RadioJson.search("<html>") }
    }

    @Test fun findsStreamInPlaylists() {
        assertTrue(RadioPlaylist.isPlaylist("https://r.example/A.PLS?x=1"))
        assertFalse(RadioPlaylist.isPlaylist("https://r.example/a.m3u8"))
        assertEquals("https://r.example/a", RadioPlaylist.firstStream("[playlist]\r\nnumberofentries=1\r\nFile1=https://r.example/a\r\nTitle1=A"))
        assertEquals("https://r.example/b", RadioPlaylist.firstStream("#EXTM3U\n#EXTINF:-1,B\nhttp://r.example/b\nhttps://r.example/b"))
        assertEquals(null, RadioPlaylist.firstStream("<html>"))
    }

    @Test fun builtInStationsAreValid() {
        val stations = RadioJson.builtIn(java.io.File("src/main/assets/radio.json").readText())
        assertTrue(stations.isNotEmpty())
        assertEquals(stations.size, stations.map { it.url }.toSet().size)
        assertTrue(stations.all { LibraryJson.isSafeUrl(it.url) && it.name.isNotBlank() && it.group.isNotBlank() })
    }

    @Test fun radioFilterAsksForEveryCombination() {
        assertTrue(RadioFilter().isEmpty)
        assertEquals(listOf(mapOf("countrycode" to "ES")), RadioFilter(country = "ES").requests())
        assertEquals(
            listOf(mapOf("countrycode" to "ES", "tag" to "blues"), mapOf("countrycode" to "ES", "tag" to "soul")),
            RadioFilter(country = "ES", genre = RadioGenre.BLUES).requests(),
        )
        assertEquals(listOf(mapOf("name" to "x"), mapOf("tag" to "x")), RadioFilter("x").requests())
        assertEquals(listOf(mapOf("name" to "x", "tag" to "jazz")), RadioFilter("x", genre = RadioGenre.JAZZ).requests())
        assertEquals("“x”, Jazz, Spagna", RadioFilter("x", "ES", RadioGenre.JAZZ).title)
    }

    @Test fun radioPagesAreMergedByListeners() {
        fun found(url: String, clicks: Int) = FoundStation(Station("https://r.example/$url", url), clicks)
        val pages = listOf(
            FoundPage(listOf(found("a", 5), found("b", 1)), 2), FoundPage(listOf(found("c", 9), found("a", 5)), 3),
        )
        val merged = RadioPage.merge(RadioFilter(country = "IT"), pages, 3)
        assertEquals(listOf("c", "a", "b"), merged.stations.map { it.name })
        assertTrue(merged.hasMore)
        val byName = RadioPage.merge(RadioFilter("a"), pages, 4)
        assertEquals(listOf("a", "b", "c"), byName.stations.map { it.name })
        assertFalse(byName.hasMore)
    }

    @Test fun countriesAreInItalian() {
        assertEquals("Italia", Countries.name("IT"))
        assertEquals("Regno Unito", Countries.name("gb"))
        assertEquals("", Countries.name("Italy"))
        assertEquals("", Countries.name(""))
        assertEquals("IT", Countries.all.first())
        assertEquals(Countries.all.size, Countries.all.toSet().size)
        assertTrue(Countries.all.size > 200)
        assertTrue(Countries.matches("PE", "peru"))
    }

    @Test fun offlineItemsSurviveSaving() {
        val item = OfflineItem(
            "cartella", Lesson("https://v.example/1", "Titolo \"strano\"", "Canale", 61), false,
            listOf(OfflineFile("video", false, 7), OfflineFile("audio", true, OfflineFile.DONE)),
        )
        assertEquals(item, OfflineJson.decode("cartella", OfflineJson.encode(item)))
        assertFalse(item.complete)
        val escape = OfflineJson.encode(item.copy(files = listOf(OfflineFile("../libreria.json", false, 7))))
        assertThrows(InvalidFileException::class.java) { OfflineJson.decode("cartella", escape) }
        assertThrows(InvalidFileException::class.java) { OfflineJson.decode("cartella", "{") }
        val cues = listOf(Cue(0, 1500, "Perché no?"), Cue(1500, 3000, "Ecco"))
        assertEquals(cues, OfflineJson.decodeCues(OfflineJson.encodeCues(cues)))
    }

    @Test fun offlineProgressAddsUpTheParts() {
        val item = OfflineItem("c", Lesson("https://v.example/1", "T", "", 0), false, emptyList())
        fun part(state: OfflineState, bytes: Long, total: Long) = OfflinePart(state, bytes, total)
        val half = Offline.combine(
            item, listOf(part(OfflineState.READY, 10_000_000, 10_000_000), part(OfflineState.DOWNLOADING, 5_000_000, 20_000_000)),
        )
        assertEquals(OfflineState.DOWNLOADING, half.state)
        assertEquals("50% di 30 MB", half.describe())
        val unknown = Offline.combine(item, listOf(part(OfflineState.DOWNLOADING, 2_000_000, 0)))
        assertEquals("2 MB", unknown.describe())
        val failed = listOf(part(OfflineState.READY, 1, 1), OfflinePart(OfflineState.FAILED, 0, 0, "Spazio insufficiente"))
        assertEquals("Spazio insufficiente", Offline.combine(item, failed).describe())
        assertEquals(OfflineState.FAILED, Offline.combine(item, emptyList()).state)
        assertEquals("1,2 GB", formatSize(1_200_000_000))
    }
}
