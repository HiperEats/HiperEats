package pt.ua.hipereats.application;

import java.util.List;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.TechnicianQuery;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** What the operator reads to assign a maintenance ticket (HE-202): the active technicians. The tickets come from {@link OpenTicketsService}. */
@Service
public class AssignmentQueryService implements TechnicianQuery {

    private final UserAccountRepository accounts;

    public AssignmentQueryService(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public List<UserAccount> activeTechnicians() {
        return accounts.findAll().stream()
                .filter(account -> account.role() == Role.TECHNICIAN && account.active())
                .toList();
    }
}
