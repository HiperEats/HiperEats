package pt.ua.hipereats.adapters.in.web;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.CreateAccountUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.NewAccount;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** The accounts of the platform, for the admin only (AGENTS.md, section 5: {@code /users}). */
@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final ListAccountsQuery listAccounts;
    private final ChangeAccountStatusUseCase changeStatus;
    private final CreateAccountUseCase createAccount;

    public UserController(
            ListAccountsQuery listAccounts,
            ChangeAccountStatusUseCase changeStatus,
            CreateAccountUseCase createAccount) {
        this.listAccounts = listAccounts;
        this.changeStatus = changeStatus;
        this.createAccount = createAccount;
    }

    /**
     * Creates an account with its role, its store (couriers and technicians) and the initial
     * password of its identity in Keycloak (HE-35): {@code 201} with the account and its
     * {@code Location}. The role is checked here, so an unknown one is a clear {@code 400}.
     */
    @PostMapping
    public ResponseEntity<UserResponse> create(@RequestBody NewAccountRequest request) {
        UserAccount account = createAccount.createAccount(new NewAccount(
                request.email(), request.name(), roleOf(request.role()), request.storeId(), request.password()));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(account.id())
                .toUri();
        return ResponseEntity.created(location).body(UserResponse.from(account));
    }

    private static Role roleOf(String name) {
        try {
            return Role.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Unknown role: " + name + "; one of " + Arrays.toString(Role.values()));
        }
    }

    @GetMapping
    public List<UserResponse> list() {
        return listAccounts.listAccounts().stream().map(UserResponse::from).toList();
    }

    /**
     * Deactivates an account ({@code {"active": false}}) or activates it again (HE-36). The account
     * and its history stay; only logging in and using the API stop.
     */
    @PatchMapping("/{id}")
    public UserResponse changeStatus(
            @PathVariable long id, @RequestBody StatusChange change, @AuthenticationPrincipal Jwt admin) {
        if (change.active() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send {\"active\": true} or {\"active\": false}");
        }
        return UserResponse.from(changeStatus.setActive(id, change.active(), TokenClaims.email(admin)));
    }

    public record StatusChange(Boolean active) {}

    /** The body of {@code POST /api/v1/users}; {@code storeId} only for couriers and technicians. */
    public record NewAccountRequest(String email, String name, String role, Long storeId, String password) {

        /** Never prints the password. */
        @Override
        public String toString() {
            return "NewAccountRequest[email=" + email + ", role=" + role + ", storeId=" + storeId + "]";
        }
    }

    /** An account as the API shows it; never with a password, which only the identity provider keeps. */
    public record UserResponse(Long id, String email, String name, Role role, Long storeId, boolean active) {
        static UserResponse from(UserAccount account) {
            return new UserResponse(
                    account.id(), account.email(), account.name(), account.role(), account.storeId(), account.active());
        }
    }
}
