package rs.ac.uns.sep.team15.bank.foreign.exchange.controller;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.foreign.exchange.dto.CurrencyConversionRequest;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.Conversion;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.CurrencyConversionService;

@RestController
@RequestMapping("/api/public/exchange")
public class PublicCurrencyConversionController {

    private final CurrencyConversionService conversionService;

    public PublicCurrencyConversionController(CurrencyConversionService conversionService) {
        this.conversionService = conversionService;
    }

    @PostMapping("/convert")
    public ResponseEntity<Conversion> convert(@Valid @RequestBody CurrencyConversionRequest request) {
        Conversion conversion = conversionService.convertToRsd(new BigDecimal(request.amount()), request.currency());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(conversion);
    }
}