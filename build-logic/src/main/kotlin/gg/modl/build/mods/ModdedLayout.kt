package gg.modl.build.mods

object ModdedLayout {
    const val ID = "modded"
    const val DIRECTORY = "${ModLoader.PLATFORMS_DIRECTORY}/$ID"
    const val OUTER_PROJECT = "${ModLoader.PLATFORMS_PATH}:$ID:outer"
    const val COMMON_PACKAGE = "gg.modl.minecraft.modded"
    const val ADAPTER_PACKAGE = "$COMMON_PACKAGE.adapter"
    const val MIXIN_PACKAGE = "$ADAPTER_PACKAGE.mixin"
    const val MIXIN_TARGET_PLUGIN = "$ADAPTER_PACKAGE.MixinTargetPlugin"
    const val SIMPLE_VOICE_CHAT_MOD = "voicechat"
    const val SIMPLE_VOICE_CHAT_PLUGIN = "gg.modl.minecraft.voice.svc.SvcBridge"
    const val SIMPLE_VOICE_CHAT_PLUGIN_ANNOTATION = "de/maxhenkel/voicechat/api/ForgeVoicechatPlugin"
    const val PLASMO_VOICE_MOD = "plasmovoice"
}
