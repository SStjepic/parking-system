package rs.ac.uns.sep.team15.bank.payment.filter;

import java.io.IOException;
import java.time.Duration;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class SensitivePaymentRequestLogFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SensitivePaymentRequestLogFilter.class);
    private static final Pattern CARD_PAYMENT_PATH = Pattern.compile("^/api/bank/pay/[^/]+/card$");
    private static final Pattern CARD_ISSUANCE_PATH = Pattern.compile("^/api/employee/accounts/[^/]+/cards$");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return operation(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String operation = operation(request);
        long startedAt = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            log.info("Sensitive payment endpoint {} completed with status={} durationMs={}",
                    operation, response.getStatus(), Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
        }
    }

    private String operation(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return null;
        }
        String path = request.getRequestURI();
        if (CARD_PAYMENT_PATH.matcher(path).matches()) {
            return "card-payment";
        }
        if (CARD_ISSUANCE_PATH.matcher(path).matches()) {
            return "card-issuance";
        }
        return null;
    }
}