package rs.ac.uns.sep.team15.bank.config;

import java.time.Clock;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.filter.JsonErrorWriter;
import rs.ac.uns.sep.team15.bank.auth.filter.PspAuthenticationFilter;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerAuthenticationFilter;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenService;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeeAuthenticationFilter;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            MerchantRepository merchants,
            EncryptionService encryption,
            AuditService audit,
            Clock clock,
            TokenService tokens,
            BankEmployeeRepository employees,
            CustomerTokenService customerTokens,
            BankCustomerRepository customers,
            @Value("${app.psp-auth.tolerance-seconds}") long toleranceSeconds,
            @Value("${app.psp-auth.max-body-bytes}") int maxBodyBytes) throws Exception {

        PspAuthenticationFilter pspFilter =
                new PspAuthenticationFilter(merchants, encryption, audit, clock, toleranceSeconds, maxBodyBytes);
        EmployeeAuthenticationFilter employeeFilter = new EmployeeAuthenticationFilter(tokens, employees);
        CustomerAuthenticationFilter customerFilter = new CustomerAuthenticationFilter(customerTokens, customers);

        return http
                .cors(cors -> {})
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31_536_000))
                        .frameOptions(f -> f.deny()))
                .addFilterBefore(pspFilter, AuthorizationFilter.class)
                .addFilterBefore(employeeFilter, AuthorizationFilter.class)
                .addFilterBefore(customerFilter, AuthorizationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/exchange/convert").permitAll()
                        .requestMatchers("/api/bank/pay/**").permitAll()
                        .requestMatchers("/api/bank/payments", "/api/bank/payments/**").hasRole("PSP")
                        .requestMatchers(HttpMethod.POST, "/api/employee/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/employee/auth/password")
                        .hasAnyAuthority("PHASE_PASSWORD_CHANGE", "FULL_ADMIN", "FULL_EMPLOYEE")
                        .requestMatchers(HttpMethod.POST, "/api/employee/auth/mfa/setup",
                                "/api/employee/auth/mfa/confirm")
                        .hasAuthority("PHASE_MFA_SETUP")
                        .requestMatchers(HttpMethod.POST, "/api/employee/auth/mfa/verify")
                        .hasAuthority("PHASE_MFA_PENDING")
                        .requestMatchers("/api/employee/auth/mfa/**").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/employee/me")
                        .hasAnyAuthority("FULL_ADMIN", "FULL_EMPLOYEE")
                        .requestMatchers(HttpMethod.GET, "/api/employee/customers")
                        .hasAnyAuthority("FULL_ADMIN", "FULL_EMPLOYEE")
                        .requestMatchers("/api/employee/customers/**", "/api/employee/accounts/**",
                                "/api/employee/businesses/**")
                        .hasAnyAuthority("FULL_ADMIN", "FULL_EMPLOYEE")
                        .requestMatchers("/api/employee/**").hasAuthority("FULL_EMPLOYEE")
                        .requestMatchers("/api/admin/**").hasAuthority("FULL_ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/customer/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/customer/auth/password")
                        .hasAuthority("PHASE_CUSTOMER_PASSWORD_CHANGE")
                        .requestMatchers(HttpMethod.POST, "/api/customer/auth/mfa/setup",
                                "/api/customer/auth/mfa/confirm")
                        .hasAuthority("PHASE_CUSTOMER_MFA_SETUP")
                        .requestMatchers(HttpMethod.POST, "/api/customer/auth/mfa/verify")
                        .hasAuthority("PHASE_CUSTOMER_MFA_PENDING")
                        .requestMatchers("/api/customer/auth/mfa/**").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/customer/me", "/api/customer/accounts",
                                "/api/customer/accounts/*/cards")
                        .hasAuthority("CUSTOMER_FULL")
                        .requestMatchers("/api/customer/ips/**").hasAuthority("CUSTOMER_FULL")
                        .requestMatchers("/api/customer/**").denyAll()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) ->
                                JsonErrorWriter.write(response, 401, "Unauthorized"))
                        .accessDeniedHandler((request, response, ex) ->
                                JsonErrorWriter.write(response, 403, "Forbidden")))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
