package rs.ac.uns.sep.team15.psp.payment;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "payment_methods")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentMethod {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Convert(converter = PaymentMethodCodeJpaConverter.class)
    @Column(nullable = false, unique = true, length = 16)
    private PaymentMethodCode code;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "enabled_globally", nullable = false)
    private boolean enabledGlobally;

    public static PaymentMethod register(PaymentMethodCode code, String name) {
        PaymentMethod method = new PaymentMethod();
        method.code = code;
        method.name = name;
        method.enabledGlobally = true;
        return method;
    }
}