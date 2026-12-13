package rs.ac.uns.sep.team15.bank.customer.security;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import rs.ac.uns.sep.team15.bank.auth.filter.JsonErrorWriter;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;

public class CustomerAuthenticationFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/customer/auth/login";
    private static final String BEARER = "Bearer ";

    private final CustomerTokenService tokens;
    private final BankCustomerRepository customers;

    public CustomerAuthenticationFilter(CustomerTokenService tokens, BankCustomerRepository customers) {
        this.tokens = tokens;
        this.customers = customers;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !isUnder(path, "/api/customer") || LOGIN_PATH.equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null) {
            chain.doFilter(request, response);
            return;
        }
        Optional<CustomerPrincipal> principal = header.startsWith(BEARER)
                ? authenticate(header.substring(BEARER.length()).trim())
                : Optional.empty();
        if (principal.isEmpty()) {
            JsonErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        CustomerPrincipal customer = principal.get();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                customer, null, authoritiesFor(customer.phase())));
        chain.doFilter(request, response);
    }

    private Optional<CustomerPrincipal> authenticate(String token) {
        Optional<ParsedCustomerToken> parsed = tokens.parse(token);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        BankCustomer customer = customers.findById(parsed.get().customerId()).orElse(null);
        if (customer == null || !customer.isActive()
                || CustomerTokenService.passwordMarker(customer) != parsed.get().passwordMarker()) {
            return Optional.empty();
        }
        return Optional.of(new CustomerPrincipal(customer.getId(), parsed.get().phase()));
    }

    public static List<SimpleGrantedAuthority> authoritiesFor(CustomerTokenPhase phase) {
        String authority = phase == CustomerTokenPhase.FULL ? "CUSTOMER_FULL" : "PHASE_CUSTOMER_" + phase.name();
        return List.of(new SimpleGrantedAuthority(authority));
    }

    private static boolean isUnder(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}