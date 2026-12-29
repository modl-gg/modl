package gg.modl.build.jar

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
    fun gameServerModulesAreServedByPaperAndEveryModLoader() {
        assertTrue(ModuleHost.GAME_SERVER.isServedBy(setOf(ModuleHost.SPIGOT)))
        assertTrue(ModuleHost.GAME_SERVER.isServedBy(setOf(ModuleHost.FABRIC)))
        assertTrue(ModuleHost.GAME_SERVER.isServedBy(setOf(ModuleHost.NEOFORGE)))
        assertTrue(ModuleHost.GAME_SERVER.isServedBy(setOf(ModuleHost.FORGE)))
        assertFalse(ModuleHost.GAME_SERVER.isServedBy(setOf(ModuleHost.VELOCITY, ModuleHost.BUNGEECORD)))
    }

    @Test
    fun proxyModulesAreServedOnlyByTheProxies() {
        assertTrue(ModuleHost.PROXY.isServedBy(setOf(ModuleHost.VELOCITY)))
        assertTrue(ModuleHost.PROXY.isServedBy(setOf(ModuleHost.BUNGEECORD)))
        assertFalse(ModuleHost.PROXY.isServedBy(setOf(ModuleHost.SPIGOT)))
        assertFalse(ModuleHost.PROXY.isServedBy(setOf(ModuleHost.FABRIC, ModuleHost.NEOFORGE, ModuleHost.FORGE)))
    }

    @Test
    fun aPlatformModuleIsServedOnlyByItsOwnHost() {
        assertTrue(ModuleHost.SPIGOT.isServedBy(setOf(ModuleHost.SPIGOT, ModuleHost.VELOCITY)))
        assertFalse(ModuleHost.SPIGOT.isServedBy(setOf(ModuleHost.FABRIC)))
        assertTrue(ModuleHost.ANY.isServedBy(setOf(ModuleHost.FABRIC)))
    }
}
