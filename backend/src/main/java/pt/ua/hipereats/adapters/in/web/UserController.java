package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Users", description = "The accounts of the platform (admin only)")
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
    @Operation(
            summary = "Create an account with its role, store and initial password",
            description =
                    "HE-35: the admin creates the account of a person of the chain or of HiperEats, with its role and, for couriers and technicians, its store. The platform keeps the role and the store; the initial password goes to Keycloak only and is never stored by the platform.")
    @ApiResponse(responseCode = "201", description = "Account created; Location has its address")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid account (unknown role, missing store) or a password against the policy")
    @ApiResponse(responseCode = "403", description = "Not an admin")
    @ApiResponse(responseCode = "404", description = "The store does not exist")
    @ApiResponse(responseCode = "409", description = "The email is already used by another account")
    @ApiResponse(responseCode = "503", description = "Keycloak is not available; try again in a few seconds")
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
    @Operation(
            summary = "List every account",
            description =
                    "HE-36: every account with its role, store and whether it is active, so that the admin finds the one to deactivate or activate again.")
    @ApiResponse(responseCode = "200", description = "The accounts")
    @ApiResponse(responseCode = "403", description = "Not an admin")
    public List<UserResponse> list() {
        return listAccounts.listAccounts().stream().map(UserResponse::from).toList();
    }

    /**
     * Deactivates an account ({@code {"active": false}}) or activates it again (HE-36). The account
     * and its history stay; only logging in and using the API stop.
     */
    @PatchMapping("/{id}")
    @Operation(
            summary = "Deactivate an account or activate it again",
            description =
                    "HE-36: the admin deactivates an account (active false) or activates it again (active true). The account and its history stay; a deactivated account cannot log in or use the API. The admin cannot deactivate their own account or the last active admin.")
    @ApiResponse(responseCode = "200", description = "The account with its new status")
    @ApiResponse(responseCode = "400", description = "The body has no active field")
    @ApiResponse(responseCode = "403", description = "Not an admin")
    @ApiResponse(responseCode = "404", description = "The account does not exist")
    @ApiResponse(
            responseCode = "422",
            description = "The admin's own account, or the last active admin, cannot be deactivated")
    public UserResponse changeStatus(
            @Parameter(description = "The id of the account") @PathVariable long id,
            @RequestBody StatusChange change,
            @AuthenticationPrincipal Jwt admin) {
        if (change.active() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send {\"active\": true} or {\"active\": false}");
        }
        return UserResponse.from(changeStatus.setActive(id, change.active(), TokenClaims.email(admin)));
    }

    public record StatusChange(
            @Schema(
                    description = "false deactivates the account, true activates it again",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            Boolean active) {}

    /** The body of {@code POST /api/v1/users}; {@code storeId} only for couriers and technicians. */
    public record NewAccountRequest(
            @Schema(description = "The email the person logs in with; unique")
            String email,

            @Schema(description = "The person's name") String name,

            @Schema(
                    description = "The role of the account",
                    allowableValues = {"COURIER", "TECHNICIAN", "OPERATOR", "CHAIN_MANAGER", "ADMIN"})
            String role,

            @Schema(description = "The id of the store; required for couriers and technicians, null otherwise")
            Long storeId,

            @Schema(
                    description = "The initial password, kept by Keycloak only; it must meet the realm's policy",
                    format = "password")
            String password) {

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
