package rs.ac.uns.sep.team15.bank.callback.transport;

import java.io.IOException;
import java.util.Map;

public interface CallbackTransport {

    int post(String url, Map<String, String> headers, String body) throws IOException;
}