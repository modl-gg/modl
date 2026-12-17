package gg.modl.build.fabric

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WriteFabricAdapterInterfaceTest {
    @Test
    fun theInterfaceDeclaresTheEntrypointKeyTheAdaptersRegisterUnder() {
        val source = WriteFabricAdapterInterface.javaSource()

        assertTrue(source.startsWith("package gg.modl.minecraft.fabric;\n"), source)
        assertTrue(source.contains("public interface FabricAdapter {"), source)
        assertTrue(source.contains("String ENTRYPOINT = \"${FabricModLayout.ADAPTER_ENTRYPOINT_KEY}\";"), source)
        assertTrue(source.contains("void ${FabricModLayout.ADAPTER_METHOD}();"), source)
    }
}
