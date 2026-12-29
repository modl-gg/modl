package gg.modl.build.license

enum class ThirdPartyData(val license: String) {
    UNICODE_DATA("unicode-License-v3.txt");

    companion object {
        val ATTRIBUTE = EnumSetAttribute("gg.modl.module.thirdPartyData", ::valueOf)
    }
}
