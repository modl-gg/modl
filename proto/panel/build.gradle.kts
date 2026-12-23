import gg.modl.build.ModuleHost
import gg.modl.build.proto.ProtoAudience

plugins {
    id("modl.proto-module")
}

modlJava {
    host = ModuleHost.SERVER
    release = providers.gradleProperty("modl.serverJava").map(String::toInt)
}

modlProto {
    audience = ProtoAudience.PANEL
}

dependencies {
    api(project(":proto"))
}
