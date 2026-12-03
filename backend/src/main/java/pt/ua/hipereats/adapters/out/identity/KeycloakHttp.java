package pt.ua.hipereats.adapters.out.identity;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/**
 * How the backend makes its HTTP requests to Keycloak (HE-195): logging in, creating identities
 * and fetching the public keys of the realm all wait at most {@link #CONNECT_TIMEOUT} to connect
 * and {@link #READ_TIMEOUT} for the answer, then fail (503) instead of hanging.
 */
public final class KeycloakHttp {

    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private KeycloakHttp() {
    }

    /**
     * The JDK client, not HttpURLConnection: that one cannot read the body of a 401, where Keycloak
     * says whether the password was wrong.
     */
    public static ClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(READ_TIMEOUT);
        return requests;
    }
}
