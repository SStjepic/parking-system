package rs.ac.uns.sep.team15.bank.ips.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import rs.ac.uns.sep.team15.bank.ips.dto.IpsPayment;
import rs.ac.uns.sep.team15.bank.ips.dto.IpsPreview;
import rs.ac.uns.sep.team15.bank.ips.service.IpsPaymentService;
import rs.ac.uns.sep.team15.bank.ips.service.IpsQrImage;

@RestController
@RequiredArgsConstructor
public class IpsController {
    public record PreviewRequest(@NotBlank @Size(max = 331) String payload) {
        @Override public String toString() { return "PreviewRequest[redacted]"; }
    }
    public record ConfirmRequest(@NotBlank @Size(max = 100) String requestId) { }

    private final IpsPaymentService ips;

    @PostMapping("/api/customer/ips/preview")
    public ResponseEntity<IpsPreview> preview(@AuthenticationPrincipal CustomerPrincipal principal, @Valid @RequestBody PreviewRequest request) {
        return response(ips.preview(principal, request.payload()));
    }

    @PostMapping("/api/customer/ips/{paymentId}/confirm")
    public ResponseEntity<IpsPayment> confirm(@AuthenticationPrincipal CustomerPrincipal principal, @PathVariable String paymentId,
            @Valid @RequestBody ConfirmRequest request) {
        return response(ips.confirm(principal, paymentId, request.requestId()));
    }

    @GetMapping("/api/customer/ips/{paymentId}")
    public ResponseEntity<IpsPayment> status(@AuthenticationPrincipal CustomerPrincipal principal, @PathVariable String paymentId) {
        return response(ips.status(principal, paymentId));
    }

    @GetMapping("/api/bank/pay/{paymentId}/qr")
    public ResponseEntity<IpsPaymentService.QrView> qr(@PathVariable String paymentId) { return response(ips.qr(paymentId)); }

    @GetMapping(value = "/api/bank/pay/{paymentId}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> image(@PathVariable String paymentId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(IpsQrImage.png(ips.qr(paymentId).payload()));
    }

    @GetMapping("/api/bank/pay/{paymentId}/qr/status")
    public ResponseEntity<IpsPaymentService.QrStatus> publicStatus(@PathVariable String paymentId) {
        return response(ips.publicStatus(paymentId));
    }

    private <T> ResponseEntity<T> response(T value) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value); }
}
