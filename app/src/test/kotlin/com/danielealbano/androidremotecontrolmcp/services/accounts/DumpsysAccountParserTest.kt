package com.danielealbano.androidremotecontrolmcp.services.accounts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("DumpsysAccountParser")
class DumpsysAccountParserTest {
    @Test
    fun `reads the accounts of each user`() {
        val dump =
            """
            User UserInfo{0:Owner:c13}:
              Accounts: 2
                Account {name=ann@example.com, type=com.google}
                Account {name=Ann, type=org.telegram.messenger}

              AccountId, Action_Type, timestamp, UID, TableName, Key
                Accounts History
            User UserInfo{10:Work profile:1030}:
              Accounts: 1
                Account {name=ann@work.example, type=com.google}
            """.trimIndent()

        assertEquals(
            listOf(
                ElevatedAccount(0, "com.google", "ann@example.com"),
                ElevatedAccount(0, "org.telegram.messenger", "Ann"),
                ElevatedAccount(10, "com.google", "ann@work.example"),
            ),
            DumpsysAccountParser.parse(dump),
        )
    }

    @Test
    fun `keeps a name holding the separator, drops duplicates and accepts a dump without users`() {
        val dump =
            """
            Account {name=Lee, type=x, type=com.example}
            Account {name=Lee, type=x, type=com.example}
            ServiceInfo: AuthenticatorDescription {type=com.google}
            """.trimIndent()

        assertEquals(
            listOf(ElevatedAccount(null, "com.example", "Lee, type=x")),
            DumpsysAccountParser.parse(dump),
        )
    }

    @Test
    fun `an empty dump has no accounts`() {
        assertEquals(emptyList<ElevatedAccount>(), DumpsysAccountParser.parse(""))
    }
}
