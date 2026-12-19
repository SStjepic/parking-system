package rs.ac.uns.sep.team15.psp.payment;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.dto.PaymentMethodResponse;
import rs.ac.uns.sep.team15.psp.payment.exception.PaymentMethodException;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentPluginRegistry;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PaymentMethodService {

    private final PaymentMethodRepository methodRepository;
    private final MerchantPaymentMethodRepository merchantMethodRepository;
    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final PaymentPluginRegistry plugins;
    private final Clock clock;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<PaymentMethodResponse> list(String userEmail) {
        PspUser user = currentMerchantUser(userEmail);
        UUID merchantId = user.getMerchantId();

        Map<UUID, MerchantPaymentMethod> rows = merchantMethodRepository.findByMerchantId(merchantId)
                .stream().collect(Collectors.toMap(MerchantPaymentMethod::getMethodId, Function.identity()));
        long activeCount = rows.values().stream().filter(MerchantPaymentMethod::isActive).count();

        return methodRepository.findAll().stream()
                .sorted(Comparator.comparing(PaymentMethod::getCode))
                .map(m -> toView(m, rows.get(m.getId()), activeCount))
                .toList();
    }

    @Transactional
    public PaymentMethodResponse configure(String userEmail, PaymentMethodCode code,
                                       Map<String, String> rawConfig, boolean activate, String ipAddress) {
        PspUser user = currentMerchantUser(userEmail);
        UUID merchantId = lockMerchant(user);

        PaymentMethod method = loadMethod(code);
        if (!method.isEnabledGlobally()) throw PaymentMethodException.disabled(code);

        Map<String, String> config = plugins.get(code).validateAndNormalize(rawConfig);
        Instant now = clock.instant();

        MerchantPaymentMethod row = merchantMethodRepository
                .findByMerchantIdAndMethodId(merchantId, method.getId())
                .orElseGet(() -> new MerchantPaymentMethod(merchantId, method.getId(), config, user.getId(), now));

        boolean wasActive = row.isActive();
        row.updateConfig(config, user.getId(), now);
        if (activate) row.activate(user.getId(), now);
        merchantMethodRepository.save(row);

        audit.record(AuditAction.PAYMENT_METHOD_CONFIGURED, user.getId(), user.getEmail(),
                ipAddress, method.getId());
        if (activate && !wasActive) {
            audit.record(AuditAction.PAYMENT_METHOD_ACTIVATED, user.getId(), user.getEmail(),
                    ipAddress, method.getId());
        }

        return toView(method, row, merchantMethodRepository
                .countByMerchantIdAndStatus(merchantId, MerchantMethodStatus.ACTIVE));
    }

    @Transactional
    public PaymentMethodResponse setActive(String userEmail, PaymentMethodCode code, boolean active,
                                           String ipAddress) {
        PspUser user = currentMerchantUser(userEmail);
        UUID merchantId = lockMerchant(user);

        PaymentMethod method = loadMethod(code);
        MerchantPaymentMethod row = merchantMethodRepository
                .findByMerchantIdAndMethodId(merchantId, method.getId())
                .orElseThrow(() -> PaymentMethodException.notConfigured(code));

        Instant now = clock.instant();
        boolean wasActive = row.isActive();
        if (active) {
            if (!method.isEnabledGlobally()) throw PaymentMethodException.disabled(code);
            // konfiguracija se provjerava ponovo, za slučaj da su se pravila plugina promijenila
            plugins.get(code).validateAndNormalize(row.getConfigPublic());
            row.activate(user.getId(), now);
        } else if (row.isActive()) {
            long activeCount = merchantMethodRepository
                    .countByMerchantIdAndStatus(merchantId, MerchantMethodStatus.ACTIVE);
            if (activeCount <= 1) throw PaymentMethodException.lastActive();
            row.deactivate(user.getId(), now);
        }

        if (wasActive != row.isActive()) {
            AuditAction action = row.isActive()
                    ? AuditAction.PAYMENT_METHOD_ACTIVATED
                    : AuditAction.PAYMENT_METHOD_DEACTIVATED;
            audit.record(action, user.getId(), user.getEmail(), ipAddress, method.getId());
        }

        return toView(method, row, merchantMethodRepository
                .countByMerchantIdAndStatus(merchantId, MerchantMethodStatus.ACTIVE));
    }

    /** Koristi se pri kreiranju transakcije i na stranici izbora plaćanja. */
    @Transactional(readOnly = true)
    public List<PaymentMethodCode> availableCodes(UUID merchantId) {
        return merchantMethodRepository.findAvailableCodes(merchantId, MerchantMethodStatus.ACTIVE);
    }

    private PspUser currentMerchantUser(String email) {
        PspUser user = userRepository.findByEmail(PspUser.normalizeEmail(email))
                .orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if (user.getMerchantId() == null) throw new AccessDeniedException("Not a merchant user");
        return user;
    }

    /** Serijalizuje sve izmjene metoda istog klijenta (štiti pravilo "bar jedna aktivna"). */
    private UUID lockMerchant(PspUser user) {
        return merchantRepository.findByIdForUpdate(user.getMerchantId())
                .orElseThrow(() -> new AccessDeniedException("Merchant not found")).getId();
    }

    private PaymentMethod loadMethod(PaymentMethodCode code) {
        return methodRepository.findByCode(code).orElseThrow(() -> PaymentMethodException.notFound(code));
    }

    private PaymentMethodResponse toView(PaymentMethod m, MerchantPaymentMethod row, long activeCount) {
        PaymentMethodState state = row == null ? PaymentMethodState.NOT_CONFIGURED
                : row.isActive() ? PaymentMethodState.ACTIVE : PaymentMethodState.INACTIVE;
        boolean canDeactivate = state == PaymentMethodState.ACTIVE && activeCount > 1;
        return new PaymentMethodResponse(m.getCode(), m.getName(), state, m.isEnabledGlobally(),
                row == null ? Map.of() : row.getConfigPublic(),
                plugins.get(m.getCode()).fields(), canDeactivate);
    }
}