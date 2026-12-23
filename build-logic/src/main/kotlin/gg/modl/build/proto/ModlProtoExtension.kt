package gg.modl.build.proto

import org.gradle.api.provider.Property

interface ModlProtoExtension {
    val audience: Property<ProtoAudience>
}
