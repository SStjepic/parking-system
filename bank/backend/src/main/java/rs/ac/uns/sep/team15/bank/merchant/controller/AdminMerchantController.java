package rs.ac.uns.sep.team15.bank.merchant.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.merchant.dto.MerchantCredentialsResponse;
import rs.ac.uns.sep.team15.bank.merchant.dto.MerchantKeyRotationResponse;
import rs.ac.uns.sep.team15.bank.merchant.dto.RegisterMerchantRequest;
import rs.ac.uns.sep.team15.bank.merchant.service.MerchantAdminService;

@RestController
@RequestMapping("/api/admin/merchants")
public class AdminMerchantController {

    private static final String STEP_UP_HEADER = "X-Step-Up-Code";

    private final MerchantAdminService merchants;

    public AdminMerchantController(MerchantAdminService merchants) {
        this.merchants = merchants;
    }

    @PostMapping
    public ResponseEntity<MerchantCredentialsResponse> register(
            @AuthenticationPrincipal EmployeePrincipal admin,
            @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
            @Valid @RequestBody RegisterMerchantRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(merchants.register(admin, code, request));
    }

    @PostMapping("/{merchantId}/key-rotation")
    public ResponseEntity<MerchantKeyRotationResponse> rotateKey(
            @AuthenticationPrincipal EmployeePrincipal admin,
            @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
            @PathVariable String merchantId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(merchants.rotateKey(admin, code, merchantId));
    }
}