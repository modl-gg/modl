package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.response.StatusReportResponse;

public final class StatusProtoMapper {

    private StatusProtoMapper() {
    }

    public static StatusReportResponse toStatusReportResponse(gg.modl.proto.modl.v1.StatusReportResponse proto) {
        return new StatusReportResponse(proto.getReport());
    }
}
