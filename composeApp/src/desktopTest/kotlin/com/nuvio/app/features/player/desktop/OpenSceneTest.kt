package com.nuvio.app.features.player.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenSceneTest {
    @Test fun acceptsOnlyRecognizedMovieIds() {
        assertEquals("550", openSceneId("tmdb:550"))
        assertEquals("550", openSceneId("tmdb:movie:550"))
        assertEquals("tt0137523", openSceneId("imdb:tt0137523"))
        assertEquals("tt0137523", openSceneId("tt0137523"))
        listOf("tt0137523:1:1", "tmdb:550?x", "550", "https://example.com").forEach {
            assertNull(openSceneId(it))
        }
    }

    @Test fun checksSourceAndDurationBeforeAcceptingTimeline() {
        val bytes = """{"version":1,"tmdb":550,"imdb":"tt0137523","offset":0,"duration":60,"source_duration":60,"people":[],"scenes":[],"songs":[]}""".encodeToByteArray()
        assertEquals(true, validOpenScene(bytes, "550", 61.0))
        assertEquals(true, validOpenScene(bytes, "tt0137523", 60.0))
        assertEquals(false, validOpenScene(bytes, "550", 62.0))
        val film = bytes.decodeToString().replace(":60,", ":8346.129,").encodeToByteArray()
        assertEquals(true, validOpenScene(film, "550", 8348.999))
        assertEquals(false, validOpenScene(film, "550", 8349.129))
        assertEquals(false, validOpenScene(bytes, "551", 60.0))
        assertEquals(false, validOpenScene(byteArrayOf(), "550", 60.0))
    }

    @Test fun mapsOnlyTheLocalCatalogSource() {
        val file = Files.createTempFile("movie", ".mkv").toFile()
        val url = "http://127.0.0.1:8765/nuvio/550/local.mkv"
        assertEquals(file.toURI().toASCIIString(), openSceneSource(url, "550", file.path))
        assertEquals(url, openSceneSource(url, "551", file.path))
        assertEquals(url + "?x", openSceneSource(url + "?x", "550", file.path))
    }

    @Test fun mappedMetadataRequiresTheSelectedMovie() {
        val root = Files.createTempDirectory("scene")
        val movie = Files.createFile(root.resolve("sample movie.mkv")).toString()
        val metadata = root.resolve("local.json")
        val json = """{"version":1,"source_bytes":0}"""
        Files.writeString(metadata, json)
        assertEquals(json, openSceneMetadata(movie, movie, metadata.toString())?.decodeToString())
        assertNull(openSceneMetadata(movie + ".other", movie, metadata.toString()))
        assertNull(openSceneMetadata("https://example.com/test", movie, metadata.toString()))
        Files.writeString(metadata, """{"version":1,"source_bytes":10}""")
        assertNull(openSceneMetadata(movie, movie, metadata.toString()))
    }

    @Test fun handlesInvalidOrMissingSibling() {
        val root = Files.createTempDirectory("sidecar")
        val movie = Files.createFile(root.resolve("test.mkv")).toString()
        val metadata = root.resolve("test.mkv.openscene.json")
        assertNull(openSceneMetadata(movie, null, null))
        Files.writeString(metadata, "invalid")
        assertNull(openSceneMetadata(movie, null, null))
        Files.writeString(metadata, """{"version":1}""")
        assertEquals("""{"version":1}""", openSceneMetadata(movie, null, null)?.decodeToString())
    }
}
