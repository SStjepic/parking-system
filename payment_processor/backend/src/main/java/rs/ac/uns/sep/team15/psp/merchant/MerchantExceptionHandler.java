package rs.ac.uns.sep.team15.psp.merchant;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import rs.ac.uns.sep.team15.psp.admin.AdminMerchantController;
import rs.ac.uns.sep.team15.psp.common.dto.ErrorResponse;

@RestControllerAdvice(assignableTypes = AdminMerchantController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class MerchantExceptionHandler {

    @ExceptionHandler({MerchantAlreadyExistsException.class, DataIntegrityViolationException.class})
    ResponseEntity<ErrorResponse> conflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(409, "Klijent sa ovom email adresom već postoji."));
    }
}