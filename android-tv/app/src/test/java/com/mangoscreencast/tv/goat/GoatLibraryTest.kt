package com.mangoscreencast.tv.goat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GoatLibraryTest {
    private fun library(vararg games: String) =
        """{"host": "GOAT", "uuid": "01234567-89AB-4CDE-8F01-23456789ABCD", "updated": 1796002544, "games": [${games.joinToString(",")}]}"""

    @Test
    fun aLibraryAsGoatPublishesIt() {
        val lib = GoatLibrary.parse(library(
            """{"key": "steam-3240220", "name": "Grand Theft Auto V Enhanced", "appId": "1721311909", "store": "Steam", "lastPlayed": 1795995631,
                "minutes": 688, "cover": "steam-3240220.jpg", "hero": "steam-3240220-hero.jpg", "wide": "steam-3240220-wide.jpg", "amb": "steam-3240220-amb.jpg"}""",
            """{"key": "xbox-9N4PT8HGCDHQ", "name": "Gears of War: E-Day", "appId": "2076527792", "store": "Xbox", "lastPlayed": 0, "minutes": 0,
                "cover": "xbox-9N4PT8HGCDHQ.jpg"}""",
        ))
        assertEquals("GOAT", lib.host)
        assertEquals("01234567-89AB-4CDE-8F01-23456789ABCD", lib.uuid)
        assertEquals(listOf("steam-3240220", "xbox-9N4PT8HGCDHQ"), lib.games.map { it.key })
        assertEquals("1721311909", lib.games[0].appId)
        assertEquals(listOf("steam-3240220.jpg", "steam-3240220-hero.jpg", "steam-3240220-wide.jpg", "steam-3240220-amb.jpg"), lib.games[0].pictures)
        // A game GOAT made only a cover for has only that.
        assertEquals(listOf("xbox-9N4PT8HGCDHQ.jpg"), lib.games[1].pictures)
    }

    @Test
    fun goatsStoreAppIsKnownByItsSunshineId() {
        val with = GoatLibrary.parse("""{"host": "GOAT", "uuid": "01234567-89AB-4CDE-8F01-23456789ABCD", "store": {"appId": "1395617846", "name": "Store"}, "games": []}""")
        assertEquals("1395617846", with.storeAppId)
        // A library from before the Store app, or a bad ID: none.
        assertEquals(null, GoatLibrary.parse(library()).storeAppId)
        assertEquals(null, GoatLibrary.parse("""{"host": "GOAT", "uuid": "u", "store": {"appId": "12; rm"}, "games": []}""").storeAppId)
    }

    @Test
    fun aPictureNamedOutOfTheLibrarysFolderIsRefused() {
        for (name in listOf("../library.json", "covers/a.jpg", ".hidden", "a b.jpg")) {
            assertThrows(Exception::class.java) {
                GoatLibrary.parse(library("""{"key": "k", "name": "n", "appId": "1", "cover": "$name"}"""))
            }
        }
    }
}
