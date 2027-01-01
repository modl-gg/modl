package gg.modl.backend.infrastructure.overload;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.coyote.Adapter;
import org.apache.coyote.Request;
import org.apache.coyote.Response;

final class LastAnswer extends WrappedAdapter {
    private static final String CONNECTION = "Connection";
    private static final String CLOSE = "close";

    LastAnswer(Adapter server) {
        super(server);
    }

    @Override
    public void service(Request request, Response response) throws Exception {
        response.setHeader(CONNECTION, CLOSE);
        super.service(request, response);
    }

    static void unlessMoreFollow(HttpServletResponse response) {
        response.setHeader(CONNECTION, null);
    }

    static void on(HttpServletResponse response) {
        response.setHeader(CONNECTION, CLOSE);
    }
}
