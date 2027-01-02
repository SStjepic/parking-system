package rs.ac.uns.sep.team15.psp;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.MerchantPaymentMethod;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethod;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.MerchantPaymentMethodRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class PspApplicationTests {

	@Autowired
	private PaymentMethodRepository methods;

	@Autowired
	private MerchantPaymentMethodRepository merchantMethods;

	@Autowired
	private MerchantRepository merchants;

	@Autowired
	private PspUserRepository users;

	@Autowired
	private PaymentMethodService paymentMethodService;

	@Test
	void contextLoads() {
	}

	@Test
	void persistsMethodCodesNotKnownAtCompileTime() {
		PaymentMethodCode code = PaymentMethodCode.of("CRYPTO");
		methods.save(PaymentMethod.register(code, "Crypto"));

		Optional<PaymentMethod> registered = methods.findByCode(code);

		assertThat(registered).isPresent();
		assertThat(registered.orElseThrow().getCode()).isEqualTo(code);
	}

	@Test
	void queriesAvailableMethodsWithValueObjectCodes() {
		Instant now = Instant.parse("2026-01-01T00:00:00Z");
		PspUser admin = users.save(new PspUser(
				"admin-" + UUID.randomUUID() + "@example.test", "unused", PspRole.SUPER_ADMIN, now));
		Merchant merchant = merchants.save(new Merchant(
				"Test merchant", "merchant-" + UUID.randomUUID() + "@example.test", admin.getId(), now, null));
		PaymentMethodCode code = PaymentMethodCode.of(
				"TEST" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
		PaymentMethod method = methods.save(PaymentMethod.register(code, "Test method"));
		MerchantPaymentMethod merchantMethod = new MerchantPaymentMethod(
				merchant.getId(), method.getId(), Map.of(), admin.getId(), now);
		merchantMethod.activate(admin.getId(), now);
		merchantMethods.save(merchantMethod);

		assertThat(paymentMethodService.availableCodes(merchant.getId())).containsExactly(code);
	}
}
