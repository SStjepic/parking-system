package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.ZoneResponse;

@RestController
@RequestMapping("/api/zones")
@RequiredArgsConstructor
public class ZoneController {

    private final ZoneService zoneService;

    @GetMapping
    List<ZoneResponse> list() {
        return zoneService.list();
    }

    @GetMapping("/{id}")
    ZoneResponse get(@PathVariable UUID id) {
        return zoneService.get(id);
    }
}
