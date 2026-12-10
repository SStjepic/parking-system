package rs.ac.uns.sep.team15.bank.issuing.service;

import java.time.YearMonth;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardHolderName;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.crypto.service.CvvService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;
import rs.ac.uns.sep.team15.bank.issuing.generator.CardExpiryGenerator;
import rs.ac.uns.sep.team15.bank.issuing.generator.PanGenerator;

@Service
public class CardIssuingService {

    private static final int MAX_ATTEMPTS = 10;

    private final CardRepository cards;
    private final PanGenerator panGenerator;
    private final CardExpiryGenerator expiryGenerator;
    private final PanHashService panHashService;
    private final CvvService cvvService;
    private final EncryptionService encryptionService;
    private final AuditService audit;

    public CardIssuingService(CardRepository cards, PanGenerator panGenerator,
                              CardExpiryGenerator expiryGenerator, PanHashService panHashService,
                              CvvService cvvService, EncryptionService encryptionService,
                              AuditService audit) {
        this.cards = cards;
        this.panGenerator = panGenerator;
        this.expiryGenerator = expiryGenerator;
        this.panHashService = panHashService;
        this.cvvService = cvvService;
        this.encryptionService = encryptionService;
        this.audit = audit;
    }

    @Transactional
    public IssuedCard issue(String actorId, Account account, String holderFullName, CardBrand brand) {
        return issueCard(actorId, account, holderFullName, brand, expiryGenerator.generate(), null);
    }

    @Transactional
    public IssuedCard issue(String actorId, Account account, String holderFullName,
                            CardBrand brand, YearMonth expiry) {
        return issueCard(actorId, account, holderFullName, brand, expiry, null);
    }

    @Transactional
    public IssuedCard issueOnce(String actorId, Account account, String holderFullName,
                                CardBrand brand, UUID issuanceRequestId) {
        return issueCard(actorId, account, holderFullName, brand, expiryGenerator.generate(), issuanceRequestId);
    }

    private IssuedCard issueCard(String actorId, Account account, String holderFullName,
                                 CardBrand brand, YearMonth expiry, UUID issuanceRequestId) {
        if (account == null || account.getId() == null) {
            throw new IllegalArgumentException("Account must be saved before a card is issued");
        }
        if (brand == null || brand == CardBrand.UNKNOWN) {
            throw new BadRequestException("Unsupported card brand");
        }
        String holderName = CardHolderName.forCard(holderFullName);
        if (!CardHolderName.isValid(holderName)) {
            throw new BadRequestException("Card holder name cannot be printed on a card");
        }

        String pan = null;
        String panHash = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS && pan == null; attempt++) {
            String candidate = panGenerator.generate(brand);
            String candidateHash = panHashService.hash(candidate);
            if (!cards.existsByPanHash(candidateHash)) {
                pan = candidate;
                panHash = candidateHash;
            }
        }
        if (pan == null) {
            throw new IllegalStateException("Could not generate a unique card number");
        }

        Card card = new Card();
        card.setAccount(account);
        card.setPanCiphertext(encryptionService.encrypt(EncryptionPurpose.CARD_PAN, panHash, pan));
        card.setPanHash(panHash);
        card.setLast4(pan.substring(pan.length() - 4));
        card.setExpiryMonth((short) expiry.getMonthValue());
        card.setExpiryYear((short) expiry.getYear());
        card.setCardholderName(holderName);
        card.setIssuanceRequestId(issuanceRequestId);
        Card saved = cards.save(card);

        String cvv = cvvService.derive(pan, expiry.getMonthValue(), expiry.getYear());
        audit.record(actorId, AuditAction.CARD_ISSUED, saved.getId().toString());
        return new IssuedCard(saved.getId(), pan, expiry, cvv, holderName, brand);
    }
}