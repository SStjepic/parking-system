package rs.ac.uns.sep.team15.bank.merchant.model;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;

@Entity
@Table(name = "merchant")
@Getter @Setter @NoArgsConstructor
public class Merchant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "psp_merchant_id", nullable = false, unique = true, length = 64)
    private String pspMerchantId;

    @Column(nullable = false)
    private String name;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "psp_customer_id", nullable = false, unique = true)
    private BankCustomer pspCustomer;

    @Column(name = "hmac_key_ciphertext", nullable = false, length = 512)
    private String hmacKeyCiphertext;

    @Column(name = "callback_url", nullable = false, length = 512)
    private String callbackUrl;

    @Column(nullable = false)
    private boolean active = true;
}