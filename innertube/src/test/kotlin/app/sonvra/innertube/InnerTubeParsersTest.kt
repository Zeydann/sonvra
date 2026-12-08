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

    @Test
    fun parsesLibraryPlaylistsFromGridAndNormalizesLikedMusicId() {
        val fixture = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "gridRenderer": {
                              "items": [
                                {
                                  "musicTwoRowItemRenderer": {
                                    "title": { "runs": [{ "text": "Liked Music" }] },
                                    "subtitle": { "runs": [{ "text": "Auto playlist • 42 songs" }] },
                                    "navigationEndpoint": {
                                      "browseEndpoint": { "browseId": "VLLM" }
                                    },
                                    "thumbnailRenderer": {
                                      "musicThumbnailRenderer": {
                                        "thumbnail": {
                                          "thumbnails": [
                                            { "url": "https://lh3.googleusercontent.com/liked=w544-h544", "width": 544, "height": 544 }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "musicTwoRowItemRenderer": {
                                    "title": { "runs": [{ "text": "Synth Focus" }] },
                                    "subtitle": { "runs": [{ "text": "Playlist • 15 songs" }] },
                                    "navigationEndpoint": {
                                      "browseEndpoint": {
                                        "browseId": "VLPL_synth_001",
                                        "browseEndpointContextSupportedConfigs": {
                                          "browseEndpointContextMusicConfig": {
                                            "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                                          }
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "unknownTileRenderer": { "id": "new-playlist-button" }
                                }
                              ]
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

        val playlists = InnerTubeParsers.parseLibraryPlaylists(
            root = json.parseToJsonElement(fixture).jsonObject,
            sourceId = "ytmusic",
        )
        assertEquals(2, playlists.size)
        assertEquals("LM", playlists[0].id)
        assertEquals("Liked Music", playlists[0].title)
        assertEquals(42, playlists[0].trackCount)
        assertEquals("PL_synth_001", playlists[1].id)
        assertEquals("Synth Focus", playlists[1].title)
        assertEquals(15, playlists[1].trackCount)
    }

    @Test
    fun parsesPlaylistPageWithUnavailableDeletedPodcastAndContinuation() {
        val fixture = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicResponsiveHeaderRenderer": {
                              "title": { "runs": [{ "text": "Synth Focus" }] }
                            }
                          }]
                        }
                      }
                    }
                  }],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [{
                        "musicPlaylistShelfRenderer": {
                          "contents": [
                            {
                              "musicResponsiveListItemRenderer": {
                                "playlistItemData": { "videoId": "vid_music_1" },
                                "flexColumns": [
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Starlight Pulse" }] } } },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Neon Coast" }] } } }
                                ],
                                "fixedColumns": [
                                  { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "4:05" }] } } }
                                ]
                              }
                            },
                            {
                              "musicResponsiveListItemRenderer": {
                                "musicItemRendererDisplayPolicy": "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT",
                                "flexColumns": [
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Region Blocked Track" }] } } },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Unknown" }] } } }
                                ]
                              }
                            },
                            {
                              "musicResponsiveListItemRenderer": {
                                "playlistItemData": { "videoId": "vid_pod_1" },
                                "overlay": {
                                  "musicItemThumbnailOverlayRenderer": {
                                    "content": {
                                      "musicPlayButtonRenderer": {
                                        "playNavigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "vid_pod_1",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {
                                                "musicVideoType": "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
                                              }
                                            }
                                          }
                                        }
                                      }
                                    }
                                  }
                                },
                                "flexColumns": [
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Episode 12: Talk Show" }] } } },
                                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Podcast Host" }] } } }
                                ]
                              }
                            },
                            {
                              "continuationItemRenderer": {
                                "continuationEndpoint": {
                                  "continuationCommand": { "token": "CONT_TOKEN_2" }
                                }
                              }
                            }
                          ]
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val page = InnerTubeParsers.parsePlaylistPage(
            root = json.parseToJsonElement(fixture).jsonObject,
            sourceId = "ytmusic",
        )
        assertEquals("Synth Focus", page.title)
        assertEquals("CONT_TOKEN_2", page.continuation)
        assertEquals(3, page.items.size)

        assertTrue(page.items[0].isAvailable)
        assertEquals("vid_music_1", page.items[0].videoId)
        assertEquals(245_000L, page.items[0].durationMs)

        assertFalse(page.items[1].isAvailable)
        assertNull(page.items[1].videoId)

        assertTrue(page.items[2].isNonMusic)
    }

    @Test
    fun parsesHomeContinuationTokenAndCuratedMixCards() {
        val fixture = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "continuations": [{
                            "nextContinuationData": { "continuation": "HOME_CONT_2" }
                          }],
                          "contents": [{
                            "musicCarouselShelfRenderer": {
                              "header": {
                                "musicCarouselShelfBasicHeaderRenderer": {
                                  "title": { "runs": [{ "text": "Mixed for you" }] }
                                }
                              },
                              "contents": [{
                                "musicTwoRowItemRenderer": {
                                  "title": { "runs": [{ "text": "My Supermix" }] },
                                  "subtitle": { "runs": [{ "text": "Artist A, Artist B" }] },
                                  "navigationEndpoint": {
                                    "browseEndpoint": {
                                      "browseId": "VLRDCLAK5uy_synth_mix",
                                      "browseEndpointContextSupportedConfigs": {
                                        "browseEndpointContextMusicConfig": {
                                          "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                                        }
                                      }
                                    }
                                  }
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

        val page = InnerTubeParsers.parseHomePage(
            root = json.parseToJsonElement(fixture).jsonObject,
            sourceId = "ytmusic",
            authenticated = true,
        )
        assertEquals("HOME_CONT_2", page.continuation)
        assertEquals(1, page.shelves.size)
        assertEquals("Mixed for you", page.shelves.single().title)
        assertEquals("VLRDCLAK5uy_synth_mix", page.shelves.single().albums.single().id)
        assertEquals("Playlist", page.shelves.single().albums.single().releaseType)
    }

    @Test
    fun parsesNextQueueFromPlaylistPanelAndWrapperRenderers() {
        val fixture = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "vid_upnext_1",
                                        "title": { "runs": [{ "text": "Electric Dusk" }] },
                                        "longBylineText": {
                                          "runs": [
                                            {
                                              "text": "Pulse Wave",
                                              "navigationEndpoint": {
                                                "browseEndpoint": {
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
                                              "text": "Neon Roads",
                                              "navigationEndpoint": {
                                                "browseEndpoint": {
                                                  "browseEndpointContextSupportedConfigs": {
                                                    "browseEndpointContextMusicConfig": {
                                                      "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                                    }
                                                  }
                                                }
                                              }
                                            }
                                          ]
                                        },
                                        "lengthText": { "runs": [{ "text": "3:20" }] },
                                        "thumbnail": {
                                          "thumbnails": [
                                            { "url": "https://lh3.googleusercontent.com/upnext1=w544-h544", "width": 544, "height": 544 }
                                          ]
                                        }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoWrapperRenderer": {
                                        "primaryRenderer": {
                                          "playlistPanelVideoRenderer": {
                                            "videoId": "vid_upnext_2",
                                            "title": { "runs": [{ "text": "Starlight Echo" }] },
                                            "shortBylineText": { "runs": [{ "text": "Aurora Band" }] },
                                            "lengthText": { "runs": [{ "text": "4:10" }] }
                                          }
                                        }
                                      }
                                    },
                                    {
                                      "automixPreviewVideoRenderer": { "id": "ignored" }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val tracks = InnerTubeParsers.parseNextQueue(
            root = json.parseToJsonElement(fixture).jsonObject,
            sourceId = "ytmusic",
        )
        assertEquals(2, tracks.size)
        assertEquals("vid_upnext_1", tracks[0].id)
        assertEquals("Electric Dusk", tracks[0].title)
        assertEquals("Pulse Wave", tracks[0].artist)
        assertEquals("Neon Roads", tracks[0].album)
        assertEquals(200_000L, tracks[0].durationMs)
        assertEquals(
            SourceArtwork.uri("ytmusic", "https://lh3.googleusercontent.com/upnext1=w544-h544"),
            tracks[0].artworkUri,
        )
        assertEquals("vid_upnext_2", tracks[1].id)
        assertEquals("Aurora Band", tracks[1].artist)
        assertEquals(250_000L, tracks[1].durationMs)
    }

    @Test
    fun parsesLyricsBrowseIdAndBothSyncedAndPlainLyrics() {
        val nextFixture = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        { "tabRenderer": { "title": "Up next" } },
                        {
                          "tabRenderer": {
                            "title": "Lyrics",
                            "endpoint": {
                              "browseEndpoint": {
                                "browseId": "MPLYt_synth_1234",
                                "browseEndpointContextSupportedConfigs": {
                                  "browseEndpointContextMusicConfig": {
                                    "pageType": "MUSIC_PAGE_TYPE_TRACK_LYRICS"
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        assertEquals(
            "MPLYt_synth_1234",
            InnerTubeParsers.parseLyricsBrowseId(json.parseToJsonElement(nextFixture).jsonObject),
        )

        val syncedFixture = """
            {
              "contents": {
                "elementRenderer": {
                  "newElement": {
                    "type": {
                      "componentType": {
                        "model": {
                          "timedLyricsModel": {
                            "lyricsData": {
                              "timedLyricsData": [
                                {
                                  "lyricLine": "First timed line",
                                  "cueRange": { "startTimeMilliseconds": "1200" }
                                },
                                {
                                  "lyricLine": "Second timed line",
                                  "cueRange": { "startTimeMilliseconds": "5400" }
                                }
                              ]
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val synced = InnerTubeParsers.parseLyricsBrowse(
            json.parseToJsonElement(syncedFixture).jsonObject,
        )
        assertEquals(2, synced?.lines?.size)
        assertEquals(1_200L, synced?.lines?.get(0)?.timeMs)
        assertEquals("First timed line", synced?.lines?.get(0)?.text)

        val plainFixture = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [{
                    "musicDescriptionShelfRenderer": {
                      "description": {
                        "runs": [{ "text": "Line one\nLine two" }]
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val plain = InnerTubeParsers.parseLyricsBrowse(
            json.parseToJsonElement(plainFixture).jsonObject,
        )
        assertTrue(plain?.lines.isNullOrEmpty())
        assertEquals("Line one\nLine two", plain?.plainText)
    }
}
