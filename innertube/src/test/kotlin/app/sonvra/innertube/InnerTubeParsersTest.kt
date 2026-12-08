package app.sonvra.innertube

import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.SourceArtwork
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeParsersTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesPublicDiscoveryShelvesAndSkipsUnknownOrEmptyRenderers() {
        val fixture = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "unknownPromoRenderer": { "id": "promo-1" }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "Trending songs" }] }
                                    }
                                  },
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": { "videoId": "vid_synth_001" },
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [
                                                { "url": "https://lh3.googleusercontent.com/small=w120-h120", "width": 120, "height": 120 },
                                                { "url": "https://lh3.googleusercontent.com/large=w544-h544", "width": 544, "height": 544 }
                                              ]
                                            }
                                          }
                                        },
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": { "runs": [{ "text": "Midnight Signal" }] }
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {
                                                    "text": "Nova Echo",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "UC_artist_1",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  { "text": " • " },
                                                  {
                                                    "text": "Night Drive",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseId": "MPREb_album_1",
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {
                                                            "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                                          }
                                                        }
                                                      }
                                                    }
                                                  },
                                                  { "text": " • " },
                                                  { "text": "3:45" }
                                                ]
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": { "videoId": "" },
                                        "flexColumns": []
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "New albums & singles" }] }
                                    }
                                  },
                                  "contents": [
                                    {
                                      "musicTwoRowItemRenderer": {
                                        "title": { "runs": [{ "text": "Solar Drift" }] },
                                        "subtitle": {
                                          "runs": [
                                            { "text": "Album" },
                                            { "text": " • " },
                                            { "text": "Orbit Line" }
                                          ]
                                        },
                                        "navigationEndpoint": {
                                          "browseEndpoint": {
                                            "browseId": "MPREb_solar_drift",
                                            "browseEndpointContextSupportedConfigs": {
                                              "browseEndpointContextMusicConfig": {
                                                "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                              }
                                            }
                                          }
                                        },
                                        "thumbnailRenderer": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [
                                                { "url": "https://lh3.googleusercontent.com/album=w544-h544", "width": 544, "height": 544 }
                                              ]
                                            }
                                          }
                                        }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "Empty promo shelf" }] }
                                    }
                                  },
                                  "contents": [
                                    { "unknownCardRenderer": {} }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val root = json.parseToJsonElement(fixture).jsonObject
        val shelves = InnerTubeParsers.parseHomeShelves(
            root = root,
            sourceId = "ytmusic",
            authenticated = false,
        )

        assertEquals(2, shelves.size)

        val first = shelves[0]
        assertEquals(HomeSectionType.PUBLIC_DISCOVERY, first.type)
        assertEquals("Trending songs", first.title)
        assertFalse(first.isAuthenticated)
        assertEquals(1, first.tracks.size)
        val track = first.tracks.single().track
        assertEquals("vid_synth_001", track.id)
        assertEquals("Midnight Signal", track.title)
        assertEquals("Nova Echo", track.artist)
        assertEquals("Night Drive", track.album)
        assertEquals(225_000L, track.durationMs)
        assertEquals(
            SourceArtwork.uri("ytmusic", "https://lh3.googleusercontent.com/large=w544-h544"),
            track.artworkUri,
        )

        val second = shelves[1]
        assertEquals("New albums & singles", second.title)
        assertEquals(1, second.albums.size)
        val album = second.albums.single()
        assertEquals("MPREb_solar_drift", album.id)
        assertEquals("Solar Drift", album.title)
        assertEquals("Orbit Line", album.artist)
        assertEquals("Album", album.releaseType)
    }

    @Test
    fun dropsDisallowedArtworkHosts() {
        val fixture = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "title": { "runs": [{ "text": "Quick picks" }] },
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "vid_002" },
                                  "thumbnail": {
                                    "musicThumbnailRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [
                                          { "url": "https://evil.example.com/track.jpg", "width": 544, "height": 544 }
                                        ]
                                      }
                                    }
                                  },
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Clean Track" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Synth Artist" }] } } }
                                  ]
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val shelves = InnerTubeParsers.parseHomeShelves(
            root = json.parseToJsonElement(fixture).jsonObject,
            sourceId = "ytmusic",
            authenticated = true,
        )
        assertEquals(1, shelves.size)
        assertTrue(shelves.single().isAuthenticated)
        assertEquals(HomeSectionType.AUTHENTICATED_HOME, shelves.single().type)
        assertNull(shelves.single().tracks.single().track.artworkUri)
    }

    @Test
    fun parsesAccountMenuSignedInAndLoggedOutStates() {
        val signedInJson = """
            {
              "responseContext": { "mainAppWebResponseContext": { "loggedOut": false } },
              "actions": [{
                "openPopupAction": {
                  "popup": {
                    "multiPageMenuRenderer": {
                      "header": {
                        "activeAccountHeaderRenderer": {
                          "accountName": { "runs": [{ "text": "Synthetic Listener" }] }
                        }
                      }
                    }
                  }
                }
              }]
            }
        """.trimIndent()
        val signedIn = InnerTubeParsers.parseAccountMenu(
            json.parseToJsonElement(signedInJson).jsonObject,
        )
        assertEquals(InnerTubeParsers.AccountMenuResult.SignedIn("Synthetic Listener"), signedIn)

        val loggedOutJson = """
            {
              "responseContext": { "mainAppWebResponseContext": { "loggedOut": true } },
              "actions": []
            }
        """.trimIndent()
        val loggedOut = InnerTubeParsers.parseAccountMenu(
            json.parseToJsonElement(loggedOutJson).jsonObject,
        )
        assertEquals(InnerTubeParsers.AccountMenuResult.LoggedOut, loggedOut)
    }
}
