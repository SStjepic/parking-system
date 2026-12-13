package rs.ac.uns.sep.team15.parkingsystem.zone;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteRequest;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteResponse;

@RestController
@RequestMapping("/api/quotes")
@RequiredArgsConstructor
public class QuoteController {

    private final ZoneService zoneService;

    @PostMapping
    QuoteResponse quote(@Valid @RequestBody QuoteRequest request) {
        return zoneService.quote(request);
    }
}
