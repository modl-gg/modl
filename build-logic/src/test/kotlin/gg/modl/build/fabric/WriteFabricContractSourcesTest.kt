package gg.modl.build.fabric

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WriteFabricContractSourcesTest {
    @Test
    fun theInterfaceDeclaresTheEntrypointKeyTheAdaptersRegisterUnder() {
        val source = WriteFabricContractSources.adapterInterfaceSource()

        assertTrue(source.startsWith("package gg.modl.minecraft.fabric;\n"), source)
        assertTrue(source.contains("public interface FabricAdapter {"), source)
        assertTrue(source.contains("String ENTRYPOINT = \"${FabricModLayout.ADAPTER_ENTRYPOINT_KEY}\";"), source)
        assertTrue(source.contains("void ${FabricModLayout.ADAPTER_METHOD}();"), source)
    }

    @Test
    fun theModIdsAreTheOnesTheModMetadataDeclares() {
        val source = WriteFabricContractSources.modIdsSource()

        assertTrue(source.startsWith("package gg.modl.minecraft.fabric;\n"), source)
        assertTrue(source.contains("public final class FabricModIds {"), source)
        assertTrue(source.contains("String MINECRAFT = \"${FabricModLayout.MINECRAFT_MOD}\";"), source)
        assertTrue(source.contains("String LOADER = \"${FabricModLayout.LOADER_MOD}\";"), source)
        assertTrue(source.contains("String PACKET_EVENTS = \"${FabricModLayout.PACKET_EVENTS_MOD}\";"), source)
        assertTrue(source.contains("String FABRIC_PROXY_LITE = \"${FabricModLayout.FABRIC_PROXY_LITE_MOD}\";"), source)
        assertTrue(source.contains("String FABRIC_PROXY_LITE_NAME = \"${FabricModLayout.FABRIC_PROXY_LITE_NAME}\";"), source)
    }

    @Test
    fun everyGeneratedSourceIsWrittenUnderItsClassName() {
        assertEquals(
            listOf(FabricModLayout.ADAPTER_INTERFACE, WriteFabricContractSources.MOD_IDS_CLASS),
            WriteFabricContractSources.sources().keys.toList(),
        )
    }
}
