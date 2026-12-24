package gg.modl.backend.livemoderation.ingest;

public interface LiveContextCapture {
    void request(String speakerUuid, String ticketId);
}
