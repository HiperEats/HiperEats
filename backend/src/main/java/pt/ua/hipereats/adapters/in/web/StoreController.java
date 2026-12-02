package pt.ua.hipereats.adapters.in.web;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.StoreQuery;
import pt.ua.hipereats.application.port.in.StoreSummary;

/**
 * The stores of the platform (AGENTS.md, section 5: {@code /stores}), for the forms that choose one:
 * the store of a new courier or technician (admin, HE-267) and of a new scooter (operator).
 */
@RestController
@RequestMapping("/api/v1/stores")
public class StoreController {

    private final StoreQuery stores;

    public StoreController(StoreQuery stores) {
        this.stores = stores;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public List<StoreSummary> list() {
        return stores.listStores();
    }
}
