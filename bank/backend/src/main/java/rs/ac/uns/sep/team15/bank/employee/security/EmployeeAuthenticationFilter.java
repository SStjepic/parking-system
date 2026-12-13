package rs.ac.uns.sep.team15.bank.employee.security;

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
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;


public class EmployeeAuthenticationFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/employee/auth/login";
    private static final String BEARER = "Bearer ";

    private final TokenService tokens;
    private final BankEmployeeRepository employees;

    public EmployeeAuthenticationFilter(TokenService tokens, BankEmployeeRepository employees) {
        this.tokens = tokens;
        this.employees = employees;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        boolean mine = isUnder(path, "/api/employee") || isUnder(path, "/api/admin");
        return !mine || LOGIN_PATH.equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null) {
            chain.doFilter(request, response);
            return;
        }
        Optional<EmployeePrincipal> principal = header.startsWith(BEARER)
                ? authenticate(header.substring(BEARER.length()).trim())
                : Optional.empty();
        if (principal.isEmpty()) {
            JsonErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        EmployeePrincipal employee = principal.get();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                employee, null, authoritiesFor(employee.role(), employee.phase())));
        chain.doFilter(request, response);
    }

    private Optional<EmployeePrincipal> authenticate(String token) {
        Optional<ParsedToken> parsed = tokens.parse(token);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        BankEmployee employee = employees.findById(parsed.get().employeeId()).orElse(null);
        if (employee == null
                || employee.getStatus() != EmployeeStatus.ACTIVE
                || TokenService.passwordMarker(employee) != parsed.get().passwordMarker()) {
            return Optional.empty();
        }
        return Optional.of(new EmployeePrincipal(employee.getId(), employee.getEmail(), employee.getRole(),
                parsed.get().phase()));
    }


    public static List<SimpleGrantedAuthority> authoritiesFor(EmployeeRole role, TokenPhase phase) {
        String authority = phase == TokenPhase.FULL ? "FULL_" + role.name() : "PHASE_" + phase.name();
        return List.of(new SimpleGrantedAuthority(authority));
    }

    private static boolean isUnder(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}