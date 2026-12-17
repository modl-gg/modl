package gg.modl.build

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModuleHostTest {
    @Test
    fun bungeeChatModulesAreServedWhereTheBungeeCordChatApiExists() {
        assertTrue(ModuleHost.BUNGEE_CHAT.isServedBy(setOf(ModuleHost.SPIGOT)))
        assertTrue(ModuleHost.BUNGEE_CHAT.isServedBy(setOf(ModuleHost.BUNGEECORD)))
        assertFalse(ModuleHost.BUNGEE_CHAT.isServedBy(setOf(ModuleHost.VELOCITY)))
        assertFalse(ModuleHost.BUNGEE_CHAT.isServedBy(setOf(ModuleHost.FABRIC)))
    }

    @Test
    fun adventureChatModulesAreServedWhereAdventureExists() {
        assertTrue(ModuleHost.ADVENTURE_CHAT.isServedBy(setOf(ModuleHost.SPIGOT)))
        assertTrue(ModuleHost.ADVENTURE_CHAT.isServedBy(setOf(ModuleHost.VELOCITY)))
        assertFalse(ModuleHost.ADVENTURE_CHAT.isServedBy(setOf(ModuleHost.BUNGEECORD)))
        assertFalse(ModuleHost.ADVENTURE_CHAT.isServedBy(setOf(ModuleHost.FABRIC)))
    }

    @Test
    fun aPlatformModuleIsServedOnlyByItsOwnHost() {
        assertTrue(ModuleHost.SPIGOT.isServedBy(setOf(ModuleHost.SPIGOT, ModuleHost.VELOCITY)))
        assertFalse(ModuleHost.SPIGOT.isServedBy(setOf(ModuleHost.FABRIC)))
        assertTrue(ModuleHost.ANY.isServedBy(setOf(ModuleHost.FABRIC)))
    }
}
