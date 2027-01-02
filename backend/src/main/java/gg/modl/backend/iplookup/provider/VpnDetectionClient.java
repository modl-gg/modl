package gg.modl.backend.iplookup.provider;

import gg.modl.backend.iplookup.model.IpFacts;
import gg.modl.backend.iplookup.model.IpLookupAccess;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class VpnDetectionClient implements IpLookupClient {
    private static final String ENDPOINT = "https://api.vpndetection.io/";
    private static final List<String> ANONYMISERS = List.of("is_vpn", "is_tor", "is_relay");

    @Override
    public IpLookupProvider provider() {
        return IpLookupProvider.VPNDETECTION;
    }

    @Override
    public IpLookupCall call(String ip, IpLookupAccess access) {
        return IpLookupCall.get(URI.create(ENDPOINT + LookupAddress.require(ip)),
            Map.of("Authorization", "Bearer " + access.requireKey()));
    }

    @Override
    public IpLookupAnswer read(int status, String body) {
        if (LookupJson.refusedStatus(status)) {
            return new IpLookupAnswer.Refused("vpndetection.io refused the lookup");
        }
        Optional<JsonNode> parsed = LookupJson.object(body);
        if (!LookupJson.successStatus(status) || parsed.isEmpty() || parsed.get().has("error")) {
            return new IpLookupAnswer.Failed("vpndetection.io answered " + status);
        }
        JsonNode root = parsed.get();
        JsonNode location = root.path("location");
        JsonNode asn = root.path("asn");
        return new IpLookupAnswer.Found(new IpFacts(
            LookupJson.text(location, "country"),
            LookupJson.text(location, "region"),
            LookupJson.asn(LookupJson.text(asn, "asn"), LookupJson.text(asn, "name")),
            LookupJson.anyFlagged(root, ANONYMISERS),
            LookupJson.flag(root, "is_hosting").orElse(false)));
    }
}
