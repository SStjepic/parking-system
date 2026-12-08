package rs.ac.uns.sep.team15.bank.merchant.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeStepUpService;
import rs.ac.uns.sep.team15.bank.issuing.generator.MerchantCredentialsGenerator;
import rs.ac.uns.sep.team15.bank.merchant.dto.MerchantCredentialsResponse;
import rs.ac.uns.sep.team15.bank.merchant.dto.MerchantKeyRotationResponse;
import rs.ac.uns.sep.team15.bank.merchant.dto.RegisterMerchantRequest;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.merchant.validation.CallbackUrlValidator;

@Service
public class MerchantAdminService {

    private final MerchantRepository merchants;
    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final MerchantCredentialsGenerator credentials;
    private final EncryptionService encryption;
    private final EmployeeStepUpService stepUp;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public MerchantAdminService(MerchantRepository merchants, BankCustomerRepository customers,
                                AccountRepository accounts, MerchantCredentialsGenerator credentials,
                                EncryptionService encryption, EmployeeStepUpService stepUp,
                                AuditService audit, PlatformTransactionManager transactionManager) {
        this.merchants = merchants;
        this.customers = customers;
        this.accounts = accounts;
        this.credentials = credentials;
        this.encryption = encryption;
        this.stepUp = stepUp;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public MerchantCredentialsResponse register(EmployeePrincipal admin, String code,
                                                RegisterMerchantRequest request) {
        stepUp.requireFreshCode(admin, code);
        String taxId = TaxIdValidator.normalize(request.pspTaxId());
        if (!TaxIdValidator.isValid(taxId)) {
            throw new BadRequestException("Invalid PSP tax ID");
        }
        if (!CallbackUrlValidator.isValid(request.callbackUrl())) {
            throw new BadRequestException("Invalid callback URL");
        }

        try {
            return tx.execute(status -> {
                BankCustomer psp = customers.findByTaxId(taxId)
                        .filter(customer -> customer.getCustomerType() == CustomerType.BUSINESS)
                        .orElseThrow(() -> new NotFoundException("PSP customer not found"));
                if (accounts.findByCustomerId(psp.getId()).stream()
                        .noneMatch(candidate -> "RSD".equals(candidate.getCurrency()))) {
                    throw new BadRequestException("PSP customer has no RSD account");
                }

                String merchantId = credentials.generateMerchantId();
                String hmacKey = credentials.generateHmacKey();
                Merchant merchant = new Merchant();
                merchant.setPspMerchantId(merchantId);
                merchant.setName(psp.getFullName());
                merchant.setPspCustomer(psp);
                merchant.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                        merchantId, hmacKey));
                merchant.setCallbackUrl(request.callbackUrl());
                Merchant saved = merchants.saveAndFlush(merchant);
                audit.record(AuditActor.employee(admin.id().toString()), AuditAction.MERCHANT_REGISTERED,
                        saved.getPspMerchantId());
                return new MerchantCredentialsResponse(saved.getPspMerchantId(), saved.getName(), hmacKey,
                        saved.getCallbackUrl());
            });
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("Unable to register merchant");
        }
    }

    public MerchantKeyRotationResponse rotateKey(EmployeePrincipal admin, String code, String merchantId) {
        stepUp.requireFreshCode(admin, code);
        return tx.execute(status -> {
            Merchant merchant = merchants.findByPspMerchantId(merchantId)
                    .orElseThrow(() -> new NotFoundException("Merchant not found"));
            String hmacKey = credentials.generateHmacKey();
            merchant.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                    merchant.getPspMerchantId(), hmacKey));
            merchants.saveAndFlush(merchant);
            audit.record(AuditActor.employee(admin.id().toString()), AuditAction.MERCHANT_KEY_ROTATED,
                    merchant.getPspMerchantId());
            return new MerchantKeyRotationResponse(merchant.getPspMerchantId(), hmacKey);
        });
    }
}