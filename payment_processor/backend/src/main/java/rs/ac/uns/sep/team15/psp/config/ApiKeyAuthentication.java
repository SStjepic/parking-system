package rs.ac.uns.sep.team15.psp.config;


import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public class ApiKeyAuthentication extends AbstractAuthenticationToken {

    public static final String ROLE = "MERCHANT_API";

    private final MerchantPrincipal principal;

    public ApiKeyAuthentication(MerchantPrincipal principal) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + ROLE)));
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;   // the raw key is never kept after hashing
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }
}
