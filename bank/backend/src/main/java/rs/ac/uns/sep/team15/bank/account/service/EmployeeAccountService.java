package rs.ac.uns.sep.team15.bank.account.service;

import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.dto.IssueCardRequest;
import rs.ac.uns.sep.team15.bank.card.dto.IssuedCardResponse;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.issuing.service.CardIssuingService;

@Service
public class EmployeeAccountService {

    private final AccountRepository accounts;
    private final CardRepository cards;
    private final CardIssuingService cardIssuing;
    private final TransactionTemplate tx;

    public EmployeeAccountService(AccountRepository accounts, CardRepository cards,
                                  CardIssuingService cardIssuing, PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.cards = cards;
        this.cardIssuing = cardIssuing;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public IssuedCardResponse issueCard(EmployeePrincipal employee, UUID accountId,
                                        UUID issuanceRequestId, IssueCardRequest request) {
        try {
            return tx.execute(status -> {
                if (cards.existsByIssuanceRequestId(issuanceRequestId)) {
                    throw new ConflictException("This card issuance request has already been used");
                }
                Account account = accounts.findById(accountId)
                        .orElseThrow(() -> new NotFoundException("Account not found"));
                if (!"RSD".equals(account.getCurrency())
                        || account.getCustomer().getCustomerType() != CustomerType.INDIVIDUAL) {
                    throw new BadRequestException("Cards can only be issued for individual RSD accounts");
                }
                if (request.brand() == CardBrand.UNKNOWN) {
                    throw new BadRequestException("Unsupported card brand");
                }
                var issued = cardIssuing.issueOnce(AuditActor.employee(employee.id().toString()), account,
                        account.getCustomer().getFullName(), request.brand(), issuanceRequestId);
                return IssuedCardResponse.from(issued);
            });
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("This card issuance request has already been used");
        }
    }
}